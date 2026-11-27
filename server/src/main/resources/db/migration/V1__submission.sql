-- Заявки игроков на записи в летопись.
--
-- Flyway выполняет этот файл один раз и запоминает это в своей таблице flyway_schema_history.
-- Уже выполненные миграции не меняют: любое изменение схемы — новым файлом V2__…, V3__… .

CREATE TABLE submission (
    id                     BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    status                 VARCHAR(10)  NOT NULL DEFAULT 'PENDING'
                           CHECK (status IN ('PENDING', 'APPROVED', 'REJECTED')),

    -- Что прислал игрок. После записи эти поля не меняются: по ним всегда видно исходный текст.
    player_name            VARCHAR(60)  NOT NULL,   -- имя или ник, как игрок сам указал; других личных данных не храним
    title                  VARCHAR(150) NOT NULL,   -- название события = имя будущей заметки
    character_name         VARCHAR(120),
    epoch                  VARCHAR(120),
    world_year             INTEGER      CHECK (world_year >= 0),
    what_happened          TEXT         NOT NULL,
    contemporaries         TEXT,

    -- Правки мастера. NULL — поле не правили (берётся текст игрока), пустая строка — мастер поле очистил.
    edited_title           VARCHAR(150),
    edited_character_name  VARCHAR(120),
    edited_epoch           VARCHAR(120),
    edited_world_year      INTEGER      CHECK (edited_world_year >= 0),
    edited_what_happened   TEXT,
    edited_contemporaries  TEXT,

    -- Решение мастера
    master_comment         TEXT,
    reviewed_by            VARCHAR(39),             -- логин GitHub мастера (39 — максимум у GitHub)
    reviewed_at            TIMESTAMPTZ,
    created_at             TIMESTAMPTZ  NOT NULL DEFAULT now(),

    -- Решение есть тогда и только тогда, когда заявка уже не на проверке
    CONSTRAINT submission_review_consistent
        CHECK ((status = 'PENDING') = (reviewed_at IS NULL AND reviewed_by IS NULL)),
    -- Отказ всегда с объяснением для игрока
    CONSTRAINT submission_rejection_explained
        CHECK (status <> 'REJECTED' OR length(trim(master_comment)) > 0)
);

-- Страница модерации чаще всего просит «все на проверке, новые сверху»
CREATE INDEX submission_status_created_idx ON submission (status, created_at DESC);
