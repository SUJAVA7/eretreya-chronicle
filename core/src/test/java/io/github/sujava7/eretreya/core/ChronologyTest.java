package io.github.sujava7.eretreya.core;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.stream.Stream;

import org.junit.jupiter.api.Test;

class ChronologyTest {

    private static Note.Event event(String name, Integer year, Season season, Integer order) {
        var info = new Note.Info(name, name + ".md", NoteType.EVENT, true, null, List.of(), "");
        return new Note.Event(info, null, year, null, season, order, null, List.of(), List.of(), null,
                null, List.of(), Importance.MINOR);
    }

    @Test
    void годСезонПорядокНазвание() {
        var sorted = Stream.of(
                        event("Без года", null, null, null),
                        event("Осень 14", 14, Season.AUTUMN, null),
                        event("Весна 14 второе", 14, Season.SPRING, 2),
                        event("Весна 14 первое", 14, Season.SPRING, 1),
                        event("14 без сезона", 14, null, null),
                        event("Год 1", 1, null, null))
                .sorted(Chronology.BY_TIME)
                .map(Note::name)
                .toList();

        assertThat(sorted).containsExactly(
                "Год 1", "14 без сезона", "Весна 14 первое", "Весна 14 второе", "Осень 14", "Без года");
    }
}
