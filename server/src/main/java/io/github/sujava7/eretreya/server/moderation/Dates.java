package io.github.sujava7.eretreya.server.moderation;

import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;

import org.springframework.stereotype.Component;

/**
 * Даты для страниц модерации: в шаблоне {@code ${@dates.format(s.createdAt())}}.
 * В базе время хранится в UTC, мастерам показываем по Мадриду.
 */
@Component("dates")
public class Dates {

    private static final DateTimeFormatter FORMAT =
            DateTimeFormatter.ofPattern("dd.MM.yyyy HH:mm").withZone(ZoneId.of("Europe/Madrid"));

    public String format(Instant instant) {
        return instant == null ? "" : FORMAT.format(instant);
    }
}
