package io.github.sujava7.eretreya.server.security;

import io.github.sujava7.eretreya.server.submission.Author;

/**
 * Вошедший через GitHub человек — игрок или мастер.
 *
 * @param githubId числовой id на GitHub (не меняется, в отличие от логина)
 * @param login    логин GitHub
 * @param master   есть ли логин в списке мастеров
 */
public record Player(long githubId, String login, boolean master) {

    /** Тот же человек как автор заявки. */
    public Author author() {
        return new Author(githubId, login);
    }
}
