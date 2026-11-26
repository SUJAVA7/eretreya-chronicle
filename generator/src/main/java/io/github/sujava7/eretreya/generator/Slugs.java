package io.github.sujava7.eretreya.generator;

import java.util.Locale;
import java.util.Map;

/**
 * Имена файлов страниц из названий заметок: «Судьба серого цветка» → {@code sudba-serogo-tsvetka}.
 *
 * <p>Кириллица в адресах работает, но при копировании превращается в
 * {@code %D0%A1%D1%83%D0%B4...}, и такой ссылкой неудобно делиться в чате группы. Поэтому транслит.
 */
public final class Slugs {

    private static final Map<Character, String> TRANSLIT = Map.ofEntries(
            Map.entry('а', "a"), Map.entry('б', "b"), Map.entry('в', "v"), Map.entry('г', "g"),
            Map.entry('д', "d"), Map.entry('е', "e"), Map.entry('ё', "e"), Map.entry('ж', "zh"),
            Map.entry('з', "z"), Map.entry('и', "i"), Map.entry('й', "y"), Map.entry('к', "k"),
            Map.entry('л', "l"), Map.entry('м', "m"), Map.entry('н', "n"), Map.entry('о', "o"),
            Map.entry('п', "p"), Map.entry('р', "r"), Map.entry('с', "s"), Map.entry('т', "t"),
            Map.entry('у', "u"), Map.entry('ф', "f"), Map.entry('х', "kh"), Map.entry('ц', "ts"),
            Map.entry('ч', "ch"), Map.entry('ш', "sh"), Map.entry('щ', "shch"), Map.entry('ъ', ""),
            Map.entry('ы', "y"), Map.entry('ь', ""), Map.entry('э', "e"), Map.entry('ю', "yu"),
            Map.entry('я', "ya"));

    private Slugs() {
    }

    public static String slug(String name) {
        StringBuilder sb = new StringBuilder();
        for (char c : name.toLowerCase(Locale.ROOT).toCharArray()) {
            if (TRANSLIT.containsKey(c)) {
                sb.append(TRANSLIT.get(c));
            } else if (c >= 'a' && c <= 'z' || c >= '0' && c <= '9') {
                sb.append(c);
            } else {
                sb.append('-');
            }
        }
        // Схлопываем повторы дефисов и убираем их по краям
        String slug = sb.toString().replaceAll("-{2,}", "-").replaceAll("^-|-$", "");
        return slug.isEmpty() ? "zapis" : slug;
    }
}
