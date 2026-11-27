package io.github.sujava7.eretreya.server.security;

import java.time.Clock;
import java.util.List;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.config.Customizer;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.web.cors.CorsConfiguration;
import org.springframework.web.cors.CorsConfigurationSource;
import org.springframework.web.cors.UrlBasedCorsConfigurationSource;

import io.github.sujava7.eretreya.server.EretreyaServer.Settings;

/**
 * Кто куда может зайти.
 *
 * <ul>
 *   <li>{@code /api/**} — открыто всем: туда отправляет форму сайт летописи. Браузер пустит запрос
 *       только с адреса сайта (CORS). Защита от CSRF здесь не нужна: нет входа и cookies, а значит,
 *       нечего подделывать от чужого имени.</li>
 *   <li>Всё остальное (модерация) — только мастерам после входа через GitHub. Здесь CSRF включён:
 *       Thymeleaf сам добавляет скрытый токен в каждую форму, и чужой сайт не сможет «нажать» за мастера
 *       кнопку «Одобрить».</li>
 * </ul>
 */
@Configuration
public class SecurityConfig {

    @Bean
    SecurityFilterChain security(HttpSecurity http, MasterUserService masters) throws Exception {
        http
                .authorizeHttpRequests(a -> a
                        .requestMatchers("/api/**", "/vhod-zapreshchen", "/error", "/moderatsiya.css", "/favicon.ico").permitAll()
                        .anyRequest().hasRole("MASTER"))
                .oauth2Login(o -> o
                        .userInfoEndpoint(u -> u.userService(masters))
                        .failureUrl("/vhod-zapreshchen"))
                .logout(l -> l.logoutSuccessUrl("/vhod-zapreshchen?vyshel"))
                .csrf(c -> c.ignoringRequestMatchers("/api/**"))
                .cors(Customizer.withDefaults());
        return http.build();
    }

    /**
     * Форму можно отправлять только со страниц сайта летописи.
     * Имя метода важно: Spring Security ищет настройки CORS именно в бине «corsConfigurationSource».
     */
    @Bean
    CorsConfigurationSource corsConfigurationSource(Settings settings) {
        CorsConfiguration api = new CorsConfiguration();
        api.setAllowedOrigins(List.of(settings.siteOrigin()));
        api.setAllowedMethods(List.of("GET", "POST"));
        api.setAllowedHeaders(List.of("Content-Type"));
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
