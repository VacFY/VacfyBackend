package com.dev.vacfy.intelligence.application.internal.commandservices;

import com.dev.vacfy.intelligence.domain.model.valueobjects.ForecastValues.ReadingPoint;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Últimas lecturas de cada termo en memoria, con la resolución completa del sensor (la base de datos guarda
 * 1 cada 30 s). El pronóstico necesita esa resolución para detectar oscilaciones de apertura.
 */
public class TelemetryWindow {
    private final Duration retention;
    private final Map<String, Deque<ReadingPoint>> windows = new ConcurrentHashMap<>();

    public TelemetryWindow(Duration retention) {
        this.retention = retention;
    }

    public void add(String contenedor, ReadingPoint point) {
        Deque<ReadingPoint> window = windows.computeIfAbsent(contenedor, k -> new ArrayDeque<>());
        synchronized (window) {
            window.addLast(point);
            prune(window, point.at());
        }
    }

    /** Siembra la ventana (tras un reinicio) con lecturas de la base de datos, si está vacía. */
    public void seedIfEmpty(String contenedor, List<ReadingPoint> points) {
        Deque<ReadingPoint> window = windows.computeIfAbsent(contenedor, k -> new ArrayDeque<>());
        synchronized (window) {
            if (!window.isEmpty() || points.isEmpty()) return;
            points.forEach(window::addLast);
            prune(window, points.getLast().at());
        }
    }

    public boolean isEmpty(String contenedor) {
        Deque<ReadingPoint> window = windows.get(contenedor);
        if (window == null) return true;
        synchronized (window) {
            return window.isEmpty();
        }
    }

    public List<ReadingPoint> snapshot(String contenedor) {
        Deque<ReadingPoint> window = windows.get(contenedor);
        if (window == null) return List.of();
        synchronized (window) {
            return List.copyOf(window);
        }
    }

    private void prune(Deque<ReadingPoint> window, Instant now) {
        Instant limit = now.minus(retention);
        while (!window.isEmpty() && window.peekFirst().at().isBefore(limit)) window.pollFirst();
    }

    public static Instant earliest(Instant now, Duration retention) {
        return now.minus(retention);
    }
}
