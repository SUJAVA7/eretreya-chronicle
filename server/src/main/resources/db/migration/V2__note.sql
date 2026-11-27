-- Этап 8: одобренная заявка превращается в заметку Obsidian.
-- Новый файл, а не правка V1: уже выполненные миграции Flyway не меняют (он сверяет их контрольные суммы).

-- Важность, которую мастер выбирает при одобрении (как поле «важность» в заметке)
ALTER TABLE submission
    ADD COLUMN importance VARCHAR(10) CHECK (importance IN ('малое', 'важное', 'великое'));

-- Что стало с заметкой в хранилище
ALTER TABLE submission
    ADD COLUMN note_path   VARCHAR(300),  -- путь созданной заметки, например «Летопись/Судьба серого цветка.md»
    ADD COLUMN note_commit VARCHAR(40),   -- коммит в eretreya-vault, которым она создана
    ADD COLUMN note_error  TEXT;          -- почему не получилось (тогда на странице модерации есть «Повторить»)

-- Одобренная заявка всегда с важностью; заметка бывает только у одобренной
ALTER TABLE submission
    ADD CONSTRAINT submission_approved_has_importance
        CHECK (status <> 'APPROVED' OR importance IS NOT NULL),
    ADD CONSTRAINT submission_note_only_when_approved
        CHECK (note_path IS NULL OR status = 'APPROVED');
