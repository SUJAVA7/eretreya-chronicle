package io.github.sujava7.eretreya.server.security;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.springframework.security.config.oauth2.client.CommonOAuth2Provider;
import org.springframework.security.oauth2.client.registration.ClientRegistration;
import org.springframework.security.oauth2.client.registration.InMemoryClientRegistrationRepository;
import org.springframework.security.oauth2.core.AuthorizationGrantType;

/** На странице входа — только службы, для которых заданы ключи; GitHub — всегда. */
class LoginProvidersTest {

    private static ClientRegistration github(String clientId) {
        return CommonOAuth2Provider.GITHUB.getBuilder("github").clientId(clientId).clientSecret("s").build();
    }

    private static ClientRegistration discord(String clientId) {
        return ClientRegistration.withRegistrationId("discord").clientId(clientId).clientSecret("s")
                .authorizationGrantType(AuthorizationGrantType.AUTHORIZATION_CODE)
                .redirectUri("{baseUrl}/login/oauth2/code/{registrationId}")
                .authorizationUri("https://discord.com/oauth2/authorize").tokenUri("https://discord.com/api/oauth2/token")
                .build();
    }

    private static ClientRegistration google(String clientId) {
        return CommonOAuth2Provider.GOOGLE.getBuilder("google").clientId(clientId).clientSecret("s").build();
    }

    @Test
    void безКлючейОстаётсяТолькоGitHub() {
        var providers = new LoginProviders(new InMemoryClientRegistrationRepository(
                github(LoginProviders.NOT_CONFIGURED), discord(LoginProviders.NOT_CONFIGURED), google(LoginProviders.NOT_CONFIGURED)));

        assertThat(providers.available()).extracting(LoginProviders.Way::id).containsExactly("github");
    }

    @Test
    void заданныеСлужбыИдутПоПорядку() {
        var providers = new LoginProviders(new InMemoryClientRegistrationRepository(
                google("g-id"), github("gh-id"), discord("d-id")));

        assertThat(providers.available()).extracting(LoginProviders.Way::id).containsExactly("github", "discord", "google");
    }
}
