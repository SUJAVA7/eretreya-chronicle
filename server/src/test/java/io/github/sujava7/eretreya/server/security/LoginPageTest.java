package io.github.sujava7.eretreya.server.security;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.oauth2Login;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Set;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

import io.github.sujava7.eretreya.server.EretreyaServer.Settings;
import io.github.sujava7.eretreya.server.moderation.Dates;
import io.github.sujava7.eretreya.server.moderation.PageModel;

/** Страница выбора способа входа — без настоящих служб и базы. */
@WebMvcTest(SiteLogin.class)
@Import({Dates.class, PageModel.class, LoginPageTest.Beans.class})
class LoginPageTest {

    @TestConfiguration
    static class Beans {
        @Bean
        Settings settings() {
            return new Settings("https://sujava7.github.io", Set.of("SUJAVA7"), 5, Duration.ofHours(1),
                    Duration.ofSeconds(4), "", Duration.ofDays(30));
        }

        @Bean
        Clock clock() {
            return Clock.fixed(Instant.parse("2026-07-10T10:00:00Z"), ZoneOffset.UTC); // лето
        }
    }

    private static final String SITE_PAGE = "https://sujava7.github.io/eretreya-chronicle/predlozhit.html";

    private static final List<LoginProviders.Way> ALL = List.of(
            new LoginProviders.Way("github", "GitHub", "узнаем только логин"),
            new LoginProviders.Way("discord", "Discord", "узнаем только ник — без почты"),
            new LoginProviders.Way("google", "Google", "узнаем только номер аккаунта — ни имени, ни почты"));

    /** Без пользователя Spring Security тестового веб-слоя пускает не везде — входим «кем-то». */
    private static final RequestPostProcessor SOMEONE = oauth2Login();

    @Autowired
    private MockMvc mvc;

    @MockitoBean
    private LoginProviders providers;

    @MockitoBean
    private AccountUserService users;

    @MockitoBean
    private LoginCodes codes;

    @Test
    void показываетВсеНастроенныеСлужбы() throws Exception {
        when(providers.available()).thenReturn(ALL);

        String html = mvc.perform(get("/vhod").param("nazad", SITE_PAGE).with(SOMEONE))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();

        assertThat(html).contains("data-season=\"summer\"")
                .contains("href=\"/oauth2/authorization/github\"")
                .contains("href=\"/oauth2/authorization/discord\"")
                .contains("href=\"/oauth2/authorization/google\"")
                .contains("ни имени, ни почты")
                .contains("href=\"" + SITE_PAGE + "\"");
    }

    @Test
    void одинСпособ_сразуТуда() throws Exception {
        when(providers.available()).thenReturn(ALL.subList(0, 1));

        mvc.perform(get("/vhod").param("nazad", SITE_PAGE).with(SOMEONE))
                .andExpect(redirectedUrl("/oauth2/authorization/github"));
    }

    @Test
    void черезСразуВНужнуюСлужбу_ноТолькоВНастроенную() throws Exception {
        when(providers.available()).thenReturn(ALL.subList(0, 2)); // Google не настроен

        mvc.perform(get("/vhod").param("nazad", SITE_PAGE).param("cherez", "discord").with(SOMEONE))
                .andExpect(redirectedUrl("/oauth2/authorization/discord"));
        mvc.perform(get("/vhod").param("nazad", SITE_PAGE).param("cherez", "google").with(SOMEONE))
                .andExpect(status().isOk()); // не настроен — показываем выбор
    }
}
