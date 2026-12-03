package io.github.sujava7.eretreya.server.api;

import java.util.LinkedHashMap;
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
                    Map<String, Object> answer = describe(player);
                    answer.put("token", issued.token());
                    answer.put("expiresAt", issued.expiresAt().toString());
                    return ResponseEntity.ok(answer);
                })
                .orElseGet(() -> ResponseEntity.badRequest()
                        .body(Map.of("message", "Код входа устарел или уже использован. Войди ещё раз.")));
    }

    /** Кто я: сайт спрашивает это, чтобы убедиться, что пропуск ещё действует. */
    @GetMapping("/ya")
    public Map<String, Object> me(@AuthenticationPrincipal Jwt jwt) {
        return describe(PlayerTokens.player(jwt));
    }

    /** Что сайт показывает в шапке: логин или ник (у Google — null, тогда сайт пишет «Google») и службу. */
    private static Map<String, Object> describe(Player player) {
        Map<String, Object> m = new LinkedHashMap<>(); // LinkedHashMap допускает null, Map.of — нет
        m.put("login", player.login());
        m.put("provider", player.provider());
        m.put("master", player.master());
        return m;
    }
}
