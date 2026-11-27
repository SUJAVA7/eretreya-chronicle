package io.github.sujava7.eretreya.server.security;

import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.stream.Collectors;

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
 * Вход через GitHub: GitHub подтверждает, КТО это (логин), а мы решаем, МОЖНО ли ему модерировать.
 *
 * <p>Пароли мастеров мы не храним и даже не видим — их проверяет GitHub. Сюда приходит только логин.
 * Если логина нет в списке мастеров ({@code eretreya.masters}), вход отклоняется.
 */
@Service
public class MasterUserService extends DefaultOAuth2UserService {

    private final Set<String> masters;

    public MasterUserService(Settings settings) {
        // Логины GitHub не различают регистр: SUJAVA7 и sujava7 — один человек
        this.masters = settings.masters().stream()
                .map(m -> m.strip().toLowerCase(Locale.ROOT))
                .filter(m -> !m.isEmpty())
                .collect(Collectors.toUnmodifiableSet());
    }

    @Override
    public OAuth2User loadUser(OAuth2UserRequest request) throws OAuth2AuthenticationException {
        OAuth2User user = super.loadUser(request);
        return checkMaster(user);
    }

    /** Отдельно от loadUser, чтобы проверку можно было протестировать без настоящего GitHub. */
    OAuth2User checkMaster(OAuth2User user) {
        Object login = user.getAttribute("login");
        if (!(login instanceof String name) || !masters.contains(name.toLowerCase(Locale.ROOT))) {
            throw new OAuth2AuthenticationException(new OAuth2Error("not_master", "Этот аккаунт не в списке мастеров", null));
        }
        return new DefaultOAuth2User(List.of(new SimpleGrantedAuthority("ROLE_MASTER")), user.getAttributes(), "login");
    }
}
