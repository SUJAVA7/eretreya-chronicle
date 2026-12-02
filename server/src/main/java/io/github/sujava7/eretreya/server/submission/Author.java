package io.github.sujava7.eretreya.server.submission;

/**
 * Кто прислал заявку: игрок, вошедший через GitHub.
 *
 * @param githubId числовой id на GitHub — не меняется, по нему ищем «мои заявки»
 * @param login    логин GitHub (его можно сменить, поэтому он только для показа мастеру)
 */
public record Author(long githubId, String login) {
}
