package io.github.sujava7.eretreya.server.note;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Base64;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.web.client.RestClient;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;

import io.github.sujava7.eretreya.server.submission.Submission;
import io.github.sujava7.eretreya.server.submission.Submission.Status;
import io.github.sujava7.eretreya.server.submission.Submission.Story;
import io.github.sujava7.eretreya.server.submission.SubmissionRepository;

/**
 * Публикация заметки на «поддельном GitHub»: маленький HTTP-сервер из JDK отвечает так же, как
 * GitHub Contents API. Настоящий репозиторий тесты не трогают.
 */
class NotePublisherTest {

    /** Файлы, которые «уже есть» в хранилище. */
    private final Set<String> files = new HashSet<>();
    /** Что сервер летописи прислал в PUT: путь и содержимое. */
    private final List<String[]> created = new ArrayList<>();
    private HttpServer github;
    private int answerStatus = 0; // 0 — отвечать как обычно; иначе — этот код ошибки

    @BeforeEach
    void поднятьПоддельныйGitHub() throws IOException {
        github = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        github.createContext("/repos/SUJAVA7/eretreya-vault/contents/", this::handle);
        github.start();
    }

    @AfterEach
    void остановить() {
        github.stop(0);
    }

    private void handle(HttpExchange ex) throws IOException {
        String path = URLDecoder.decode(ex.getRequestURI().getRawPath(), StandardCharsets.UTF_8)
                .substring("/repos/SUJAVA7/eretreya-vault/contents/".length());
        int status;
        String body = "{}";
        if (answerStatus != 0) {
            status = answerStatus;
        } else if (!"Bearer test-token".equals(ex.getRequestHeaders().getFirst("Authorization"))) {
            status = 401;
        } else if (ex.getRequestMethod().equals("GET")) {
            status = files.contains(path) ? 200 : 404;
        } else if (files.contains(path)) {
            status = 422; // как GitHub: без sha существующий файл не перезаписать
        } else {
            String json = new String(ex.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
            Matcher m = Pattern.compile("\"content\"\\s*:\\s*\"([^\"]+)\"").matcher(json);
            m.find();
            created.add(new String[] {path, new String(Base64.getDecoder().decode(m.group(1)), StandardCharsets.UTF_8)});
            files.add(path);
            status = 201;
            body = "{\"commit\":{\"sha\":\"abc123\"}}";
        }
        byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
        ex.getResponseHeaders().add("Content-Type", "application/json");
        ex.sendResponseHeaders(status, bytes.length);
        ex.getResponseBody().write(bytes);
        ex.close();
    }

    private NotePublisher publisher(String token, SubmissionRepository repo) {
        var settings = new VaultClient.Settings("SUJAVA7/eretreya-vault", "main", "Летопись", token,
                "http://127.0.0.1:" + github.getAddress().getPort());
        return new NotePublisher(new VaultClient(settings, RestClient.builder()), repo);
    }

    private static Submission approved() {
        return new Submission(7, Status.APPROVED, "Лиса", "github", "lisa",
                new Story("Судьба серого цветка", "Булькан", "Эпоха Сотворения", 14, "Цветок утонул.", null),
                Story.NO_EDITS, "малое", null, "SUJAVA7", Instant.now(), Instant.now(), Submission.Note.NONE);
    }

    @Test
    void создаётНовуюЗаметкуВПапкеЛетописи() {
        var repo = mock(SubmissionRepository.class);

        var result = publisher("test-token", repo).publish(approved());

        assertThat(result.created()).isTrue();
        assertThat(created).singleElement().satisfies(c -> {
            assertThat(c[0]).isEqualTo("Летопись/Судьба серого цветка.md");
            assertThat(c[1]).contains("тип: событие").contains("# Судьба серого цветка");
        });
        verify(repo).markNoteCreated(7, "Летопись/Судьба серого цветка.md", "abc123");
    }

    @Test
    void существующуюЗаметкуНеТрогаетАБерётСледующееИмя() {
        files.add("Летопись/Судьба серого цветка.md");
        files.add("Летопись/Судьба серого цветка (2).md");
        var repo = mock(SubmissionRepository.class);

        var result = publisher("test-token", repo).publish(approved());

        assertThat(result.path()).isEqualTo("Летопись/Судьба серого цветка (3).md");
        assertThat(created).extracting(c -> c[0]).containsExactly("Летопись/Судьба серого цветка (3).md");
    }

    @Test
    void безТокенаНичегоНеОтправляетИЗапоминаетПричину() {
        var repo = mock(SubmissionRepository.class);

        var result = publisher("", repo).publish(approved());

        assertThat(result.created()).isFalse();
        assertThat(created).isEmpty();
        verify(repo).markNoteFailed(7, "Хранилище не подключено: на сервере не задан токен VAULT_TOKEN.");
    }

    @Test
    void неверныйТокенДаётПонятноеОбъяснение() {
        var repo = mock(SubmissionRepository.class);

        var result = publisher("wrong-token", repo).publish(approved());

        assertThat(result.created()).isFalse();
        assertThat(result.message()).contains("неверный или истёк");
    }
}
