package io.github.sujava7.eretreya.server;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.oauth2Login;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.options;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.forwardedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicLong;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.oauth2.core.user.DefaultOAuth2User;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

import io.github.sujava7.eretreya.server.security.LoginCodes;
import io.github.sujava7.eretreya.server.security.Player;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

/**
 * Сервер целиком: настоящая PostgreSQL в контейнере (Testcontainers), миграции Flyway, Spring Security.
 *
 * <p>Нужен Docker. Если его нет (Docker Desktop выключен), тесты пропускаются, а не падают;
 * в GitHub Actions Docker есть всегда.
 */
@SpringBootTest(properties = "eretreya.site-origin=https://sujava7.github.io")
@AutoConfigureMockMvc
@Testcontainers(disabledWithoutDocker = true)
class ServerIntegrationTest {

    @Container
    @ServiceConnection // Spring Boot сам возьмёт адрес, логин и пароль этой базы
    static final PostgreSQLContainer POSTGRES = new PostgreSQLContainer("postgres:17-alpine");

    /** У каждого теста свой игрок — иначе тесты съедят друг у друга лимит заявок. */
    private static final AtomicLong PLAYER_ID = new AtomicLong(1000);

    @Autowired
    MockMvc mvc;
    @Autowired
    JdbcClient jdbc;
    @Autowired
    LoginCodes codes;

    /** Игрок, вошедший на сайте: запрос несёт его пропуск (JWT) с id и логином GitHub. */
    private static RequestPostProcessor player(long githubId) {
        return jwt().jwt(j -> j.subject(Long.toString(githubId)).claim("login", "player" + githubId).claim("master", false))
                .authorities(new SimpleGrantedAuthority("ROLE_PLAYER"));
    }

    private static long nextPlayer() {
        return PLAYER_ID.getAndIncrement();
    }

    /** Мастер, вошедший через GitHub. */
    private static RequestPostProcessor master(String login) {
        return oauth2Login().oauth2User(new DefaultOAuth2User(
                List.of(new SimpleGrantedAuthority("ROLE_MASTER")), Map.of("login", login), "login"));
    }

    private static String json(String title, String website) {
        long startedAt = System.currentTimeMillis() - 30_000; // форму «заполняли» 30 секунд
        return """
                {"playerName":"Лиса","title":"%s","characterName":"Булькан","epoch":"Эпоха Сотворения","year":14,
                 "whatHappened":"Булькан утопил серый цветок.","contemporaries":null,"website":"%s","startedAt":%d}
                """.formatted(title, website, startedAt);
    }

    private MockHttpServletRequestBuilder submit(String body, long playerId) {
        return post("/api/zayavki").contentType(MediaType.APPLICATION_JSON).content(body).with(player(playerId));
    }

    private long count(String title) {
        return jdbc.sql("SELECT count(*) FROM submission WHERE title = :t").param("t", title).query(Long.class).single();
    }

    @Test
    void заявкаСохраняетсяНаПроверку() throws Exception {
        mvc.perform(submit(json("Цветок утонул", ""), nextPlayer()))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.id").isNumber());

        assertThat(jdbc.sql("SELECT status FROM submission WHERE title = 'Цветок утонул'").query(String.class).single())
                .isEqualTo("PENDING");
    }

    @Test
    void ботЗаполнившийЛовушкуПолучаетОкНоНичегоНеСохраняется() throws Exception {
        mvc.perform(submit(json("Спам от бота", "http://spam.example"), nextPlayer()))
                .andExpect(status().isCreated());

        assertThat(count("Спам от бота")).isZero();
    }

    @Test
    void ошибкиПолейВозвращаютсяПоИменам() throws Exception {
        mvc.perform(submit("{\"playerName\":\"\",\"title\":\"\",\"whatHappened\":\"\",\"year\":-5}", nextPlayer()))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors.playerName").exists())
                .andExpect(jsonPath("$.errors.title").exists())
                .andExpect(jsonPath("$.errors.year").exists());
    }

