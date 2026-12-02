package io.github.sujava7.eretreya.server.api;

import java.util.Map;

import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import io.github.sujava7.eretreya.server.security.LoginCodes;
import io.github.sujava7.eretreya.server.security.Player;
import io.github.sujava7.eretreya.server.security.PlayerTokens;

/**
 * Вход игрока на сайте: обмен одноразового кода на пропуск и «кто я».
 * Как код попадает на сайт — см. {@link io.github.sujava7.eretreya.server.security.SiteLogin}.
 */
@RestController
@RequestMapping("/api")
public class AccountApi {

    public record CodeRequest(String kod) {
    }

    private final LoginCodes codes;
    private final PlayerTokens tokens;

    public AccountApi(LoginCodes codes, PlayerTokens tokens) {
        this.codes = codes;
        this.tokens = tokens;
    }

    /** Одноразовый код из адреса → пропуск на месяц. */
    @PostMapping("/vhod")
    public ResponseEntity<Map<String, Object>> exchange(@RequestBody CodeRequest request) {
        return codes.redeem(request.kod())
                .map(player -> {
                    PlayerTokens.Issued issued = tokens.issue(player);
                    return ResponseEntity.ok(Map.<String, Object>of(
                            "token", issued.token(),
                            "expiresAt", issued.expiresAt().toString(),
                            "login", player.login(),
                            "master", player.master()));
                })
                .orElseGet(() -> ResponseEntity.badRequest()
                        .body(Map.of("message", "Код входа устарел или уже использован. Войди ещё раз.")));
    }

    /** Кто я: сайт спрашивает это, чтобы убедиться, что пропуск ещё действует. */
    @GetMapping("/ya")
    public Map<String, Object> me(@AuthenticationPrincipal Jwt jwt) {
        Player player = PlayerTokens.player(jwt);
        return Map.of("login", player.login(), "master", player.master());
    }
}
