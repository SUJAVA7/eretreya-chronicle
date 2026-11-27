package io.github.sujava7.eretreya.server.security;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.junit.jupiter.api.Test;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.oauth2.core.OAuth2AuthenticationException;
import org.springframework.security.oauth2.core.user.DefaultOAuth2User;
import org.springframework.security.oauth2.core.user.OAuth2User;

import io.github.sujava7.eretreya.server.EretreyaServer.Settings;

/** Проверка списка мастеров — без настоящего GitHub. */
class MasterUserServiceTest {

    private final MasterUserService service = new MasterUserService(
            new Settings("https://x", Set.of(" SUJAVA7 ", "Master2"), 5, Duration.ofHours(1), Duration.ofSeconds(4)));

    /** Так выглядит пользователь, которого вернул GitHub. */
    private static OAuth2User fromGitHub(String login) {
        return new DefaultOAuth2User(List.of(new SimpleGrantedAuthority("OAUTH2_USER")), Map.of("login", login), "login");
    }

    @Test
    void мастерИзСпискаПроходитБезУчётаРегистра() {
        OAuth2User user = service.checkMaster(fromGitHub("sujava7"));

        assertThat(user.getName()).isEqualTo("sujava7");
        assertThat(user.getAuthorities()).extracting(a -> a.getAuthority()).containsExactly("ROLE_MASTER");
    }

    @Test
    void чужойЛогинНеПроходит() {
        assertThatThrownBy(() -> service.checkMaster(fromGitHub("stranger")))
                .isInstanceOf(OAuth2AuthenticationException.class);
    }
}
