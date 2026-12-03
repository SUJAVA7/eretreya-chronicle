package io.github.sujava7.eretreya.server.security;

import io.github.sujava7.eretreya.server.submission.Author;

/**
 * Вошедший человек — игрок или мастер.
 *
 * @param provider через что вошёл: {@link #GITHUB}, {@link #DISCORD} или {@link #GOOGLE}
 * @param id       номер аккаунта в этой службе (не меняется, в отличие от логина)
 * @param login    логин GitHub или ник Discord; у Google {@code null} — имени у Google мы не просим
 * @param master   мастер ли это (только вход через GitHub и логин из списка мастеров)
 */
public record Player(String provider, String id, String login, boolean master) {

    public static final String GITHUB = "github";
    public static final String DISCORD = "discord";
    public static final String GOOGLE = "google";

    /** Тот же человек как автор заявки. */
    public Author author() {
        return new Author(provider, id, login);
    }

    /** Один ключ на человека, например {@code discord:80351110224678912} — для ограничения частоты заявок. */
    public String key() {
        return provider + ":" + id;
    }
}
