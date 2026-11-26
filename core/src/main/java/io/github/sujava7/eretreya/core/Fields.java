package io.github.sujava7.eretreya.core;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * Поля одной заметки (frontmatter) с «вежливыми» геттерами.
 *
 * <p>YAML отдаёт поля как {@code Map<String, Object>}, где значение может оказаться чем угодно:
 * строкой, числом, списком. Каждый геттер здесь пытается понять, что имел в виду мастер, а если
 * не получается — не бросает исключение, а записывает понятное предупреждение и возвращает
 * {@code null}. Так одна ошибка в заметке не роняет сборку всего сайта.
 */
public final class Fields {

    private final Map<String, Object> values;
    private final String file;
    private final String prefix;
    private final List<BuildWarning> warnings;

    public Fields(Map<String, Object> values, String file, List<BuildWarning> warnings) {
        this(values, file, "", warnings);
    }

    private Fields(Map<String, Object> values, String file, String prefix, List<BuildWarning> warnings) {
        this.values = values;
        this.file = file;
        this.prefix = prefix;
        this.warnings = warnings;
    }

    public void warn(String message) {
        warnings.add(new BuildWarning(file, message));
    }

    /** Есть ли поле в заметке (даже пустое). */
    public boolean has(String key) {
        return values.containsKey(key);
    }

    /** Поле должно быть в заметке, но может быть пустым (например {@code род:} у духа). */
    public void requirePresent(String key) {
        if (!has(key)) {
            warn("нет поля «" + name(key) + "»");
        }
    }

    // ---------- строки ----------

    public String text(String key) {
        Object v = values.get(key);
        return switch (v) {
            case null -> null;
            case String s -> s.isBlank() ? null : s.strip();
            case Number n -> n.toString();
            case Boolean b -> b ? "да" : "нет";
            default -> {
                warn("поле «" + name(key) + "» должно быть одной строкой");
                yield null;
            }
        };
    }

    public String requiredText(String key) {
        String s = text(key);
        if (s == null) {
            missing(key);
        }
        return s;
    }

    /** Список строк, например {@code игроки: [ник1, ник2]}. Одну строку тоже примем как список. */
    public List<String> texts(String key) {
        Object v = values.get(key);
        List<String> result = new ArrayList<>();
        switch (v) {
            case null -> { }
            case String s when !s.isBlank() -> result.add(s.strip());
            case String s -> { }
            case List<?> list -> {
                for (Object item : list) {
                    if (item != null && !item.toString().isBlank()) {
                        result.add(item.toString().strip());
                    }
                }
            }
            default -> warn("поле «" + name(key) + "» должно быть списком");
        }
        return result;
    }

    // ---------- числа ----------

    public Integer integer(String key) {
        Object v = values.get(key);
        return switch (v) {
            case null -> null;
            case Integer i -> i;
            case Long l when l >= Integer.MIN_VALUE && l <= Integer.MAX_VALUE -> l.intValue();
            case String s when s.isBlank() -> null;
            case String s when s.strip().matches("-?\\d+") -> Integer.parseInt(s.strip());
            default -> {
                warn("«" + name(key) + ": " + v + "» — здесь нужно целое число");
                yield null;
            }
        };
    }

    /**
     * @param consequence что будет, если числа нет, — дописывается к предупреждению
     *                    (например «событие не попадёт на линию времени»)
     */
    public Integer requiredInteger(String key, String consequence) {
        Integer i = integer(key);
        Object raw = values.get(key);
        // Если значение было, но не число, integer() уже предупредил — второй раз не ругаемся
        boolean empty = raw == null || raw instanceof String s && s.isBlank();
        if (i == null && empty) {
            warn((has(key) ? "пустое поле «" : "нет поля «") + name(key) + "»"
                    + (consequence == null ? "" : " — " + consequence));
        }
        return i;
    }

    // ---------- да / нет ----------

