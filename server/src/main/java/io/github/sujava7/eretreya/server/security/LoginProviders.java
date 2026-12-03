package io.github.sujava7.eretreya.server.security;

import java.util.List;

import org.springframework.security.oauth2.client.registration.ClientRegistration;
import org.springframework.security.oauth2.client.registration.ClientRegistrationRepository;
import org.springframework.stereotype.Component;

/**
 * Через что можно войти: GitHub, Discord, Google.
 *
 * <p>Ключи каждой службы — переменные окружения ({@code DISCORD_CLIENT_ID} и т. д., см. application.yml).
 * Пока ключей службы нет, её кнопки на странице входа нет: так сервер можно выложить раньше,
 * чем заведены приложения в Discord и Google. GitHub есть всегда — через него входят мастера.
 */
@Component
public class LoginProviders {

    /** Значение client-id по умолчанию в application.yml: ключи службы не заданы. */
    static final String NOT_CONFIGURED = "not-configured";

    /**
     * Способ входа на странице выбора.
     *
     * @param id   имя регистрации в application.yml — оно же часть адреса /oauth2/authorization/{id}
     * @param name как служба называется на кнопке
     * @param note что мы у неё узнаём — человек должен знать это до входа
     */
    public record Way(String id, String name, String note) {
    }

    private static final List<Way> ALL = List.of(
            new Way(Player.GITHUB, "GitHub", "узнаем только логин"),
            new Way(Player.DISCORD, "Discord", "узнаем только ник — без почты"),
            new Way(Player.GOOGLE, "Google", "узнаем только номер аккаунта — ни имени, ни почты"));

    private final ClientRegistrationRepository registrations;

    public LoginProviders(ClientRegistrationRepository registrations) {
        this.registrations = registrations;
    }

    /** Способы, для которых заданы ключи, в постоянном порядке: GitHub, Discord, Google. */
    public List<Way> available() {
        return ALL.stream().filter(way -> way.id().equals(Player.GITHUB) || configured(way.id())).toList();
    }

    private boolean configured(String id) {
        ClientRegistration registration = registrations.findByRegistrationId(id);
        return registration != null && !NOT_CONFIGURED.equals(registration.getClientId());
    }
}
