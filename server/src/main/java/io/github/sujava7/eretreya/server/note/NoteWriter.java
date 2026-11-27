package io.github.sujava7.eretreya.server.note;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import io.github.sujava7.eretreya.server.submission.Submission;
import io.github.sujava7.eretreya.server.submission.Submission.Story;

/**
 * Одобренная заявка → текст заметки Obsidian в формате хранилища (docs/note-format.md, тип «событие»).
 *
 * <p>Здесь нет ни сети, ни базы — только строки. Поэтому формат легко проверить тестом.
 *
 * <p>Безопасность: всё, что пришло от игрока, в полях (frontmatter) записывается строкой в двойных
 * кавычках с экранированием. Значит, игрок не может «дописать» в заметку свои поля, например
 * {@code скрыто: нет} поверх чужой тайны или лишний {@code тип}.
 */
public final class NoteWriter {

    /** Символы, которые нельзя в имени файла Windows, и те, что ломают вики-ссылки Obsidian. */
    private static final Pattern BAD_FILENAME_CHARS = Pattern.compile("[\\\\/:*?\"<>|#^\\[\\]\\p{Cc}]");
    private static final Pattern SENTENCE_END = Pattern.compile("[.!?…](\\s|$)");

    private NoteWriter() {
    }

    /** Имя файла без «.md»: название события, очищенное от недопустимых символов. */
    public static String fileName(Submission s) {
        String title = s.current().title();
        String name = BAD_FILENAME_CHARS.matcher(title == null ? "" : title).replaceAll(" ")
                .replaceAll("\\s+", " ")
                .strip()
                .replaceAll("[. ]+$", ""); // Windows не любит точку и пробел в конце имени
        if (name.length() > 120) {
            name = name.substring(0, 120).strip();
        }
        return name.isEmpty() ? "Запись игрока №" + s.id() : name;
    }

    /** Полный текст заметки. */
    public static String markdown(Submission s) {
        Story story = s.current();
        List<String> lines = new ArrayList<>();
        lines.add("---");
        lines.add("тип: событие");
        lines.add("эпоха: " + quote(link(story.epoch())));
        lines.add("год: " + (story.year() == null ? "" : story.year()));
        lines.add("сезон:");
        lines.add("порядок:");
        lines.add("место:");
        if (story.characterName() == null) {
            lines.add("участники: []");
        } else {
            lines.add("участники:");
            lines.add("  - " + quote(link(story.characterName())));
        }
        lines.add("роды: []");
        lines.add("сессия:");
        lines.add("мастер: " + quote(s.reviewedBy()));
        lines.add("игроки:");
        lines.add("  - " + quote(s.playerName()));
        lines.add("важность: " + s.importance());
        lines.add("канон: да");
        lines.add("скрыто: нет");
        lines.add("кратко: " + quote(summary(story.whatHappened())));
        lines.add("заявка: " + s.id() + "  # создано сервером летописи из заявки игрока");
        lines.add("---");
        lines.add("");
        lines.add("# " + fileName(s));
        lines.add("");
        lines.add("## Что произошло");
        lines.add("");
        lines.add(story.whatHappened());
        lines.add("");
        lines.add("## Как это видели современники");
        lines.add("");
        if (story.contemporaries() != null) {
            lines.add(story.contemporaries());
            lines.add("");
        }
        lines.add("## Дословно");
        lines.add("");
        lines.add("## Последствия");
        lines.add("");
        return String.join("\n", lines);
    }

    /** Строка YAML в двойных кавычках: экранируем «\» и «"», переводы строк в однострочных полях не бывают. */
    static String quote(String value) {
        if (value == null) {
            return "\"\"";
        }
        return '"' + value.replace("\\", "\\\\").replace("\"", "\\\"").replace("\n", " ") + '"';
    }

    /** Вики-ссылка: «Булькан» → «[[Булькан]]». Скобки и «|» из имени убираем — они ломают ссылку. */
    static String link(String name) {
        if (name == null) {
            return null;
        }
        String clean = name.replaceAll("[\\[\\]|#^]", "").strip();
        return clean.isEmpty() ? null : "[[" + clean + "]]";
    }

    /** Первое предложение рассказа (не длиннее 160 символов) — для подсказки на линии времени. */
    static String summary(String text) {
        if (text == null) {
            return null;
        }
        String firstParagraph = text.strip().split("\n", 2)[0];
        Matcher m = SENTENCE_END.matcher(firstParagraph);
        String sentence = m.find() ? firstParagraph.substring(0, m.start() + 1) : firstParagraph;
        return sentence.length() <= 160 ? sentence : sentence.substring(0, 159).strip() + "…";
    }
}