    /** {@code да}/{@code нет} или {@code true}/{@code false}. Возвращает {@code null}, если не понять. */
    public Boolean yesNo(String key) {
        Object v = values.get(key);
        if (v instanceof Boolean b) {
            return b;
        }
        if (v instanceof String s) {
            switch (s.strip().toLowerCase()) {
                case "да" -> { return true; }
                case "нет" -> { return false; }
                default -> { }
            }
        }
        if (v == null) {
            missing(key);
        } else {
            warn("«" + name(key) + ": " + v + "» — допустимо: да, нет");
        }
        return null;
    }

    // ---------- ссылки ----------

    public WikiLink link(String key) {
        return toLink(key, values.get(key));
    }

    public WikiLink requiredLink(String key) {
        WikiLink link = link(key);
        if (link == null) {
            missing(key);
        }
        return link;
    }

    public List<WikiLink> links(String key) {
        Object v = values.get(key);
        List<WikiLink> result = new ArrayList<>();
        if (v instanceof List<?> list && !isUnquotedLink(v)) {
            for (Object item : list) {
                WikiLink link = toLink(key, item);
                if (link != null) {
                    result.add(link);
                }
            }
        } else {
            WikiLink single = toLink(key, v);
            if (single != null) {
                result.add(single);
            }
        }
        return result;
    }

    private WikiLink toLink(String key, Object v) {
        if (v == null) {
            return null;
        }
        if (v instanceof String s) {
            return WikiLink.parseValue(s).orElse(null);
        }
        // Частая ошибка: место: [[Целест]] без кавычек. YAML читает это как список в списке.
        if (isUnquotedLink(v)) {
            String target = ((List<?>) ((List<?>) v).getFirst()).getFirst().toString();
            warn("поле «" + name(key) + "»: возьми ссылку в кавычки — \"[[" + target + "]]\"");
            return WikiLink.of(target);
        }
        warn("поле «" + name(key) + "» должно быть ссылкой вида \"[[Название]]\"");
        return null;
    }

    private static boolean isUnquotedLink(Object v) {
        return v instanceof List<?> outer && outer.size() == 1
                && outer.getFirst() instanceof List<?> inner && inner.size() == 1
                && inner.getFirst() instanceof String;
    }

    // ---------- выбор из списка ----------

    /** Значение из фиксированного списка, например {@code важность: великое}. */
    public <E extends Enum<E> & Keyed> E choice(String key, Class<E> type, boolean required) {
        String s = text(key);
        if (s == null) {
            if (required) {
                missing(key);
            }
            return null;
        }
        for (E e : type.getEnumConstants()) {
            if (e.key().equalsIgnoreCase(s)) {
                return e;
            }
        }
        String allowed = Arrays.stream(type.getEnumConstants()).map(Keyed::key).collect(Collectors.joining(", "));
        warn("«" + name(key) + ": " + s + "» — допустимо: " + allowed);
        return null;
    }

    // ---------- вложенные списки ----------

    /** Список вложенных объектов, например {@code связи}. Каждый элемент — свои {@link Fields}. */
    public List<Fields> objects(String key) {
        Object v = values.get(key);
        List<Fields> result = new ArrayList<>();
        if (v == null) {
            return result;
        }
        if (!(v instanceof List<?> list)) {
            warn("поле «" + name(key) + "» должно быть списком");
            return result;
        }
        for (int i = 0; i < list.size(); i++) {
            String itemPrefix = prefix + key + "[" + (i + 1) + "].";
            if (list.get(i) instanceof Map<?, ?> map) {
                @SuppressWarnings("unchecked")
                Map<String, Object> m = (Map<String, Object>) map;
                result.add(new Fields(m, file, itemPrefix, warnings));
            } else {
                warn("«" + itemPrefix.substring(0, itemPrefix.length() - 1) + "» — ожидались поля (род, вид, с, по)");
            }
        }
        return result;
    }

    // ---------- служебное ----------

    private void missing(String key) {
        warn((has(key) ? "пустое поле «" : "нет поля «") + name(key) + "»");
    }

    private String name(String key) {
        return prefix + key;
    }
}
