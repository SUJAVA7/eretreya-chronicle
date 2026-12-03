package io.github.sujava7.eretreya.server.security;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.junit.jupiter.api.Test;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.oauth2.core.OAuth2AuthenticationException;
import org.springframework.security.oauth2.core.user.DefaultOAuth2User;
import org.springframework.security.oauth2.core.user.OAuth2User;

import io.github.sujava7.eretreya.server.EretreyaServer.Settings;

/** Роли после входа через GitHub, Discord и Google — без настоящих служб. */
class AccountUserServiceTest {

    static final Settings SETTINGS = new Settings("https://sujava7.github.io", Set.of(" SUJAVA7 ", "Master2"), 5,
            Duration.ofHours(1), Duration.ofSeconds(4), "", Duration.ofDays(30));

    private final AccountUserService service = new AccountUserService(SETTINGS);

    /** Так выглядит пользователь, которого вернула служба (атрибуты — как в её ответе). */
    static OAuth2User answer(Map<String, Object> attributes, String nameKey) {
        return new DefaultOAuth2User(List.of(new SimpleGrantedAuthority("OAUTH2_USER")), attributes, nameKey);
    }

    static OAuth2User fromGitHub(String login, long id) {
        return answer(Map.of("login", login, "id", id), "login");
    }

    private static List<String> roles(OAuth2User user) {
        return user.getAuthorities().stream().map(GrantedAuthority::getAuthority).toList();
    }

    @Test
    void мастерИзСпискаПолучаетОбеРолиБезУчётаРегистра() {
        OAuth2User user = service.withRoles("github", fromGitHub("sujava7", 1));

        assertThat(user.getName()).isEqualTo("sujava7");
        assertThat(roles(user)).containsExactlyInAnyOrder("ROLE_PLAYER", "ROLE_MASTER");
    }

    @Test
    void обычныйИгрокВходитНоБезМодерации() {
        OAuth2User user = service.withRoles("github", fromGitHub("stranger", 2));

        assertThat(roles(user)).containsExactly("ROLE_PLAYER");
        assertThat(service.player("github", user)).isEqualTo(new Player("github", "2", "stranger", false));
    }

    @Test
    void discordДаётНикНоНеПраваМастераДажеСЛогиномМастера() {
        // Ник Discord может занять кто угодно — мастером через Discord не становятся
        OAuth2User user = service.withRoles("discord",
                answer(Map.of("id", "80351110224678912", "username", "sujava7", "global_name", "Сюжава"), "id"));

        assertThat(roles(user)).containsExactly("ROLE_PLAYER");
        assertThat(service.player("discord", user)).isEqualTo(new Player("discord", "80351110224678912", "sujava7", false));
    }

    @Test
    void googleДаётТолькоНомерАккаунта() {
        OAuth2User user = service.withRoles("google", answer(Map.of("sub", "1093847561029384756"), "sub"));

        assertThat(roles(user)).containsExactly("ROLE_PLAYER");
        assertThat(service.player("google", user)).isEqualTo(new Player("google", "1093847561029384756", null, false));
    }

    @Test
    void безЛогинаИНомераВходНеПроходит() {
        assertThatThrownBy(() -> service.withRoles("github", answer(Map.of("login", "x"), "login")))
                .isInstanceOf(OAuth2AuthenticationException.class);
        assertThatThrownBy(() -> service.withRoles("discord", answer(Map.of("id", "1"), "id")))
                .isInstanceOf(OAuth2AuthenticationException.class);
        assertThatThrownBy(() -> service.withRoles("vk", answer(Map.of("id", "1"), "id")))
                .isInstanceOf(OAuth2AuthenticationException.class);
    }
}