    @Test
    void шестаяЗаявкаЗаЧасОтклоняется() throws Exception {
        long player = nextPlayer();
        for (int i = 0; i < 5; i++) {
            mvc.perform(submit(json("Лимит " + i, ""), player)).andExpect(status().isCreated());
        }
        mvc.perform(submit(json("Лимит 6", ""), player)).andExpect(status().isTooManyRequests());
    }

    @Test
    void отправлятьФормуМожноТолькоССайтаЛетописи() throws Exception {
        mvc.perform(options("/api/zayavki")
                        .header("Origin", "https://sujava7.github.io")
                        .header("Access-Control-Request-Method", "POST"))
                .andExpect(status().isOk())
                .andExpect(header().string("Access-Control-Allow-Origin", "https://sujava7.github.io"));

        // Пропуск игрока едет в заголовке Authorization — его тоже надо разрешить
        mvc.perform(options("/api/moi-zayavki")
                        .header("Origin", "https://sujava7.github.io")
                        .header("Access-Control-Request-Method", "GET")
                        .header("Access-Control-Request-Headers", "authorization"))
                .andExpect(status().isOk());

        mvc.perform(options("/api/zayavki")
                        .header("Origin", "https://evil.example")
                        .header("Access-Control-Request-Method", "POST"))
                .andExpect(status().isForbidden());
    }

    @Test
    void модерацияБезВходаОтправляетНаGitHub() throws Exception {
        mvc.perform(get("/moderatsiya"))
                .andExpect(status().is3xxRedirection());
    }

    @Test
    void мастерОдобряетСПравкамиАОригиналОстаётся() throws Exception {
        mvc.perform(submit(json("Сырая заявка", ""), nextPlayer())).andExpect(status().isCreated());
        long id = jdbc.sql("SELECT id FROM submission WHERE title = 'Сырая заявка'").query(Long.class).single();

        mvc.perform(get("/moderatsiya").with(master("SUJAVA7")))
                .andExpect(status().isOk())
                .andExpect(content().string(org.hamcrest.Matchers.containsString("Сырая заявка")));

        mvc.perform(post("/moderatsiya/" + id).with(master("SUJAVA7")).with(csrf())
                        .param("action", "approve")
                        .param("title", "Судьба серого цветка")
                        .param("characterName", "Булькан")
                        .param("epoch", "Эпоха Сотворения")
                        .param("year", "14")
                        .param("whatHappened", "Булькан утопил серый цветок.")
                        .param("contemporaries", "")
                        .param("importance", "важное"))
                // В тестах токена хранилища нет: заявка одобрена, но заметка не создана — мастер видит «Повторить»
                .andExpect(redirectedUrl("/moderatsiya/" + id));

        var row = jdbc.sql("SELECT status, title, edited_title, reviewed_by, importance, note_path, note_error FROM submission WHERE id = :id")
                .param("id", id).query().singleRow();
        assertThat(row.get("status")).isEqualTo("APPROVED");
        assertThat(row.get("importance")).isEqualTo("важное");
        assertThat(row.get("note_path")).isNull();
        assertThat((String) row.get("note_error")).contains("VAULT_TOKEN");
        assertThat(row.get("title")).as("текст игрока не тронут").isEqualTo("Сырая заявка");
        assertThat(row.get("edited_title")).isEqualTo("Судьба серого цветка");
        assertThat(row.get("reviewed_by")).isEqualTo("SUJAVA7");
    }

    @Test
    void безЭпохиИГодаОдобритьНельзяНоПравкиСохраняются() throws Exception {
        mvc.perform(post("/api/zayavki").contentType(MediaType.APPLICATION_JSON).with(player(nextPlayer())).content("""
                        {"playerName":"Лиса","title":"Без даты","whatHappened":"Что-то было.","startedAt":%d}
                        """.formatted(System.currentTimeMillis() - 30_000)))
                .andExpect(status().isCreated());
        long id = jdbc.sql("SELECT id FROM submission WHERE title = 'Без даты'").query(Long.class).single();

        mvc.perform(post("/moderatsiya/" + id).with(master("SUJAVA7")).with(csrf())
                        .param("action", "approve").param("title", "Без даты").param("whatHappened", "Что-то было.")
                        .param("characterName", "Искрыч").param("importance", "малое"))
                .andExpect(redirectedUrl("/moderatsiya/" + id));

        var row = jdbc.sql("SELECT status, edited_character_name FROM submission WHERE id = :id").param("id", id).query().singleRow();
        assertThat(row.get("status")).isEqualTo("PENDING");
        assertThat(row.get("edited_character_name")).as("правка не потерялась").isEqualTo("Искрыч");
    }

