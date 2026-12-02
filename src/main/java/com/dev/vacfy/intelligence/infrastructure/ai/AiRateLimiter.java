package com.dev.vacfy.intelligence.infrastructure.ai;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/** Cuota de solicitudes a la IA por usuario en una ventana deslizante de una hora (en memoria). */
public class AiRateLimiter {
    private static final Duration WINDOW = Duration.ofHours(1);
    private static final String SYSTEM = "<sistema>";

    private final int maxPerHour;
    private final Clock clock;
    private final Map<String, Deque<Instant>> calls = new ConcurrentHashMap<>();

    public AiRateLimiter(int maxPerHour, Clock clock) {
        this.maxPerHour = maxPerHour;
        this.clock = clock;
    }

    /** Registra la llamada si hay cupo. maxPerHour <= 0 = sin límite. */
    public boolean tryAcquire(String userId) {
        if (maxPerHour <= 0) return true;
        Instant now = clock.instant();
        Deque<Instant> window = calls.computeIfAbsent(userId == null ? SYSTEM : userId, k -> new ArrayDeque<>());
        synchronized (window) {
            while (!window.isEmpty() && window.peekFirst().isBefore(now.minus(WINDOW))) window.pollFirst();
            if (window.size() >= maxPerHour) return false;
            window.addLast(now);
            return true;
        }
    }
}
