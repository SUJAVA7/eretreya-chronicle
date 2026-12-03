package io.github.sujava7.eretreya.server.security;

import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.stream.Collectors;

import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.oauth2.client.oidc.userinfo.OidcUserRequest;
import org.springframework.security.oauth2.client.oidc.userinfo.OidcUserService;
import org.springframework.security.oauth2.client.userinfo.DefaultOAuth2UserService;
import org.springframework.security.oauth2.client.userinfo.OAuth2UserRequest;
import org.springframework.security.oauth2.client.userinfo.OAuth2UserService;
import org.springframework.security.oauth2.core.OAuth2AuthenticationException;
import org.springframework.security.oauth2.core.OAuth2Error;
import org.springframework.security.oauth2.core.oidc.user.DefaultOidcUser;
import org.springframework.security.oauth2.core.oidc.user.OidcUser;
import org.springframework.security.oauth2.core.user.DefaultOAuth2User;
import org.springframework.security.oauth2.core.user.OAuth2User;
import org.springframework.stereotype.Service;

import io.github.sujava7.eretreya.server.EretreyaServer.Settings;

/**
 * Вход через GitHub, Discord или Google: служба подтверждает, КТО это, а мы решаем, что ему можно.
 *
 * <p>Войти может любой — так игроки получают пропуск, чтобы присылать заявки. Роль MASTER (модерация)
 * достаётся только тем, кто вошёл через <b>GitHub</b> и чей логин есть в списке мастеров
 * ({@code eretreya.masters}). Ник Discord может взять кто угодно, поэтому права мастера по нему не даём.
 *
 * <p>Пароли мы не храним и даже не видим — их проверяет сама служба. Берём у неё как можно меньше:
 * <ul>
 *   <li>GitHub — номер аккаунта и логин (scope {@code read:user});</li>
 *   <li>Discord — номер аккаунта и ник (scope {@code identify}, без почты);</li>
 *   <li>Google — только номер аккаунта (scope {@code openid}): иначе Google отдаёт настоящее имя и фото,
 *       а хранить их нам нельзя.</li>
 * </ul>
 */
@Service
public class AccountUserService extends DefaultOAuth2UserService {

    static final GrantedAuthority PLAYER = new SimpleGrantedAuthority("ROLE_PLAYER");
    static final GrantedAuthority MASTER = new SimpleGrantedAuthority("ROLE_MASTER");

    private final Set<String> masters;
    private final OidcUserService oidc = new OidcUserService();

    public AccountUserService(Settings settings) {
        // Логины GitHub не различают регистр: SUJAVA7 и sujava7 — один человек
        this.masters = settings.masters().stream()
                .map(m -> m.strip().toLowerCase(Locale.ROOT))
                .filter(m -> !m.isEmpty())
                .collect(Collectors.toUnmodifiableSet());
    }

    /** GitHub и Discord — обычный OAuth 2: Spring спрашивает у службы «кто это» и отдаёт ответ сюда. */
    @Override
    public OAuth2User loadUser(OAuth2UserRequest request) throws OAuth2AuthenticationException {
        return withRoles(request.getClientRegistration().getRegistrationId(), super.loadUser(request));
    }

    /**
     * Google — OpenID Connect (кто вошёл, Google сообщает в подписанном id_token). Для него Spring
     * зовёт отдельный сервис; роли раздаём так же.
     */
    public OAuth2UserService<OidcUserRequest, OidcUser> oidc() {
        return request -> {
            OidcUser user = oidc.loadUser(request);
            Player player = player(request.getClientRegistration().getRegistrationId(), user);
            return new DefaultOidcUser(roles(player), user.getIdToken(), user.getUserInfo(), "sub");
        };
    }

    /** Отдельно от loadUser, чтобы роли можно было проверить без настоящих служб. */
    OAuth2User withRoles(String provider, OAuth2User user) {
        Player player = player(provider, user);
        String nameAttribute = switch (provider) {
            case Player.GITHUB -> "login";
            case Player.DISCORD -> "username";
            default -> "sub";
        };
        return new DefaultOAuth2User(roles(player), user.getAttributes(), nameAttribute);
    }

    /** Кто вошёл: служба, номер аккаунта, логин или ник и мастер ли он. */
    Player player(String provider, OAuth2User user) {
        return switch (provider) {
            case Player.GITHUB -> {
                if (!(user.getAttribute("login") instanceof String login) || !(user.getAttribute("id") instanceof Number id)) {
                    throw failed("GitHub не прислал логин");
                }
                yield new Player(Player.GITHUB, Long.toString(id.longValue()), login,
                        masters.contains(login.toLowerCase(Locale.ROOT)));
            }
            // У Discord номер аккаунта — строка (он длиннее, чем помещается в число JavaScript)
            case Player.DISCORD -> {
                if (!(user.getAttribute("id") instanceof String id) || !(user.getAttribute("username") instanceof String nick)) {
                    throw failed("Discord не прислал ник");
                }
                yield new Player(Player.DISCORD, id, nick, false);
            }
            case Player.GOOGLE -> {
                if (!(user.getAttribute("sub") instanceof String sub)) {
                    throw failed("Google не прислал номер аккаунта");
                }
                yield new Player(Player.GOOGLE, sub, null, false);
            }
            default -> throw failed("Неизвестный способ входа: " + provider);
        };
    }

    private static List<GrantedAuthority> roles(Player player) {
        return player.master() ? List.of(PLAYER, MASTER) : List.of(PLAYER);
    }

    private static OAuth2AuthenticationException failed(String message) {
        return new OAuth2AuthenticationException(new OAuth2Error("no_account", message, null));
    }
}
