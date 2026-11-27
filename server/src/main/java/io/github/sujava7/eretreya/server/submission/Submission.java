package io.github.sujava7.eretreya.server.submission;

import java.time.Instant;

/**
 * Заявка игрока, как она лежит в базе.
 *
 * @param original      что прислал игрок (не меняется)
 * @param edits         правки мастера: {@code null} в поле — «не правили», пустая строка — «очистили»
 * @param masterComment причина отказа или пометка мастера
 * @param reviewedBy    логин GitHub мастера, принявшего решение
 */
public record Submission(long id, Status status, String playerName, Story original, Story edits,
                         String masterComment, String reviewedBy, Instant reviewedAt, Instant createdAt) {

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

    /**
     * Текст записи, который можно править: всё, кроме имени игрока.
     * Одна и та же запись описывает и текст игрока, и правки мастера.
     */
    public record Story(String title, String characterName, String epoch, Integer year,
                        String whatHappened, String contemporaries) {

        public static final Story NO_EDITS = new Story(null, null, null, null, null, null);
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

    private static String pick(String edit, String original) {
        if (edit == null) {
            return original;
        }
        return edit.isEmpty() ? null : edit; // пустая строка — мастер поле очистил
    }
}
