package io.github.sujava7.eretreya.server.note;

import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientResponseException;
import org.springframework.web.util.UriBuilder;

/**
 * Хранилище Obsidian (приватный репозиторий eretreya-vault) через GitHub REST API.
 *
 * <p>Умеет ровно две вещи: проверить, есть ли файл, и создать НОВЫЙ файл. Перезаписать существующий
 * этот код не может в принципе: GitHub меняет файл, только если в запросе есть его текущий {@code sha},
 * а мы его никогда не передаём. На попытку создать файл поверх существующего GitHub отвечает 422 —
 * так канон мастеров защищён самим GitHub, а не только нашей аккуратностью.
 */
@Component
public class VaultClient {

    /**
     * @param repo   владелец/репозиторий, например {@code SUJAVA7/eretreya-vault}
     * @param branch ветка
     * @param folder папка для новых записей
     * @param token  fine-grained токен: только eretreya-vault, Contents — Read and write (переменная VAULT_TOKEN)
     * @param apiUrl адрес API; в тестах подменяется на поддельный GitHub
     */
    @ConfigurationProperties("eretreya.vault")
    public record Settings(String repo, String branch, String folder, String token, String apiUrl) {
    }

    private final Settings settings;
    private final RestClient http;

    /** Этот конструктор использует Spring. (В Spring Boot 4 готовый RestClient.Builder живёт в отдельном стартере — нам он не нужен.) */
    @org.springframework.beans.factory.annotation.Autowired
    public VaultClient(Settings settings) {
        this(settings, RestClient.builder());
    }

    /** А этот — тесты: им можно передать свой builder. */
    public VaultClient(Settings settings, RestClient.Builder builder) {
        this.settings = settings;
        this.http = builder
                .baseUrl(settings.apiUrl())
                .defaultHeader("Accept", "application/vnd.github+json")
                .defaultHeader("X-GitHub-Api-Version", "2022-11-28")
                .defaultHeader("User-Agent", "eretreya-server") // GitHub требует User-Agent у каждого запроса
                .defaultHeaders(h -> {
                    if (configured()) {
                        h.setBearerAuth(settings.token());
                    }
                })
                .build();
    }

    public boolean configured() {
        return settings.token() != null && !settings.token().isBlank();
    }

    public Settings settings() {
        return settings;
    }

    /** Есть ли уже файл по этому пути. */
    public boolean exists(String path) {
        try {
            http.get().uri(b -> contents(b, path).queryParam("ref", settings.branch()).build())
                    .retrieve().toBodilessEntity();
            return true;
        } catch (RestClientResponseException e) {
            if (e.getStatusCode().value() == HttpStatus.NOT_FOUND.value()) {
                return false;
            }
            throw e;
        }
    }

    /**
     * Создать новый файл одним коммитом.
     *
     * @return sha коммита; пусто, если файл с таким именем уже успели создать (GitHub ответил 422)
     */
    public Optional<String> create(String path, String content, String message) {
        Map<String, Object> body = Map.of(
                "message", message,
                "branch", settings.branch(),
                // GitHub принимает содержимое файла только в Base64
                "content", Base64.getEncoder().encodeToString(content.getBytes(StandardCharsets.UTF_8)));
        try {
            Map<?, ?> answer = http.put().uri(b -> contents(b, path).build())
                    .body(body)
                    .retrieve()
                    .body(Map.class);
            Object commit = answer == null ? null : answer.get("commit");
            Object sha = commit instanceof Map<?, ?> c ? c.get("sha") : null;
            return Optional.of(sha == null ? "" : sha.toString());
        } catch (RestClientResponseException e) {
            if (e.getStatusCode().value() == HttpStatus.UNPROCESSABLE_ENTITY.value()) {
                return Optional.empty();
            }
            throw e;
        }
    }

    /**
     * /repos/{владелец}/{репозиторий}/contents/{папка}/{файл}. Каждая часть пути кодируется отдельно:
     * кириллица и пробелы превращаются в %D0%9B… , а «/» между папками остаётся разделителем.
     */
    private UriBuilder contents(UriBuilder b, String path) {
        List<String> segments = new java.util.ArrayList<>(List.of("repos"));
        segments.addAll(List.of(settings.repo().split("/")));
        segments.add("contents");
        segments.addAll(List.of(path.split("/")));
        return b.pathSegment(segments.toArray(String[]::new));
    }
}
