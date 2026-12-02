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

/** Роли после входа через GitHub — без настоящего GitHub. */
class GithubUserServiceTest {

    static final Settings SETTINGS = new Settings("https://sujava7.github.io", Set.of(" SUJAVA7 ", "Master2"), 5,
            Duration.ofHours(1), Duration.ofSeconds(4), "", Duration.ofDays(30));

    private final GithubUserService service = new GithubUserService(SETTINGS);

    /** Так выглядит пользователь, которого вернул GitHub. */
    static OAuth2User fromGitHub(String login, long id) {
        return new DefaultOAuth2User(List.of(new SimpleGrantedAuthority("OAUTH2_USER")),
                Map.of("login", login, "id", id), "login");
    }

    @Test
    void мастерИзСпискаПолучаетОбеРолиБезУчётаРегистра() {
        OAuth2User user = service.withRoles(fromGitHub("sujava7", 1));

        assertThat(user.getName()).isEqualTo("sujava7");
        assertThat(user.getAuthorities()).extracting(GrantedAuthority::getAuthority)
                .containsExactlyInAnyOrder("ROLE_PLAYER", "ROLE_MASTER"); // роли лежат во множестве, порядок не важен
    }

    @Test
    void обычныйИгрокВходитНоБезМодерации() {
        OAuth2User user = service.withRoles(fromGitHub("stranger", 2));

        assertThat(user.getAuthorities()).extracting(GrantedAuthority::getAuthority).containsExactly("ROLE_PLAYER");
        assertThat(service.player(user)).isEqualTo(new Player(2, "stranger", false));
    }

    @Test
    void безЛогинаИIdВходНеПроходит() {
        OAuth2User broken = new DefaultOAuth2User(List.of(new SimpleGrantedAuthority("OAUTH2_USER")),
                Map.of("login", "x"), "login");

        assertThatThrownBy(() -> service.withRoles(broken)).isInstanceOf(OAuth2AuthenticationException.class);
    }
}
