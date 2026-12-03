package io.github.sujava7.eretreya.server.security;

import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;

import javax.crypto.SecretKey;
import javax.crypto.spec.SecretKeySpec;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.security.oauth2.jwt.JwtValidators;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;
import org.springframework.security.oauth2.jwt.NimbusJwtEncoder;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationConverter;
import org.springframework.stereotype.Component;

import com.nimbusds.jose.jwk.source.ImmutableSecret;
import com.nimbusds.jose.proc.SecurityContext;

import io.github.sujava7.eretreya.server.EretreyaServer.Settings;

/**
 * Пропуска игроков — JWT, подписанные секретным ключом сервера (HMAC-SHA256).
 *
 * <p>Сайт летописи живёт на github.io, сервер — на onrender.com. Это разные сайты, и браузеры
 * (Safari, Firefox) не дают странице одного сайта пользоваться cookie другого. Поэтому вместо cookie —
 * пропуск: сайт хранит его у себя (localStorage) и прикладывает к запросам в заголовке
 * {@code Authorization: Bearer …}.
 *
 * <p>Внутри пропуска — через что человек вошёл (GitHub, Discord, Google), номер аккаунта, логин или ник,
 * мастер ли это и до какого времени пропуск действует.
 * Подделать его нельзя: без ключа подпись не сойдётся. Ключ — переменная окружения {@code TOKEN_SECRET},
 * в репозитории его нет.
 */
@Component
public class PlayerTokens {

    private static final Logger log = LoggerFactory.getLogger(PlayerTokens.class);

    /** Кто выдал пропуск. Чужой JWT с другим издателем не примем, даже если подпись вдруг сойдётся. */
    static final String ISSUER = "eretreya-letopis";

    /** Пропуск и до какого момента он действует. */
    public record Issued(String token, Instant expiresAt) {
    }

    private final JwtEncoder encoder;
    private final NimbusJwtDecoder decoder;
    private final Duration lifetime;
    private final Clock clock;

    public PlayerTokens(Settings settings, Clock clock) {
        SecretKey key = key(settings.tokenSecret());
        this.encoder = new NimbusJwtEncoder(new ImmutableSecret<SecurityContext>(key));
        this.decoder = NimbusJwtDecoder.withSecretKey(key).macAlgorithm(MacAlgorithm.HS256).build();
        // Проверки по умолчанию (срок действия) + издатель
        this.decoder.setJwtValidator(JwtValidators.createDefaultWithIssuer(ISSUER));
        this.lifetime = settings.tokenLifetime();
        this.clock = clock;
    }

    /** Выдать пропуск вошедшему игроку. */
    public Issued issue(Player player) {
        Instant now = clock.instant();
        Instant expires = now.plus(lifetime);
        JwtClaimsSet.Builder claims = JwtClaimsSet.builder()
                .issuer(ISSUER)
                .subject(player.id())
                .claim("provider", player.provider())
                .claim("master", player.master())
                .issuedAt(now)
                .expiresAt(expires);
        if (player.login() != null) { // у Google логина нет
            claims.claim("login", player.login());
        }
        JwsHeader header = JwsHeader.with(MacAlgorithm.HS256).build();
        String token = encoder.encode(JwtEncoderParameters.from(header, claims.build())).getTokenValue();
        return new Issued(token, expires);
    }

    /** Проверка пропусков в запросах к /api/** (подпись, срок, издатель). */
    public JwtDecoder decoder() {
        return decoder;
    }

    /**
     * Кто пришёл с этим (уже проверенным) пропуском. В пропусках, выданных до входа через Discord и Google,
     * службы нет — все они через GitHub. Так уже вошедших игроков не выкидывает.
     */
    public static Player player(Jwt jwt) {
        String provider = jwt.hasClaim("provider") ? jwt.getClaimAsString("provider") : Player.GITHUB;
        return new Player(provider, jwt.getSubject(), jwt.getClaimAsString("login"),
                Boolean.TRUE.equals(jwt.getClaimAsBoolean("master")));
    }

    /** Пропуск → вошедший пользователь Spring Security: имя — номер аккаунта, роли — PLAYER и, если мастер, MASTER. */
    static JwtAuthenticationConverter authenticationConverter() {
        JwtAuthenticationConverter converter = new JwtAuthenticationConverter();
        converter.setPrincipalClaimName("sub"); // логина у Google нет, а номер аккаунта есть всегда
        converter.setJwtGrantedAuthoritiesConverter(jwt -> player(jwt).master()
                ? List.of(AccountUserService.PLAYER, AccountUserService.MASTER)
                : List.of(AccountUserService.PLAYER));
        return converter;
    }

    /**
     * Ключ подписи. Если TOKEN_SECRET не задан (локальный запуск, тесты), берём случайный: всё работает,
     * но после перезапуска сервера старые пропуска перестают действовать. На Render ключ задать обязательно —
     * бесплатный сервер перезапускается после каждого сна.
     */
    private static SecretKey key(String secret) {
        byte[] bytes;
        if (secret == null || secret.isBlank()) {
            log.warn("TOKEN_SECRET не задан: беру случайный ключ, пропуска игроков сгорят при перезапуске сервера");
            bytes = new byte[32];
            new SecureRandom().nextBytes(bytes);
        } else {
            bytes = secret.strip().getBytes(StandardCharsets.UTF_8);
            if (bytes.length < 32) {
                // HMAC-SHA256 с коротким ключом подбирается перебором — лучше не запуститься, чем работать так
                throw new IllegalStateException("TOKEN_SECRET слишком короткий: нужно не меньше 32 символов");
            }
        }
        return new SecretKeySpec(bytes, "HmacSHA256");
    }
}
