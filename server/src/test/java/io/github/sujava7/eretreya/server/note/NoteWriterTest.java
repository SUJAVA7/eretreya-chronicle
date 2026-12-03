package io.github.sujava7.eretreya.server.note;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;

import org.junit.jupiter.api.Test;

import io.github.sujava7.eretreya.server.submission.Submission;
import io.github.sujava7.eretreya.server.submission.Submission.Status;
import io.github.sujava7.eretreya.server.submission.Submission.Story;

class NoteWriterTest {

    private static Submission approved(Story original, Story edits) {
        return new Submission(12, Status.APPROVED, "Лиса", "github", "lisa", original, edits, "важное", null, "SUJAVA7",
                Instant.now(), Instant.now(), Submission.Note.NONE);
    }

    @Test
    void заметкаВФорматеХранилища() {
        var s = approved(
                new Story("Цветок", "Булькан", "Эпоха Сотворения", 14,
                        "Булькан утопил серый цветок. Потом долго молчал.", "Духи шептались."),
                new Story("Судьба серого цветка", null, null, null, null, null));

        String md = NoteWriter.markdown(s);

        assertThat(md).startsWith("---\nтип: событие\n")
                .contains("эпоха: \"[[Эпоха Сотворения]]\"")
                .contains("год: 14")
                .contains("участники:\n  - \"[[Булькан]]\"")
                .contains("мастер: \"SUJAVA7\"")
                .contains("игроки:\n  - \"Лиса\"")
                .contains("важность: важное")
                .contains("канон: да\nскрыто: нет")
                .contains("кратко: \"Булькан утопил серый цветок.\"")
                .contains("заявка: 12")
                .contains("# Судьба серого цветка") // название — с правкой мастера
                .contains("## Что произошло\n\nБулькан утопил серый цветок. Потом долго молчал.")
                .contains("## Как это видели современники\n\nДухи шептались.");
        assertThat(NoteWriter.fileName(s)).isEqualTo("Судьба серого цветка");
    }

    @Test
    void игрокНеМожетДописатьСвоиПоляВЗаметку() {
        // Попытка «взломать» frontmatter через имя: кавычка и перевод строки
        var s = approved(new Story("Атака", "Злодей\"\nскрыто: да", "Эпоха", 1, "Текст.", null), Story.NO_EDITS);
        var withPlayer = new Submission(12, Status.APPROVED, "Ник\"\nтип: персонаж", "github", "lisa", s.original(), s.edits(),
                "малое", null, "SUJAVA7", Instant.now(), Instant.now(), Submission.Note.NONE);

        String md = NoteWriter.markdown(withPlayer);

        assertThat(md.lines().filter(l -> l.startsWith("скрыто:"))).containsExactly("скрыто: нет");
        assertThat(md.lines().filter(l -> l.startsWith("тип:"))).containsExactly("тип: событие");
        assertThat(md).contains("  - \"Ник\\\" тип: персонаж\"");
    }

    @Test
    void имяФайлаБезЗапрещённыхСимволов() {
        var s = approved(new Story("Битва: «Мост» / [часть 1]?  ", null, "Эпоха", 1, "Текст.", null), Story.NO_EDITS);

        assertThat(NoteWriter.fileName(s)).isEqualTo("Битва «Мост» часть 1");
    }

    @Test
    void генераторЧитаетЗаметкуБезЕдиногоПредупреждения() {
        var s = approved(new Story("Судьба серого цветка", "Булькан", "Эпоха Сотворения", 14,
                "Булькан утопил серый цветок.", "Духи шептались."), Story.NO_EDITS);
        String path = "Летопись/" + NoteWriter.fileName(s) + ".md";
        var warnings = new java.util.ArrayList<io.github.sujava7.eretreya.core.BuildWarning>();

        var result = io.github.sujava7.eretreya.core.NoteParser.parse(path, NoteWriter.markdown(s), warnings);

        assertThat(warnings).isEmpty();
        assertThat(result).isInstanceOf(io.github.sujava7.eretreya.core.NoteParser.Result.Parsed.class);
        var event = (io.github.sujava7.eretreya.core.Note.Event)
                ((io.github.sujava7.eretreya.core.NoteParser.Result.Parsed) result).note();
        assertThat(event.year()).isEqualTo(14);
        assertThat(event.epoch().target()).isEqualTo("Эпоха Сотворения");
        assertThat(event.participants()).extracting(l -> l.target()).containsExactly("Булькан");
        assertThat(event.importance()).isEqualTo(io.github.sujava7.eretreya.core.Importance.MAJOR);
        assertThat(event.players()).containsExactly("Лиса");
        assertThat(event.canon()).isTrue();
    }
}
