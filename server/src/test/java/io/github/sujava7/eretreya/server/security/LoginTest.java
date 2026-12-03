package io.github.sujava7.eretreya.server.security;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Set;

import org.junit.jupiter.api.Test;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtException;

import io.github.sujava7.eretreya.server.EretreyaServer.Settings;

/** Одноразовые коды, пропуска и проверка адреса возврата — без сервера и базы. */
class LoginTest {

    private static final Player LISA = new Player("discord", "80351110224678912", "lisa", false);

    /** Часы, которые можно «перематывать». */
    private static final class TestClock extends Clock {
        Instant now = Instant.parse("2026-12-01T12:00:00Z");

        @Override
        public Instant instant() {
            return now;
        }

        @Override
        public ZoneOffset getZone() {
            return ZoneOffset.UTC;
        }

        @Override
        public Clock withZone(java.time.ZoneId zone) {
            return this;
        }
    }

    private static Settings settings(String secret) {
        return new Settings("https://sujava7.github.io", Set.of("SUJAVA7"), 5, Duration.ofHours(1),
                Duration.ofSeconds(4), secret, Duration.ofDays(30));
    }

    @Test
    void кодГодитсяОдинРаз() {
        LoginCodes codes = new LoginCodes(new TestClock());
        String code = codes.issue(LISA);

        assertThat(codes.redeem(code)).contains(LISA);
        assertThat(codes.redeem(code)).as("второй раз — уже нет").isEmpty();
        assertThat(codes.redeem("выдуманный")).isEmpty();
        assertThat(codes.redeem(null)).isEmpty();
    }

    @Test
    void кодСгораетЧерезДвеМинуты() {
        TestClock clock = new TestClock();
        LoginCodes codes = new LoginCodes(clock);
        String code = codes.issue(LISA);

        clock.now = clock.now.plus(LoginCodes.TTL).plusSeconds(1);

        assertThat(codes.redeem(code)).isEmpty();
    }

    @Test
    void пропускЧитаетсяОбратноИДействуетМесяц() {
        // Ключ подписи проверяет срок по настоящим часам, поэтому здесь — настоящие часы
        PlayerTokens tokens = new PlayerTokens(settings("a".repeat(32)), Clock.systemUTC());
        PlayerTokens.Issued issued = tokens.issue(new Player("github", "7", "SUJAVA7", true));

        Jwt jwt = tokens.decoder().decode(issued.token());

        assertThat(PlayerTokens.player(jwt)).isEqualTo(new Player("github", "7", "SUJAVA7", true));
        assertThat(Duration.between(Instant.now(), issued.expiresAt())).isBetween(Duration.ofDays(29), Duration.ofDays(31));
    }

    @Test
    void пропускИгрокаGoogleБезЛогина() {
        PlayerTokens tokens = new PlayerTokens(settings("a".repeat(32)), Clock.systemUTC());
        Player google = new Player("google", "1093847561029384756", null, false);

        Jwt jwt = tokens.decoder().decode(tokens.issue(google).token());

        assertThat(PlayerTokens.player(jwt)).isEqualTo(google);
    }

    @Test
    void старыйПропускБезСлужбыСчитаетсяGitHub() {
        // Так выглядели пропуска до входа через Discord и Google: службы в них нет
        Jwt old = Jwt.withTokenValue("x").header("alg", "HS256")
                .subject("555").claim("login", "lisa").claim("master", false).build();

        assertThat(PlayerTokens.player(old)).isEqualTo(new Player("github", "555", "lisa", false));
    }

    @Test
    void чужойКлючНеПодходит() {
        String token = new PlayerTokens(settings("a".repeat(32)), Clock.systemUTC()).issue(LISA).token();
        PlayerTokens other = new PlayerTokens(settings("b".repeat(32)), Clock.systemUTC());

        assertThatThrownBy(() -> other.decoder().decode(token)).isInstanceOf(JwtException.class);
    }

    @Test
    void просроченныйПропускНеПринимается() {
        TestClock past = new TestClock();
        past.now = Instant.now().minus(Duration.ofDays(31)); // выдан 31 день назад, действовал 30
        PlayerTokens tokens = new PlayerTokens(settings("a".repeat(32)), past);
        String token = tokens.issue(LISA).token();

        assertThatThrownBy(() -> tokens.decoder().decode(token)).isInstanceOf(JwtException.class);
    }

    @Test
    void короткийКлючНеДаётЗапуститься() {
        assertThatThrownBy(() -> new PlayerTokens(settings("короткий"), Clock.systemUTC()))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("TOKEN_SECRET");
    }

    @Test
    void вернутьсяМожноТолькоНаСайтЛетописи() {
        SiteLogin login = new SiteLogin(settings(""), new AccountUserService(settings("")), new LoginCodes(new TestClock()), null);

        assertThat(login.siteAddress("https://sujava7.github.io/eretreya-chronicle/predlozhit.html#старое"))
                .isEqualTo("https://sujava7.github.io/eretreya-chronicle/predlozhit.html");
        assertThat(login.siteAddress("https://sujava7.github.io.evil.example/")).isNull();
        assertThat(login.siteAddress("https://evil.example/?https://sujava7.github.io/")).isNull();
        assertThat(login.siteAddress("https://user@sujava7.github.io/")).isNull();
        assertThat(login.siteAddress("javascript:alert(1)")).isNull();
        assertThat(login.siteAddress("//sujava7.github.io/")).isNull();
        assertThat(login.siteAddress(null)).isNull();
    }
}
