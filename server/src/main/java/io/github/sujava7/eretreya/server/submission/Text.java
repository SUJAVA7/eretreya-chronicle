package io.github.sujava7.eretreya.server.submission;

/** Приведение текста из формы к порядку: без лишних пробелов, невидимых символов и пустых строк подряд. */
final class Text {

    private Text() {
    }

    /** Однострочное поле: пробелы по краям и внутри схлопываются; пустое — {@code null}. */
    static String clean(String s) {
        if (s == null) {
            return null;
        }
        String result = stripControl(s).replaceAll("\\s+", " ").strip();
        return result.isEmpty() ? null : result;
    }

    /** Многострочное поле: абзацы сохраняем, но не больше одной пустой строки подряд. */
    static String cleanMultiline(String s) {
        if (s == null) {
            return null;
        }
        String result = stripControl(s.replace("\r\n", "\n").replace('\r', '\n'))
                .replaceAll("[ \\t]+\n", "\n")
                .replaceAll("\n{3,}", "\n\n")
                .strip();
        return result.isEmpty() ? null : result;
    }

    /** Убираем управляющие символы (кроме перевода строки и табуляции) — им не место в летописи. */
    private static String stripControl(String s) {
        return s.replaceAll("[\\p{Cc}&&[^\\n\\t]]", "");
    }
}
