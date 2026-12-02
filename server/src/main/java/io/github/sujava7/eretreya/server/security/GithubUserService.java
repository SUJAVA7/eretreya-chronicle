package io.github.sujava7.eretreya.server.security;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.stream.Collectors;

import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.oauth2.client.userinfo.DefaultOAuth2UserService;
import org.springframework.security.oauth2.client.userinfo.OAuth2UserRequest;
import org.springframework.security.oauth2.core.OAuth2AuthenticationException;
import org.springframework.security.oauth2.core.OAuth2Error;
import org.springframework.security.oauth2.core.user.DefaultOAuth2User;
import org.springframework.security.oauth2.core.user.OAuth2User;
import org.springframework.stereotype.Service;

import io.github.sujava7.eretreya.server.EretreyaServer.Settings;

/**
 * Вход через GitHub: GitHub подтверждает, КТО это (id и логин), а мы решаем, что ему можно.
 *
 * <p>Войти может любой — так игроки получают пропуск, чтобы присылать заявки. Роль MASTER (модерация)
 * достаётся только логинам из списка мастеров ({@code eretreya.masters}).
 *
 * <p>Пароли мы не храним и даже не видим — их проверяет GitHub. Из ответа GitHub берём только id и логин.
 */
@Service
public class GithubUserService extends DefaultOAuth2UserService {

    static final GrantedAuthority PLAYER = new SimpleGrantedAuthority("ROLE_PLAYER");
    static final GrantedAuthority MASTER = new SimpleGrantedAuthority("ROLE_MASTER");

    private final Set<String> masters;

    public GithubUserService(Settings settings) {
        // Логины GitHub не различают регистр: SUJAVA7 и sujava7 — один человек
        this.masters = settings.masters().stream()
                .map(m -> m.strip().toLowerCase(Locale.ROOT))
                .filter(m -> !m.isEmpty())
                .collect(Collectors.toUnmodifiableSet());
    }

    @Override
    public OAuth2User loadUser(OAuth2UserRequest request) throws OAuth2AuthenticationException {
        return withRoles(super.loadUser(request));
    }

    /** Отдельно от loadUser, чтобы роли можно было проверить без настоящего GitHub. */
    OAuth2User withRoles(OAuth2User user) {
        Player player = player(user);
        List<GrantedAuthority> roles = new ArrayList<>(List.of(PLAYER));
        if (player.master()) {
            roles.add(MASTER);
        }
        return new DefaultOAuth2User(roles, user.getAttributes(), "login");
    }

    /** Кто вошёл: id, логин и мастер ли он. */
    Player player(OAuth2User user) {
        if (!(user.getAttribute("login") instanceof String login) || !(user.getAttribute("id") instanceof Number id)) {
            throw new OAuth2AuthenticationException(new OAuth2Error("no_login", "GitHub не прислал логин", null));
        }
        return new Player(id.longValue(), login, masters.contains(login.toLowerCase(Locale.ROOT)));
    }
}
