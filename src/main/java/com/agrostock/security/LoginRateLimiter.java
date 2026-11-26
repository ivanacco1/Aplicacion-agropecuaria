package com.agrostock.security;

import org.springframework.stereotype.Component;

import java.time.Instant;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Componente de mitigación de ataques de fuerza bruta y DDoS para el endpoint de login.
 * Bloquea temporalmente solicitudes repetidas con credenciales incorrectas.
 */
@Component
public class LoginRateLimiter {

    public static final int MAX_ATTEMPTS = 5;
    public static final long ATTEMPT_WINDOW_SECONDS = 60; // 1 minuto
    public static final long LOCKOUT_DURATION_SECONDS = 900; // 15 minutos

    public static class AttemptRecord {
        int attempts;
        Instant firstAttemptAt;
        Instant lockedUntil;

        AttemptRecord(Instant now) {
            this.attempts = 1;
            this.firstAttemptAt = now;
            this.lockedUntil = null;
        }
    }

    private static final int MAX_TRACKED_KEYS = 5000;
    private final Map<String, AttemptRecord> records = new ConcurrentHashMap<>();

    private void evictExpiredIfNeeded(Instant now) {
        if (records.size() >= MAX_TRACKED_KEYS) {
            records.entrySet().removeIf(entry -> {
                AttemptRecord r = entry.getValue();
                if (r.lockedUntil != null) {
                    return now.isAfter(r.lockedUntil);
                }
                return now.isAfter(r.firstAttemptAt.plusSeconds(ATTEMPT_WINDOW_SECONDS));
            });
        }
    }

    public boolean isBlocked(String key) {
        if (key == null || key.isBlank()) return false;
        AttemptRecord record = records.get(key.toLowerCase().trim());
        if (record == null) return false;

        Instant now = Instant.now();
        if (record.lockedUntil != null) {
            if (now.isBefore(record.lockedUntil)) {
                return true;
            } else {
                // El bloqueo expiró, limpiar
                records.remove(key.toLowerCase().trim());
                return false;
            }
        }
        return false;
    }

    public synchronized void recordFailedAttempt(String key) {
        if (key == null || key.isBlank()) return;
        String cleanKey = key.toLowerCase().trim();
        Instant now = Instant.now();
        evictExpiredIfNeeded(now);

        AttemptRecord record = records.get(cleanKey);
        if (record == null) {
            records.put(cleanKey, new AttemptRecord(now));
            return;
        }

        // Si la ventana de tiempo expiró y no estaba bloqueado, reiniciar contador
        if (record.lockedUntil == null && now.isAfter(record.firstAttemptAt.plusSeconds(ATTEMPT_WINDOW_SECONDS))) {
            record.attempts = 1;
            record.firstAttemptAt = now;
            return;
        }

        record.attempts++;
        if (record.attempts >= MAX_ATTEMPTS) {
            record.lockedUntil = now.plusSeconds(LOCKOUT_DURATION_SECONDS);
        }
    }

    public void recordSuccess(String key) {
        if (key != null) {
            records.remove(key.toLowerCase().trim());
        }
    }

    public long getRemainingLockoutSeconds(String key) {
        if (key == null) return 0;
        AttemptRecord record = records.get(key.toLowerCase().trim());
        if (record == null || record.lockedUntil == null) return 0;

        long remaining = record.lockedUntil.getEpochSecond() - Instant.now().getEpochSecond();
        return Math.max(0, remaining);
    }
}
