package io.github.sujava7.eretreya.server.submission;

import java.time.Instant;

/**
 * Заявка игрока, как она лежит в базе.
 *
 * @param playerName    имя или ник в игре, как игрок сам его написал
 * @param authorProvider через что вошёл автор: {@code github}, {@code discord}, {@code google};
 *                      {@code null} у заявок, присланных до входа на сайт
 * @param authorLogin   логин GitHub или ник Discord автора; у Google и старых заявок {@code null}
 * @param original      что прислал игрок (не меняется)
 * @param edits         правки мастера: {@code null} в поле — «не правили», пустая строка — «очистили»
 * @param importance    важность, выбранная мастером при одобрении ({@code малое}, {@code важное}, {@code великое})
 * @param masterComment причина отказа или пометка мастера
 * @param reviewedBy    логин GitHub мастера, принявшего решение
 * @param note          что стало с заметкой в хранилище (только у одобренных)
 */
public record Submission(long id, Status status, String playerName, String authorProvider, String authorLogin,
                         Story original, Story edits,
                         String importance, String masterComment, String reviewedBy, Instant reviewedAt,
                         Instant createdAt, Note note) {

    public enum Status {
        PENDING("на проверке"), APPROVED("одобрено"), REJECTED("отклонено");

        private final String label;

        Status(String label) {
            this.label = label;
        }

        public String label() {
            return label;
        }
    }

    /** Допустимые значения важности — те же, что в поле «важность» заметки. */
    public static final java.util.List<String> IMPORTANCE = java.util.List.of("малое", "важное", "великое");

    /**
     * Текст записи, который можно править: всё, кроме имени игрока.
     * Одна и та же запись описывает и текст игрока, и правки мастера.
     */
    public record Story(String title, String characterName, String epoch, Integer year,
                        String whatHappened, String contemporaries) {

        public static final Story NO_EDITS = new Story(null, null, null, null, null, null);
    }

    /**
     * Заметка в хранилище.
     *
     * @param path   путь в eretreya-vault, например {@code Летопись/Судьба серого цветка.md}; {@code null} — ещё нет
     * @param commit коммит, которым заметка создана
     * @param error  почему создать не удалось
     */
    public record Note(String path, String commit, String error) {

        public static final Note NONE = new Note(null, null, null);

        public boolean created() {
            return path != null;
        }
    }

    /** Итоговый текст: правка мастера, если она есть, иначе текст игрока. Его и увидит летопись. */
    public Story current() {
        return new Story(
                pick(edits.title(), original.title()),
                pick(edits.characterName(), original.characterName()),
                pick(edits.epoch(), original.epoch()),
                edits.year() != null ? edits.year() : original.year(),
                pick(edits.whatHappened(), original.whatHappened()),
                pick(edits.contemporaries(), original.contemporaries()));
    }

    public boolean edited() {
        return !edits.equals(Story.NO_EDITS);
    }

    /** Одобрена, а заметки нет — значит, на странице модерации нужна кнопка «Повторить». */
    public boolean noteMissing() {
        return status == Status.APPROVED && !note.created();
    }

    private static String pick(String edit, String original) {
        if (edit == null) {
            return original;
        }
        return edit.isEmpty() ? null : edit; // пустая строка — мастер поле очистил
    }
}
