package io.github.sujava7.eretreya.server.api;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;

import org.junit.jupiter.api.Test;

class RateLimiterTest {

    private final Instant start = Instant.parse("2026-11-27T12:00:00Z");
    private Instant now = start;

    /** Часы, которые тест двигает вручную, — не ждать же час по-настоящему. */
    private final Clock clock = new Clock() {
        @Override
        public ZoneId getZone() {
            return ZoneOffset.UTC;
        }

        @Override
        public Clock withZone(ZoneId zone) {
            return this;
        }

        @Override
        public Instant instant() {
            return now;
        }
    };

    @Test
    void пятьЗаявокВЧасИНеБольше() {
        var limiter = new RateLimiter(5, Duration.ofHours(1), clock);
        for (int i = 0; i < 5; i++) {
            assertThat(limiter.tryAcquire("1.2.3.4")).isTrue();
        }
        assertThat(limiter.tryAcquire("1.2.3.4")).isFalse();
        assertThat(limiter.tryAcquire("5.6.7.8")).as("у другого адреса свой счётчик").isTrue();

        now = start.plus(Duration.ofMinutes(61));
        assertThat(limiter.tryAcquire("1.2.3.4")).as("через час снова можно").isTrue();
    }
}