    @Test
    void отказБезКомментарияНеПроходит() throws Exception {
        mvc.perform(submit(json("Сомнительная заявка", ""), nextPlayer())).andExpect(status().isCreated());
        long id = jdbc.sql("SELECT id FROM submission WHERE title = 'Сомнительная заявка'").query(Long.class).single();

        mvc.perform(post("/moderatsiya/" + id).with(master("SUJAVA7")).with(csrf()).param("action", "reject"))
                .andExpect(redirectedUrl("/moderatsiya/" + id));

        assertThat(jdbc.sql("SELECT status FROM submission WHERE id = :id").param("id", id).query(String.class).single())
                .isEqualTo("PENDING");
    }

    @Test
    void безCsrfТокенаКнопкаМастераНеСработает() throws Exception {
        mvc.perform(post("/moderatsiya/1").with(master("SUJAVA7")).param("action", "approve"))
                .andExpect(status().isForbidden());
    }

    @Test
    void безВходаЗаявкуНеПринимаем() throws Exception {
        mvc.perform(post("/api/zayavki").contentType(MediaType.APPLICATION_JSON).content(json("Аноним", "")))
                .andExpect(status().isUnauthorized());

        assertThat(count("Аноним")).isZero();
    }

    @Test
    void заявкаЗапоминаетАвтораИВиднаТолькоЕму() throws Exception {
        long lisa = nextPlayer();
        long fox = nextPlayer();
        mvc.perform(submit(json("Заявка Лисы", ""), lisa)).andExpect(status().isCreated());
        mvc.perform(submit(json("Заявка Лиса", ""), fox)).andExpect(status().isCreated());

        assertThat(jdbc.sql("SELECT author_login FROM submission WHERE title = 'Заявка Лисы'").query(String.class).single())
                .isEqualTo("player" + lisa);

        mvc.perform(get("/api/moi-zayavki").with(player(lisa)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].title").value("Заявка Лисы"))
                .andExpect(jsonPath("$[0].status").value("PENDING"));
    }

    @Test
    void кодВходаМеняетсяНаПропускИПропускРаботает() throws Exception {
        String code = codes.issue(new Player("github", "555", "lisa", false));
        String body = "{\"kod\":\"" + code + "\"}";

        String answer = mvc.perform(post("/api/vhod").contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.login").value("lisa"))
                .andExpect(jsonPath("$.master").value(false))
                .andReturn().getResponse().getContentAsString();
        String token = com.jayway.jsonpath.JsonPath.read(answer, "$.token");

        // Настоящий пропуск и настоящая проверка подписи — без подмены из spring-security-test
        mvc.perform(get("/api/ya").header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.login").value("lisa"));

        // Код одноразовый
        mvc.perform(post("/api/vhod").contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isBadRequest());
        // Испорченный пропуск не пускает
        mvc.perform(get("/api/ya").header("Authorization", "Bearer " + token + "x"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void входССайтаВедётНаGitHubАЧужойАдресНеПринимает() throws Exception {
        mvc.perform(get("/vhod").param("nazad", "https://sujava7.github.io/eretreya-chronicle/predlozhit.html"))
                .andExpect(redirectedUrl("/oauth2/authorization/github"));

        mvc.perform(get("/vhod").param("nazad", "https://evil.example/"))
                .andExpect(redirectedUrl("https://sujava7.github.io/"));
    }

    @Test
    void игрокНеМастерНаМодерациюНеПопадает() throws Exception {
        var notMaster = oauth2Login().oauth2User(new DefaultOAuth2User(
                List.of(new SimpleGrantedAuthority("ROLE_PLAYER")), Map.of("login", "stranger"), "login"));

        mvc.perform(get("/moderatsiya").with(notMaster))
                .andExpect(status().isForbidden())
                .andExpect(forwardedUrl("/vhod-zapreshchen"));
    }
}
