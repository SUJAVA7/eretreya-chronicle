package io.github.sujava7.eretreya.server.submission;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;

import org.junit.jupiter.api.Test;

import io.github.sujava7.eretreya.server.submission.Submission.Status;
import io.github.sujava7.eretreya.server.submission.Submission.Story;

/** Логика правок и очистки текста — без базы. */
class SubmissionLogicTest {

    private final Story original = new Story("Судьба цветка", "Булькан", null, 14, "Нашли цветок.", null);

    @Test
    void вБазуПопадаютТолькоИзменённыеПоля() {
        Story form = new Story("Судьба серого цветка", "Булькан", "Эпоха Сотворения", 14, "Нашли цветок.", null);

        assertThat(SubmissionService.diff(original, form))
                .isEqualTo(new Story("Судьба серого цветка", null, "Эпоха Сотворения", null, null, null));
    }

    @Test
    void очищенноеПолеОтличаетсяОтНетронутого() {
        Story form = new Story("Судьба цветка", null, null, 14, "Нашли цветок.", null);

        assertThat(SubmissionService.diff(original, form).characterName()).isEqualTo("");
    }

    @Test
    void итоговыйТекстСобираетсяИзПравокИОригинала() {
        var s = new Submission(1, Status.PENDING, "ник", "github", "nik", original,
                new Story("Судьба серого цветка", "", null, null, null, null), null, null, null, null, Instant.now(),
                Submission.Note.NONE);

        assertThat(s.current()).isEqualTo(new Story("Судьба серого цветка", null, null, 14, "Нашли цветок.", null));
        assertThat(s.edited()).isTrue();
    }

    @Test
    void лишниеПробелыИУправляющиеСимволыУбираются() {
        var form = new Story("  Судьба \t серого\u0007 цветка ", " ", null, null,
                "Первый абзац.  \r\n\r\n\r\n\r\nВторой абзац.", "");
        Story clean = SubmissionService.clean(form);

        assertThat(clean.title()).isEqualTo("Судьба серого цветка");
        assertThat(clean.characterName()).isNull();
        assertThat(clean.whatHappened()).isEqualTo("Первый абзац.\n\nВторой абзац.");
        assertThat(clean.contemporaries()).isNull();
    }
}
