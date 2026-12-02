package io.github.sujava7.eretreya.server.api;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.validation.FieldError;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import io.github.sujava7.eretreya.server.EretreyaServer.Settings;
import io.github.sujava7.eretreya.server.security.Player;
import io.github.sujava7.eretreya.server.security.PlayerTokens;
import io.github.sujava7.eretreya.server.submission.Submission;
import io.github.sujava7.eretreya.server.submission.Submission.Story;
import io.github.sujava7.eretreya.server.submission.SubmissionService;

/**
 * Приём заявок с сайта летописи. Сайт статический (GitHub Pages), поэтому форма отправляет JSON
 * сюда через fetch, а разрешение на это даёт CORS (см. SecurityConfig).
 *
 * <p>Присылать заявки могут только вошедшие через GitHub игроки: без пропуска Spring Security ответит 401
 * ещё до этого класса. Сам пропуск приходит сюда как {@link Jwt}.
 *
 * <p>Защита от спама без капчи:
 * <ul>
 *   <li>вход через GitHub — бот без аккаунта заявку не пришлёт;</li>
 *   <li>скрытое поле {@code website} — человек его не видит и не заполняет, а бот заполняет всё подряд;</li>
 *   <li>время заполнения — бот отправляет форму через доли секунды после загрузки;</li>
 *   <li>ограничение частоты для одного игрока ({@link RateLimiter}).</li>
 * </ul>
 * Боту на первые две ловушки отвечаем «принято», но ничего не сохраняем — пусть не догадается.
 */
@RestController
@RequestMapping("/api")
public class SubmissionApi {

    /** Что присылает форма. Ограничения длины совпадают со столбцами в базе. */
    public record Request(
            @NotBlank(message = "Как тебя зовут в игре?") @Size(max = 60, message = "Не длиннее 60 символов") String playerName,
            @NotBlank(message = "Назови событие") @Size(max = 150, message = "Не длиннее 150 символов") String title,
            @Size(max = 120, message = "Не длиннее 120 символов") String characterName,
            @Size(max = 120, message = "Не длиннее 120 символов") String epoch,
            @Min(value = 0, message = "Годы считаются от начала времён: от 0") @Max(value = 1_000_000, message = "Слишком далёкое будущее") Integer year,
            @NotBlank(message = "Расскажи, что произошло") @Size(max = 5000, message = "Не длиннее 5000 символов") String whatHappened,
            @Size(max = 3000, message = "Не длиннее 3000 символов") String contemporaries,
            String website,   // ловушка для ботов
            Long startedAt) { // когда форма открылась, миллисекунды
    }

    private final SubmissionService service;
    private final RateLimiter limiter;
    private final Duration minFillTime;
    private final Clock clock;

    public SubmissionApi(SubmissionService service, Settings settings, Clock clock) {
        this.service = service;
        this.limiter = new RateLimiter(settings.rateLimit(), settings.ratePeriod(), clock);
        this.minFillTime = settings.minFillTime();
        this.clock = clock;
    }

    /** Сайт дёргает это при открытии формы, чтобы разбудить уснувший сервер заранее. */
    @GetMapping("/ping")
    public Map<String, Object> ping() {
        return Map.of("ok", true);
    }

    @PostMapping("/zayavki")
    public ResponseEntity<Map<String, Object>> submit(@Valid @RequestBody Request r, @AuthenticationPrincipal Jwt jwt) {
        if (looksLikeBot(r)) {
            return accepted(0);
        }
        Player player = PlayerTokens.player(jwt);
        // Лимит — на игрока (по id GitHub), а не на адрес: за одним адресом бывает целая компания у одного Wi-Fi
        if (!limiter.tryAcquire("github:" + player.githubId())) {
            return ResponseEntity.status(HttpStatus.TOO_MANY_REQUESTS)
                    .body(Map.of("message", "Слишком много заявок подряд. Летописец не успевает — попробуй через час."));
        }
        long id = service.submit(player.author(), r.playerName(),
                new Story(r.title(), r.characterName(), r.epoch(), r.year(), r.whatHappened(), r.contemporaries()));
        return accepted(id);
    }

    /**
     * Мои заявки: что с ними решил мастер. Отдаём только то, что игроку и так известно или адресовано ему:
     * итоговое название, статус, даты, комментарий мастера. Кто из мастеров решал — не показываем.
     */
    @GetMapping("/moi-zayavki")
    public List<Map<String, Object>> mine(@AuthenticationPrincipal Jwt jwt) {
        return service.byAuthor(PlayerTokens.player(jwt).githubId()).stream()
                .map(SubmissionApi::forPlayer)
                .toList();
    }

    private static Map<String, Object> forPlayer(Submission s) {
        Map<String, Object> m = new LinkedHashMap<>(); // LinkedHashMap: допускает null и держит порядок полей
        m.put("id", s.id());
        m.put("title", s.current().title());
        m.put("status", s.status().name());
        m.put("statusLabel", s.status().label());
        m.put("createdAt", s.createdAt().toString());
        m.put("reviewedAt", s.reviewedAt() == null ? null : s.reviewedAt().toString());
        m.put("comment", s.masterComment());
        m.put("inVault", s.note().created()); // заметка уже в хранилище — появится на сайте после пересборки
        return m;
    }

    private boolean looksLikeBot(Request r) {
        if (r.website() != null && !r.website().isBlank()) {
            return true;
        }
        if (r.startedAt() == null) {
            return true;
        }
        Duration filling = Duration.between(Instant.ofEpochMilli(r.startedAt()), clock.instant());
        return filling.compareTo(minFillTime) < 0;
    }

    private static ResponseEntity<Map<String, Object>> accepted(long id) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(Map.of("id", id, "message", "Заявка принята. Мастер прочитает её и решит, войдёт ли она в летопись."));
    }

    /** Ошибки в полях — одним ответом, чтобы форма показала их рядом с нужными полями. */
    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ResponseEntity<Map<String, Object>> invalid(MethodArgumentNotValidException e) {
        Map<String, String> errors = new LinkedHashMap<>();
        for (FieldError fe : e.getBindingResult().getFieldErrors()) {
            errors.putIfAbsent(fe.getField(), fe.getDefaultMessage());
        }
        return ResponseEntity.badRequest().body(Map.of("message", "Проверь поля формы", "errors", errors));
    }
}
