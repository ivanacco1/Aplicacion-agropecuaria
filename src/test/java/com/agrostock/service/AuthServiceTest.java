package com.agrostock.service;

import com.agrostock.dto.AuthResponse;
import com.agrostock.dto.LoginRequest;
import com.agrostock.dto.RegisterTenantRequest;
import com.agrostock.security.JwtTokenProvider;
import com.agrostock.security.UserRole;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.jdbc.datasource.SingleConnectionDataSource;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.web.server.ResponseStatusException;

import javax.sql.DataSource;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertThrows;

class AuthServiceTest {

    private AuthService authService;
    private JwtTokenProvider jwtTokenProvider;
    private PasswordEncoder passwordEncoder;
    private JdbcClient jdbcClient;

    @BeforeEach
    void setUp() {
        DataSource ds = new SingleConnectionDataSource("jdbc:sqlite::memory:", true);
        jdbcClient = JdbcClient.create(ds);
        passwordEncoder = new BCryptPasswordEncoder();
        jwtTokenProvider = new JwtTokenProvider(
            "TestSuperSecretKeyForAgroStockSaasTestingPurposeAtLeast32BytesLong!",
            900000,
            2592000000L
        );

        authService = new AuthService(jdbcClient, passwordEncoder, jwtTokenProvider);
        authService.initSchemaAndSeedUsers();
    }

    @Test
    @DisplayName("Login con credenciales válidas debe retornar Access Token y setear cookie Refresh Token")
    void testLoginSuccess() {
        MockHttpServletResponse response = new MockHttpServletResponse();
        LoginRequest request = new LoginRequest("owner@agrostock.com", "password123");

        AuthResponse authResponse = authService.login(request, response);

        assertThat(authResponse).isNotNull();
        assertThat(authResponse.accessToken()).isNotBlank();
        assertThat(authResponse.role()).isEqualTo("OWNER");
        assertThat(authResponse.email()).isEqualTo("owner@agrostock.com");
        assertThat(authResponse.establishmentName()).isEqualTo("Establecimiento Don Pedro");

        // Validar cookie refresh
        assertThat(response.getHeader("Set-Cookie")).contains(AuthService.REFRESH_TOKEN_COOKIE_NAME);
        assertThat(response.getHeader("Set-Cookie")).contains("HttpOnly");
    }

    @Test
    @DisplayName("Login con password incorrecta debe arrojar ResponseStatusException 401")
    void testLoginInvalidPassword() {
        MockHttpServletResponse response = new MockHttpServletResponse();
        LoginRequest request = new LoginRequest("owner@agrostock.com", "wrong-password");

        assertThrows(ResponseStatusException.class, () -> authService.login(request, response));
    }

    @Test
    @DisplayName("Login con email inexistente debe arrojar ResponseStatusException 401")
    void testLoginNonExistentEmail() {
        MockHttpServletResponse response = new MockHttpServletResponse();
        LoginRequest request = new LoginRequest("inexistente@agrostock.com", "password123");

        assertThrows(ResponseStatusException.class, () -> authService.login(request, response));
    }

    @Test
    @DisplayName("Registro de nueva estancia B2B crea Tenant y usuario OWNER")
    void testRegisterEstablishment() {
        MockHttpServletResponse response = new MockHttpServletResponse();
        RegisterTenantRequest request = new RegisterTenantRequest(
            "Cabaña Los Ombúes",
            "admin@losombues.com",
            "Segura2026!",
            "Carlos Casares",
            "02.045.1.00999/01"
        );

        AuthResponse authResponse = authService.registerEstablishment(request, response);

        assertThat(authResponse).isNotNull();
        assertThat(authResponse.establishmentName()).isEqualTo("Cabaña Los Ombúes");
        assertThat(authResponse.role()).isEqualTo(UserRole.OWNER.name());
        assertThat(authResponse.email()).isEqualTo("admin@losombues.com");

        // Intentar registrar el mismo email de nuevo debe fallar con 409
        assertThrows(ResponseStatusException.class, () -> authService.registerEstablishment(request, response));
    }

    @Test
    @DisplayName("Validación y extracción de Claims del Token JWT")
    void testJwtClaims() {
        MockHttpServletResponse response = new MockHttpServletResponse();
        AuthResponse login = authService.login(new LoginRequest("vet@agrostock.com", "password123"), response);

        assertThat(jwtTokenProvider.validateToken(login.accessToken())).isTrue();
        assertThat(jwtTokenProvider.getRole(login.accessToken())).isEqualTo(UserRole.VET);
        assertThat(jwtTokenProvider.getEmail(login.accessToken())).isEqualTo("vet@agrostock.com");
    }
}
