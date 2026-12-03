-- Войти теперь можно не только через GitHub, но и через Discord и Google.
-- Автор заявки — пара «служба + номер аккаунта в ней»: номера разных служб могут совпасть, поэтому только вместе.
--   author_provider — github, discord или google
--   author_id       — номер аккаунта в этой службе (у Discord и Google это строки, поэтому VARCHAR)
--   author_login    — логин или ник для показа мастеру; у Google пусто: имени мы у Google не просим

ALTER TABLE submission
    ADD COLUMN author_provider VARCHAR(16),
    ADD COLUMN author_id       VARCHAR(64);

-- Заявки, присланные до этого, — все через GitHub
UPDATE submission
SET author_provider = 'github',
    author_id       = author_github_id::text
WHERE author_github_id IS NOT NULL;

DROP INDEX submission_author_idx;
ALTER TABLE submission DROP COLUMN author_github_id;

-- «Мои заявки»: заявки одного автора, новые сверху
CREATE INDEX submission_author_idx ON submission (author_provider, author_id, created_at DESC);
