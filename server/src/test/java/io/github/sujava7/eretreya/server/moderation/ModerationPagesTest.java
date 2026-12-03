package io.github.sujava7.eretreya.server.moderation;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.oauth2Login;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.oauth2.core.user.DefaultOAuth2User;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

import io.github.sujava7.eretreya.server.note.NotePublisher;
import io.github.sujava7.eretreya.server.submission.Submission;
import io.github.sujava7.eretreya.server.submission.Submission.Note;
import io.github.sujava7.eretreya.server.submission.Submission.Status;
import io.github.sujava7.eretreya.server.submission.Submission.Story;
import io.github.sujava7.eretreya.server.submission.SubmissionService;

/**
 * Шаблоны страниц модерации: что они собираются без ошибок и показывают нужное.
 * Только веб-слой (без базы и Docker): сервис заявок подменён, заявки — выдуманные.
 */
@WebMvcTest(ModerationController.class)
@Import({Dates.class, ModerationPagesTest.FixedClock.class})
class ModerationPagesTest {

    /** «Сегодня» — 10 апреля: весна. */
    @TestConfiguration
    static class FixedClock {
        @Bean
        Clock clock() {
            return Clock.fixed(Instant.parse("2026-04-10T10:00:00Z"), ZoneOffset.UTC);
        }
    }

    private static final RequestPostProcessor MASTER = oauth2Login().oauth2User(new DefaultOAuth2User(
            List.of(new SimpleGrantedAuthority("ROLE_MASTER")), Map.of("login", "SUJAVA7"), "login"));

    private static final Instant SENT = Instant.parse("2026-04-08T18:30:00Z");

    private static final Story ORIGINAL = new Story("Серый цветок у ручья", "Пень Пенькович", "Эпоха Сотворения", 14,
            "Духи нашли у ручья цветок, который не был ни зелёным, ни синим, а серым.", null);

    /** На проверке, мастер поправил название и год. */
    private static final Submission EDITED = new Submission(7, Status.PENDING, "Лиса", "github", "lisa", ORIGINAL,
            new Story("Первый серый цветок", null, null, 15, null, null), null, null, null, null, SENT, Note.NONE);

    /** Отклонена с комментарием. */
    private static final Submission REJECTED = new Submission(3, Status.REJECTED, "Ник", "github", "nik",
            new Story("Пень летает", null, null, null, "Пень Пенькович взлетел над лесом.", null), Story.NO_EDITS,
            null, "Духи земли не летают — перепиши, пожалуйста.", "SUJAVA7", SENT.plusSeconds(3600), SENT, Note.NONE);

    @Autowired
    private MockMvc mvc;

    @MockitoBean
    private SubmissionService service;

    @MockitoBean
    private NotePublisher notes;

    @Test
    void listShowsCardsInSeasonTheme() throws Exception {
        when(service.list(Status.PENDING)).thenReturn(List.of(EDITED));
        when(service.counts()).thenReturn(Map.of(Status.PENDING, 1L, Status.APPROVED, 0L, Status.REJECTED, 1L));

        String html = page("/moderatsiya");

        assertThat(html).contains("data-season=\"spring\"")
                .contains("class=\"card pending\"")
                .contains("Первый серый цветок")
                .contains("с правками")
                .contains("SUJAVA7");
    }

    @Test
    void emptyListSaysSo() throws Exception {
        when(service.list(Status.PENDING)).thenReturn(List.of());
        when(service.counts()).thenReturn(Map.of(Status.PENDING, 0L, Status.APPROVED, 0L, Status.REJECTED, 0L));

        assertThat(page("/moderatsiya")).contains("Новых заявок нет");
    }

    @Test
    void detailMarksOnlyEditedFields() throws Exception {
        when(service.find(7)).thenReturn(Optional.of(EDITED));

        String html = page("/moderatsiya/7");

        // Поправлены название и год — у них метка «правка», у остальных полей нет
        assertThat(html.split("class=\"changed\"", -1)).hasSize(3);
        assertThat(html).contains("value=\"Первый серый цветок\"")
                .contains("Серый цветок у ручья") // подлинник слева
                .doesNotContain("<fieldset disabled");
    }

    @Test
    void decidedSubmissionIsReadOnly() throws Exception {
        when(service.find(3)).thenReturn(Optional.of(REJECTED));

        String html = page("/moderatsiya/3");

        assertThat(html).contains("<fieldset disabled")
                .contains("Духи земли не летают")
                .contains("class=\"badge rejected\"");
    }

    /** Шрифты из WebJars — по адресу без версии (его пишет moderatsiya.css), благодаря webjars-locator-lite. */
    @Test
    void fontsAreServedFromWebJars() throws Exception {
        for (String font : List.of("fontsource__alegreya/files/alegreya-cyrillic-400-normal.woff2",
                "fontsource__alegreya-sc/files/alegreya-sc-cyrillic-400-normal.woff2")) {
            mvc.perform(get("/webjars/" + font).with(MASTER)).andExpect(status().isOk());
        }
    }

    @Test
    void seasonFollowsTheCalendar() {
        assertThat(Dates.season(LocalDate.of(2026, 12, 1))).isEqualTo("winter");
        assertThat(Dates.season(LocalDate.of(2027, 2, 28))).isEqualTo("winter");
        assertThat(Dates.season(LocalDate.of(2026, 3, 1))).isEqualTo("spring");
        assertThat(Dates.season(LocalDate.of(2026, 8, 31))).isEqualTo("summer");
        assertThat(Dates.season(LocalDate.of(2026, 11, 30))).isEqualTo("autumn");
    }

    private String page(String url) throws Exception {
        return mvc.perform(get(url).with(MASTER))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
    }
}
