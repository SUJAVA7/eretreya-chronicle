package io.github.sujava7.eretreya.core;

import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Вики-ссылка Obsidian: {@code [[Цель]]}, {@code [[Цель|текст]]}, {@code [[Цель#Раздел]]}.
 *
 * @param target  имя заметки, на которую ведёт ссылка
 * @param section раздел внутри заметки или {@code null}
 * @param label   текст ссылки, если он отличается от имени, или {@code null}
 */
public record WikiLink(String target, String section, String label) {

    /** Одна вики-ссылка целиком. Группы: 1 — цель, 2 — раздел, 3 — текст. */
    public static final Pattern PATTERN =
            Pattern.compile("\\[\\[([^\\[\\]|#]+)(?:#([^\\[\\]|]+))?(?:\\|([^\\[\\]]+))?]]");

    public WikiLink {
        target = target.strip();
        section = blankToNull(section);
        label = blankToNull(label);
    }

    public static WikiLink of(String target) {
        return new WikiLink(target, null, null);
    }

    /**
     * Разбирает значение поля: {@code "[[Целест]]"}. Ради удобства принимает и просто {@code Целест}
     * без скобок — так иногда пишут в панели свойств Obsidian.
     */
    public static Optional<WikiLink> parseValue(String value) {
        if (value == null || value.isBlank()) {
            return Optional.empty();
        }
        Matcher m = PATTERN.matcher(value.strip());
        if (m.matches()) {
            return Optional.of(new WikiLink(m.group(1), m.group(2), m.group(3)));
        }
        return Optional.of(of(value));
    }

    /** Что показывать на странице: текст ссылки или имя заметки. */
    public String text() {
        return label != null ? label : target;
    }

    private static String blankToNull(String s) {
        return s == null || s.isBlank() ? null : s.strip();
    }
}
