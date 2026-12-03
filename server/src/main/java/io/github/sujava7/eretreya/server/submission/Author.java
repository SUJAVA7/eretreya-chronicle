package io.github.sujava7.eretreya.server.submission;

/**
 * Кто прислал заявку: вошедший игрок.
 *
 * @param provider через что вошёл: {@code github}, {@code discord} или {@code google}
 * @param id       номер аккаунта в этой службе — не меняется, по нему (вместе с provider) ищем «мои заявки»
 * @param login    логин или ник для показа мастеру (его можно сменить); у Google {@code null} — имени мы не просим
 */
public record Author(String provider, String id, String login) {
}
