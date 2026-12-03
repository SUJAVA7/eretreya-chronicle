package io.github.sujava7.eretreya.server.security;

import java.time.Clock;
import java.util.List;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.annotation.Order;
import org.springframework.security.config.Customizer;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.web.cors.CorsConfiguration;
import org.springframework.web.cors.CorsConfigurationSource;
import org.springframework.web.cors.UrlBasedCorsConfigurationSource;

import io.github.sujava7.eretreya.server.EretreyaServer.Settings;

/**
 * Кто куда может зайти. Две отдельные цепочки фильтров — у API и у страниц сервера разный способ входа.
 *
 * <ul>
 *   <li><b>{@code /api/**}</b> — сюда ходит сайт летописи. Вошедший игрок показывает пропуск (JWT, см.
 *       {@link PlayerTokens}) в заголовке {@code Authorization}. Сессий и cookie нет, поэтому нет и CSRF:
 *       браузер сам заголовок не подставит, и чужой сайт не сможет отправить заявку от имени игрока.
 *       Без пропуска открыты только {@code /api/ping} (разбудить сервер) и {@code /api/vhod} (получить пропуск).
 *       Браузер пустит запросы только со страниц сайта летописи (CORS).</li>
 *   <li><b>Всё остальное</b> — вход (GitHub, Discord, Google) и модерация. Обычная сессия с cookie; модерация —
 *       только роли MASTER. CSRF включён: Thymeleaf сам добавляет скрытый токен в каждую форму, и чужой
 *       сайт не сможет «нажать» за мастера кнопку «Одобрить».</li>
 * </ul>
 */
@Configuration
public class SecurityConfig {

    @Bean
    @Order(1)
    SecurityFilterChain api(HttpSecurity http, JwtDecoder decoder) throws Exception {
        http
                .securityMatcher("/api/**")
                .authorizeHttpRequests(a -> a
                        .requestMatchers("/api/ping", "/api/vhod").permitAll()
                        .anyRequest().authenticated())
                .oauth2ResourceServer(o -> o.jwt(j -> j
                        .decoder(decoder)
                        .jwtAuthenticationConverter(PlayerTokens.authenticationConverter())))
                .sessionManagement(s -> s.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .csrf(c -> c.disable())
                .cors(Customizer.withDefaults());
        return http.build();
    }

    @Bean
    @Order(2)
    SecurityFilterChain pages(HttpSecurity http, AccountUserService users, SiteLogin siteLogin) throws Exception {
        http
                .authorizeHttpRequests(a -> a
                        .requestMatchers("/vhod", "/vhod-zapreshchen", "/error", "/moderatsiya.css", "/favicon.ico", "/webjars/**").permitAll()
                        .anyRequest().hasRole("MASTER"))
                .oauth2Login(o -> o
                        // Кто открыл модерацию без входа — сразу на GitHub: мастера входят только через него
                        .loginPage("/oauth2/authorization/github")
                        .userInfoEndpoint(u -> u.userService(users).oidcUserService(users.oidc()))
                        .successHandler(siteLogin)
                        .failureHandler(siteLogin))
                // Вошёл, но не мастер — объясняем, а не показываем голую ошибку 403
                .exceptionHandling(e -> e.accessDeniedPage("/vhod-zapreshchen"))
                .logout(l -> l.logoutSuccessUrl("/vhod-zapreshchen?vyshel"));
        return http.build();
    }

    @Bean
    JwtDecoder jwtDecoder(PlayerTokens tokens) {
        return tokens.decoder();
    }

    /**
     * Запросы к API можно отправлять только со страниц сайта летописи.
     * Имя метода важно: Spring Security ищет настройки CORS именно в бине «corsConfigurationSource».
     */
    @Bean
    CorsConfigurationSource corsConfigurationSource(Settings settings) {
        CorsConfiguration api = new CorsConfiguration();
        api.setAllowedOrigins(List.of(settings.siteOrigin()));
        api.setAllowedMethods(List.of("GET", "POST"));
        api.setAllowedHeaders(List.of("Content-Type", "Authorization"));
        api.setMaxAge(3600L);
        UrlBasedCorsConfigurationSource source = new UrlBasedCorsConfigurationSource();
        source.registerCorsConfiguration("/api/**", api);
        return source;
    }

    /** Часы отдельным бином — в тестах их можно подменить и «перемотать» время. */
    @Bean
    Clock clock() {
        return Clock.systemUTC();
    }
}
