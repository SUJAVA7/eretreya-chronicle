package io.github.sujava7.eretreya.server;

import java.time.Duration;
import java.util.Set;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.ConfigurationPropertiesScan;

/**
 * Сервер летописи: принимает заявки игроков с сайта и даёт мастерам страницу модерации.
 * Запуск локально: {@code ./mvnw -pl server spring-boot:run -Dspring-boot.run.profiles=local}.
 */
@SpringBootApplication
@ConfigurationPropertiesScan
public class EretreyaServer {

    public static void main(String[] args) {
        SpringApplication.run(EretreyaServer.class, args);
    }

    /**
     * Настройки из application.yml (раздел {@code eretreya}) и переменных окружения.
     *
     * @param siteOrigin откуда разрешено присылать заявки (адрес сайта на GitHub Pages)
     * @param masters    логины GitHub, которым открыта модерация
     * @param rateLimit  сколько заявок можно прислать с одного адреса за {@code ratePeriod}
     * @param minFillTime быстрее этого форму заполняют только боты
     * @param tokenSecret   ключ подписи пропусков игроков (не короче 32 символов); пусто — случайный при запуске
     * @param tokenLifetime сколько действует пропуск, потом нужно войти снова
     */
    @ConfigurationProperties("eretreya")
    public record Settings(String siteOrigin, Set<String> masters, int rateLimit, Duration ratePeriod,
                           Duration minFillTime, String tokenSecret, Duration tokenLifetime) {
    }
}
