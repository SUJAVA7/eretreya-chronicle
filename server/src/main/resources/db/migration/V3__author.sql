-- Вход игроков через GitHub: у заявки появляется автор.
--
-- Храним числовой id GitHub, а не только логин: логин на GitHub можно сменить, и тогда старый
-- достанется кому-то другому. id не меняется никогда, по нему и ищем «мои заявки».
-- Логин — чтобы мастер видел, кто прислал. Других данных GitHub (почта, имя, аватар) не берём.
-- У заявок, присланных до этой миграции, автора нет (NULL).

ALTER TABLE submission
    ADD COLUMN author_github_id BIGINT,
    ADD COLUMN author_login     VARCHAR(39);   -- 39 — максимум длины логина у GitHub

-- «Мои заявки»: все заявки одного автора, новые сверху
CREATE INDEX submission_author_idx ON submission (author_github_id, created_at DESC);
