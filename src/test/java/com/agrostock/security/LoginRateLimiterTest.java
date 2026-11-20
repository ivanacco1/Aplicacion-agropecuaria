package com.agrostock.security;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class LoginRateLimiterTest {

    private LoginRateLimiter rateLimiter;

    @BeforeEach
    void setUp() {
        rateLimiter = new LoginRateLimiter();
    }

    @Test
    @DisplayName("Debe permitir intentos hasta alcanzar el límite máximo")
    void testPermitAttemptsUnderLimit() {
        String ip = "192.168.1.100";
        assertFalse(rateLimiter.isBlocked(ip));

        for (int i = 0; i < LoginRateLimiter.MAX_ATTEMPTS - 1; i++) {
            rateLimiter.recordFailedAttempt(ip);
            assertFalse(rateLimiter.isBlocked(ip), "No debe bloquearse antes del quinto intento fallido");
        }
    }

    @Test
    @DisplayName("Debe bloquear la IP o cuenta tras 5 intentos fallidos consecutivos")
    void testBlockAfterMaxAttempts() {
        String ip = "10.0.0.5";

        for (int i = 0; i < LoginRateLimiter.MAX_ATTEMPTS; i++) {
            rateLimiter.recordFailedAttempt(ip);
        }

        assertTrue(rateLimiter.isBlocked(ip), "Debe estar bloqueado tras alcanzar el límite");
        assertTrue(rateLimiter.getRemainingLockoutSeconds(ip) > 0, "Debe tener tiempo de bloqueo restante");
    }

    @Test
    @DisplayName("Login exitoso debe limpiar los intentos fallidos acumulados")
    void testSuccessResetsCounter() {
        String ip = "172.16.0.2";

        for (int i = 0; i < LoginRateLimiter.MAX_ATTEMPTS - 1; i++) {
            rateLimiter.recordFailedAttempt(ip);
        }

        rateLimiter.recordSuccess(ip);
        assertFalse(rateLimiter.isBlocked(ip));

        // Un nuevo intento fallido empezará desde 1 y no llegará al límite
        rateLimiter.recordFailedAttempt(ip);
        assertFalse(rateLimiter.isBlocked(ip));
    }
}
