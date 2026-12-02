package io.github.sujava7.eretreya.server.security;

import java.security.SecureRandom;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

import org.springframework.stereotype.Component;

/**
 * Одноразовые коды входа — мостик между сервером и сайтом.
 *
 * <p>После входа через GitHub сервер возвращает игрока на сайт с кодом в адресе ({@code #kod=…}),
 * а сайт сразу меняет код на пропуск ({@code POST /api/vhod}). Почему не отдать пропуск прямо в адресе:
 * адрес остаётся в истории браузера, а пропуск живёт месяц. Код же годится один раз и всего две минуты —
 * в истории от него никакого толку.
 *
 * <p>Коды хранятся в памяти: сервер один, а потерять их при перезапуске не страшно — войти можно ещё раз.
 */
@Component
public class LoginCodes {

    static final Duration TTL = Duration.ofMinutes(2);

    private record Entry(Player player, Instant expires) {
    }

    private final Map<String, Entry> codes = new ConcurrentHashMap<>();
    private final SecureRandom random = new SecureRandom();
    private final Clock clock;

    public LoginCodes(Clock clock) {
        this.clock = clock;
    }

    /** Выдать код для вошедшего игрока. 32 случайных байта — угадать невозможно. */
    public String issue(Player player) {
        Instant now = clock.instant();
        codes.values().removeIf(e -> e.expires().isBefore(now)); // заодно выбрасываем просроченные
        byte[] bytes = new byte[32];
        random.nextBytes(bytes);
        String code = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
        codes.put(code, new Entry(player, now.plus(TTL)));
        return code;
    }

    /** Обменять код на игрока. Код сгорает сразу, даже если просрочен: второй раз им не войти. */
    public Optional<Player> redeem(String code) {
        Entry entry = code == null ? null : codes.remove(code);
        if (entry == null || entry.expires().isBefore(clock.instant())) {
            return Optional.empty();
        }
        return Optional.of(entry.player());
    }
}
