package io.github.sujava7.eretreya.server.api;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Ограничение частоты: не больше {@code limit} заявок с одного адреса за {@code period}.
 *
 * <p>Это «скользящее окно»: для каждого адреса помним время последних заявок и выбрасываем
 * всё, что старше {@code period}. Хранится только в памяти сервера: адреса в базу не пишем,
 * а после перезапуска (на бесплатном Render — после каждого сна) всё забывается. Для защиты
 * от случайного спама этого достаточно, а лишних личных данных у нас нет.
 */
public class RateLimiter {

    private final int limit;
    private final Duration period;
    private final Clock clock;
    private final Map<String, Deque<Instant>> hits = new ConcurrentHashMap<>();

    public RateLimiter(int limit, Duration period, Clock clock) {
        this.limit = limit;
        this.period = period;
        this.clock = clock;
    }

    /** @return {@code true}, если можно принять ещё одну заявку с адреса {@code key} (и она засчитана) */
    public boolean tryAcquire(String key) {
        Instant now = clock.instant();
        Instant border = now.minus(period);
        // compute() для одного ключа выполняется атомарно — два запроса одновременно не проскочат лимит
        boolean[] allowed = {false};
        hits.compute(key, (k, times) -> {
            Deque<Instant> q = times == null ? new ArrayDeque<>() : times;
            while (!q.isEmpty() && q.peekFirst().isBefore(border)) {
                q.pollFirst();
            }
            if (q.size() < limit) {
                q.addLast(now);
                allowed[0] = true;
            }
            return q;
        });
        cleanup(border);
        return allowed[0];
    }

    /** Убираем адреса, от которых давно ничего не было, — чтобы память не росла бесконечно. */
    private void cleanup(Instant border) {
        if (hits.size() > 10_000) {
            hits.entrySet().removeIf(e -> e.getValue().isEmpty() || e.getValue().peekLast().isBefore(border));
        }
    }
}
