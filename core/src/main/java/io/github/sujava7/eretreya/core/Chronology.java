package io.github.sujava7.eretreya.core;

import java.text.Collator;
import java.util.Comparator;
import java.util.Locale;

/** Порядок событий в летописи. */
public final class Chronology {

    /** Сравнение строк по правилам русского алфавита (а «ё» стоит рядом с «е», а не после «я»). */
    public static final Comparator<String> RUSSIAN = Collator.getInstance(Locale.of("ru"))::compare;

    /**
     * год → сезон (без сезона — в начале года) → порядок (без порядка — в конце) → название.
     * События без года уходят в самый конец.
     */
    public static final Comparator<Note.Event> BY_TIME = Comparator
            .comparing(Note.Event::year, Comparator.nullsLast(Comparator.naturalOrder()))
            .thenComparing(Note.Event::season, Comparator.nullsFirst(Comparator.naturalOrder()))
            .thenComparing(Note.Event::order, Comparator.nullsLast(Comparator.naturalOrder()))
            .thenComparing(Note.Event::name, RUSSIAN);

    private Chronology() {
    }
}
