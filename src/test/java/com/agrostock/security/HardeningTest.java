package com.agrostock.security;

import com.agrostock.service.AuthService;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.jdbc.datasource.SingleConnectionDataSource;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.web.server.ResponseStatusException;

import javax.sql.DataSource;

import static org.junit.jupiter.api.Assertions.*;

class HardeningTest {

    @Test
    @DisplayName("JwtTokenProvider debe fallar si JWT_SECRET está vacío, es menor a 32 bytes o tiene baja entropía")
    void testJwtSecretValidation() {
        assertThrows(IllegalStateException.class, () -> new JwtTokenProvider("", 900000, 2592000000L));
        assertThrows(IllegalStateException.class, () -> new JwtTokenProvider("short-secret", 900000, 2592000000L));
        assertThrows(IllegalStateException.class, () -> new JwtTokenProvider("aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa", 900000, 2592000000L));
    }

    @Test
    @DisplayName("PasswordPolicy debe rechazar contraseñas comunes o que contengan el email")
    void testPasswordPolicy() {
        assertThrows(ResponseStatusException.class, () -> PasswordPolicy.validate("password123", "user@agrostock.com"));
        assertThrows(ResponseStatusException.class, () -> PasswordPolicy.validate("MycarlosPass1!", "carlos@agrostock.com"));
        assertDoesNotThrow(() -> PasswordPolicy.validate("GanaderiaFuerte#2026", "carlos@agrostock.com"));
    }

    @Test
    @DisplayName("AuthService no debe sembrar usuarios demo por defecto")
    void testNoDemoSeedByDefault() {
        DataSource ds = new SingleConnectionDataSource("jdbc:sqlite::memory:", true);
        JdbcClient jdbcClient = JdbcClient.create(ds);
        JwtTokenProvider provider = new JwtTokenProvider(
                "TestSuperSecretKeyForAgroStockSaasTestingPurposeAtLeast32BytesLong!",
                900000,
                2592000000L
        );

        AuthService service = new AuthService(
                jdbcClient,
                new BCryptPasswordEncoder(),
                provider,
                new LoginRateLimiter(),
                false,
                false
        );
        service.initSchemaAndSeedUsers();

        long userCount = jdbcClient.sql("SELECT COUNT(*) FROM users").query(Long.class).single();
        assertEquals(0L, userCount);
    }
}
