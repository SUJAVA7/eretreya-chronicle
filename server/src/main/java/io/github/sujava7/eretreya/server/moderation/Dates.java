package io.github.sujava7.eretreya.server.moderation;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;

import org.springframework.stereotype.Component;

/**
 * Даты для страниц модерации: в шаблоне {@code ${@dates.format(s.createdAt())}}.
 * В базе время хранится в UTC, мастерам показываем по Мадриду.
 */
@Component("dates")
public class Dates {

    private static final ZoneId ZONE = ZoneId.of("Europe/Madrid");
    private static final DateTimeFormatter FORMAT = DateTimeFormatter.ofPattern("dd.MM.yyyy HH:mm").withZone(ZONE);

    private final Clock clock;

    public Dates(Clock clock) {
        this.clock = clock;
    }

    public String format(Instant instant) {
        return instant == null ? "" : FORMAT.format(instant);
    }

    /**
     * Сезонная тема страниц модерации — по сегодняшней дате, как «Авто» на сайте.
     * Выбор темы на сайте сюда не доходит: сервер живёт на другом адресе, а localStorage у каждого адреса свой.
     */
    public String season() {
        return season(LocalDate.now(clock.withZone(ZONE)));
    }

    /** Северное полушарие: декабрь–февраль зима, март–май весна, июнь–август лето, сентябрь–ноябрь осень. */
    static String season(LocalDate date) {
        return switch (date.getMonth()) {
            case DECEMBER, JANUARY, FEBRUARY -> "winter";
            case MARCH, APRIL, MAY -> "spring";
            case JUNE, JULY, AUGUST -> "summer";
            default -> "autumn";
        };
    }
}
