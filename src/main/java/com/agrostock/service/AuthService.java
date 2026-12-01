package com.agrostock.service;

import com.agrostock.dto.AuthResponse;
import com.agrostock.dto.LoginRequest;
import com.agrostock.dto.UserDto;
import com.agrostock.security.JwtTokenProvider;
import com.agrostock.security.UserPrincipal;
import com.agrostock.security.UserRole;
import jakarta.annotation.PostConstruct;
import jakarta.servlet.http.Cookie;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseCookie;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Instant;
import java.util.Arrays;
import java.util.HexFormat;
import java.util.Map;
import java.util.UUID;

/**
 * Servicio de Autenticación, Sesiones y Gestión de Tokens JWT para la estancia.
 */
@Service
public class AuthService {

    private static final Logger log = LoggerFactory.getLogger(AuthService.class);
    public static final String REFRESH_TOKEN_COOKIE_NAME = "agrostock_refresh_token";

    private final JdbcClient jdbcClient;
    private final PasswordEncoder passwordEncoder;
    private final JwtTokenProvider jwtTokenProvider;
    private final com.agrostock.security.LoginRateLimiter loginRateLimiter;
    private final boolean seedDemoUsers;
    private final boolean cookieSecure;
    private final boolean trustProxyHeaders;
    private final String datasourceUrl;

    @org.springframework.beans.factory.annotation.Autowired
    public AuthService(JdbcClient jdbcClient,
                       PasswordEncoder passwordEncoder,
                       JwtTokenProvider jwtTokenProvider,
                       com.agrostock.security.LoginRateLimiter loginRateLimiter,
                       @Value("${security.seed-demo-users:false}") boolean seedDemoUsers,
                       @Value("${security.cookie.secure:true}") boolean cookieSecure,
                       @Value("${security.trust-proxy-headers:false}") boolean trustProxyHeaders,
                       @Value("${spring.datasource.url:jdbc:sqlite:ganaderia.db}") String datasourceUrl) {
        this.jdbcClient = jdbcClient;
        this.passwordEncoder = passwordEncoder;
        this.jwtTokenProvider = jwtTokenProvider;
        this.loginRateLimiter = loginRateLimiter != null ? loginRateLimiter : new com.agrostock.security.LoginRateLimiter();
        this.seedDemoUsers = seedDemoUsers;
        this.cookieSecure = cookieSecure;
        this.trustProxyHeaders = trustProxyHeaders;
        this.datasourceUrl = datasourceUrl;
    }

    public AuthService(JdbcClient jdbcClient,
                       PasswordEncoder passwordEncoder,
                       JwtTokenProvider jwtTokenProvider,
                       com.agrostock.security.LoginRateLimiter loginRateLimiter,
                       boolean seedDemoUsers,
                       boolean cookieSecure) {
        this(jdbcClient, passwordEncoder, jwtTokenProvider, loginRateLimiter,
                seedDemoUsers, cookieSecure, false, "jdbc:sqlite:ganaderia.db");
    }

    AuthService(JdbcClient jdbcClient,
                PasswordEncoder passwordEncoder,
                JwtTokenProvider jwtTokenProvider) {
        this(jdbcClient, passwordEncoder, jwtTokenProvider, new com.agrostock.security.LoginRateLimiter(),
                true, false, false, "jdbc:sqlite:ganaderia.db");
    }

    @PostConstruct
    public void initSchemaAndSeedUsers() {
        boolean isSqlite = datasourceUrl != null && datasourceUrl.toLowerCase().startsWith("jdbc:sqlite:");
        try {
            if (isSqlite) {
                // 1. Crear tablas de Usuarios y Refresh Tokens si no existen (en PostgreSQL las gestiona migration-postgres.sql)
                jdbcClient.sql("""
                    CREATE TABLE IF NOT EXISTS users (
                        id TEXT PRIMARY KEY,
                        email TEXT UNIQUE NOT NULL,
                        password_hash TEXT NOT NULL,
                        full_name TEXT NOT NULL,
                        role TEXT NOT NULL DEFAULT 'VIEWER',
                        active INTEGER DEFAULT 1,
                        created_at TEXT DEFAULT (datetime('now', 'localtime'))
                    );
                """).update();

                jdbcClient.sql("""
                    CREATE TABLE IF NOT EXISTS refresh_tokens (
                        id TEXT PRIMARY KEY,
                        user_id TEXT NOT NULL REFERENCES users(id) ON DELETE CASCADE,
                        token_hash TEXT NOT NULL,
                        expires_at TEXT NOT NULL,
                        revoked INTEGER DEFAULT 0,
                        created_at TEXT DEFAULT (datetime('now', 'localtime'))
                    );
                """).update();
            }

            // 2. Sembrar Usuarios de demostración si security.seed-demo-users=true
            if (seedDemoUsers) {
                long userCount = jdbcClient.sql("SELECT COUNT(*) FROM users").query(Long.class).single();
                if (userCount == 0) {
                    String defaultPassHash = passwordEncoder.encode("password123");

                    // OWNER (Dueño / Administrador general)
                    jdbcClient.sql("""
                        INSERT INTO users (id, email, password_hash, full_name, role, active)
                        VALUES (?, ?, ?, ?, ?, TRUE)
                    """).params(UUID.randomUUID().toString(), "owner@agrostock.com", defaultPassHash, "Juan Pedro Hernandez (Dueño)", "OWNER").update();

                    // VET (Veterinario de Campo)
                    jdbcClient.sql("""
                        INSERT INTO users (id, email, password_hash, full_name, role, active)
                        VALUES (?, ?, ?, ?, ?, TRUE)
                    """).params(UUID.randomUUID().toString(), "vet@agrostock.com", defaultPassHash, "Dra. Sofía Martínez (Veterinaria)", "VET").update();

                    // FOREMAN (Capataz de Manga)
                    jdbcClient.sql("""
                        INSERT INTO users (id, email, password_hash, full_name, role, active)
                        VALUES (?, ?, ?, ?, ?, TRUE)
                    """).params(UUID.randomUUID().toString(), "capataz@agrostock.com", defaultPassHash, "Esteban Benítez (Capataz)", "FOREMAN").update();

                    // VIEWER (Inversor / Auditor)
                    jdbcClient.sql("""
                        INSERT INTO users (id, email, password_hash, full_name, role, active)
                        VALUES (?, ?, ?, ?, ?, TRUE)
                    """).params(UUID.randomUUID().toString(), "inversor@agrostock.com", defaultPassHash, "Grupo Inversor Pampa Sur", "VIEWER").update();
                }
            }

        } catch (Exception e) {
            log.warn("Aviso al inicializar tablas de seguridad: {}", e.getMessage());
        }
    }

    private record UserDbRow(
        String id,
        String email,
        String passwordHash,
        String fullName,
        String role,
        boolean active
    ) {}

    public AuthResponse login(LoginRequest request, HttpServletResponse response) {
        String clientIp = resolveRequestClientIp();
        return login(request, clientIp, response);
    }

    private String resolveRequestClientIp() {
        try {
            org.springframework.web.context.request.RequestAttributes attrs =
                    org.springframework.web.context.request.RequestContextHolder.getRequestAttributes();
            if (attrs instanceof org.springframework.web.context.request.ServletRequestAttributes servletAttrs) {
                HttpServletRequest req = servletAttrs.getRequest();
                if (trustProxyHeaders) {
                    String ip = req.getHeader("CF-Connecting-IP");
                    if (ip == null || ip.isBlank()) {
                        ip = req.getHeader("X-Forwarded-For");
                        if (ip != null && !ip.isBlank() && ip.contains(",")) {
                            ip = ip.split(",")[0].trim();
                        }
                    }
                    if (ip != null && !ip.isBlank()) {
                        return ip.trim();
                    }
                }
                return req.getRemoteAddr();
            }
        } catch (Exception ignored) {}
        return null;
    }

    public AuthResponse login(LoginRequest request, String clientIp, HttpServletResponse response) {
        String emailKey = "acct:" + request.email().trim().toLowerCase();
        String ipKey = (clientIp != null && !clientIp.isBlank()) ? "ip:" + clientIp.trim() : null;

        if (loginRateLimiter.isBlocked(emailKey) || (ipKey != null && loginRateLimiter.isBlocked(ipKey))) {
            long remaining = Math.max(
                loginRateLimiter.getRemainingLockoutSeconds(emailKey),
                ipKey != null ? loginRateLimiter.getRemainingLockoutSeconds(ipKey) : 0
            );
            long minutes = Math.max(1, remaining / 60);
            throw new ResponseStatusException(HttpStatus.TOO_MANY_REQUESTS,
                "Demasiados intentos fallidos. Acceso bloqueado temporalmente por " + minutes + " minuto(s) por seguridad.");
        }

        var userOptional = jdbcClient.sql("""
                SELECT id, email, password_hash, full_name, role, active
                FROM users
                WHERE LOWER(email) = LOWER(?)
            """)
            .params(request.email().trim())
            .query((rs, rowNum) -> new UserDbRow(
                rs.getString("id"),
                rs.getString("email"),
                rs.getString("password_hash"),
                rs.getString("full_name"),
                rs.getString("role"),
                rs.getBoolean("active")
            ))
            .optional();

        if (userOptional.isEmpty()) {
            loginRateLimiter.recordFailedAttempt(emailKey);
            if (ipKey != null) loginRateLimiter.recordFailedAttempt(ipKey);
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Credenciales de acceso inválidas");
        }

        UserDbRow user = userOptional.get();

        if (!passwordEncoder.matches(request.password(), user.passwordHash())) {
            loginRateLimiter.recordFailedAttempt(emailKey);
            if (ipKey != null) loginRateLimiter.recordFailedAttempt(ipKey);
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Credenciales de acceso inválidas");
        }

        if (!user.active()) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "La cuenta de usuario se encuentra suspendida o inactiva");
        }

        // Login exitoso: reiniciar contador de intentos fallidos
        loginRateLimiter.recordSuccess(emailKey);
        if (ipKey != null) loginRateLimiter.recordSuccess(ipKey);

        UUID userId = UUID.fromString(user.id());
        String email = user.email();
        UserRole role = UserRole.valueOf(user.role());

        UserPrincipal principal = new UserPrincipal(
            userId,
            email,
            "",
            role,
            true
        );

        String accessToken = jwtTokenProvider.generateAccessToken(principal);
        String refreshToken = jwtTokenProvider.generateRefreshToken(principal);

        persistRefreshToken(userId, refreshToken);
        // Adjuntar Refresh Token como Cookie HttpOnly y Segura
        addRefreshTokenCookie(response, refreshToken);

        return new AuthResponse(
            accessToken,
            jwtTokenProvider.getAccessTokenValidityMs() / 1000,
            userId.toString(),
            email,
            user.fullName(),
            role.name()
        );
    }

    private record RefreshTokenRow(String userId, String expiresAt, boolean revoked) {}

    public AuthResponse refreshToken(HttpServletRequest request, HttpServletResponse response) {
        String clientIp = resolveRequestClientIp();
        if (clientIp != null && !clientIp.isBlank() && loginRateLimiter.isBlocked("refresh:" + clientIp)) {
            throw new ResponseStatusException(HttpStatus.TOO_MANY_REQUESTS,
                "Demasiados intentos de renovación de sesión. Intenta más tarde.");
        }

        String refreshToken = extractCookie(request, REFRESH_TOKEN_COOKIE_NAME);
        if (refreshToken == null
                || !jwtTokenProvider.validateToken(refreshToken)
                || !jwtTokenProvider.isRefreshToken(refreshToken)) {
            if (clientIp != null && !clientIp.isBlank()) {
                loginRateLimiter.recordFailedAttempt("refresh:" + clientIp);
            }
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Refresh Token ausente, inválido o expirado");
        }

        String tokenHash = hashToken(refreshToken);
        var tokenRowOpt = jdbcClient.sql(
                "SELECT user_id, expires_at, revoked FROM refresh_tokens WHERE token_hash = ?")
            .params(tokenHash)
            .query((rs, rowNum) -> new RefreshTokenRow(
                rs.getString("user_id"),
                rs.getString("expires_at"),
                rs.getBoolean("revoked")
            ))
            .optional();

        if (tokenRowOpt.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Refresh Token revocado o no reconocido");
        }

        RefreshTokenRow tokenRow = tokenRowOpt.get();
        if (tokenRow.revoked()) {
            // Detección de reuso: revocar todas las sesiones del usuario comprometido
            log.warn("Posible reuso de Refresh Token revocado para user_id={}. Revocando todas las sesiones.", tokenRow.userId());
            jdbcClient.sql("UPDATE refresh_tokens SET revoked = TRUE WHERE user_id = ?")
                .params(tokenRow.userId())
                .update();
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Refresh Token revocado; sesiones cerradas por seguridad");
        }

        try {
            if (parseTimestamp(tokenRow.expiresAt()).isBefore(Instant.now())) {
                jdbcClient.sql("UPDATE refresh_tokens SET revoked = TRUE WHERE token_hash = ?")
                    .params(tokenHash)
                    .update();
                throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Refresh Token expirado");
            }
        } catch (ResponseStatusException e) {
            throw e;
        } catch (Exception ignored) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Refresh Token con fecha inválida");
        }

        UUID userId = jwtTokenProvider.getUserId(refreshToken);

        var userOptional = jdbcClient.sql("""
                SELECT id, email, password_hash, full_name, role, active
                FROM users
                WHERE id = ?
            """)
            .params(userId.toString())
            .query((rs, rowNum) -> new UserDbRow(
                rs.getString("id"),
                rs.getString("email"),
                rs.getString("password_hash"),
                rs.getString("full_name"),
                rs.getString("role"),
                rs.getBoolean("active")
            ))
            .optional();

        if (userOptional.isEmpty() || !userOptional.get().active()) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Usuario no encontrado o dado de baja");
        }

        UserDbRow user = userOptional.get();
        UserRole role = UserRole.valueOf(user.role());

        UserPrincipal principal = new UserPrincipal(
            userId,
            user.email(),
            "",
            role,
            true
        );

        String newAccessToken = jwtTokenProvider.generateAccessToken(principal);
        String newRefreshToken = jwtTokenProvider.generateRefreshToken(principal);

        jdbcClient.sql("UPDATE refresh_tokens SET revoked = TRUE WHERE token_hash = ?")
            .params(tokenHash)
            .update();
        persistRefreshToken(userId, newRefreshToken);

        addRefreshTokenCookie(response, newRefreshToken);

        return new AuthResponse(
            newAccessToken,
            jwtTokenProvider.getAccessTokenValidityMs() / 1000,
            userId.toString(),
            user.email(),
            user.fullName(),
            role.name()
        );
    }

    public void logout(HttpServletResponse response) {
        logout(null, response);
    }

    public void logout(HttpServletRequest request, HttpServletResponse response) {
        if (request != null) {
            String refreshToken = extractCookie(request, REFRESH_TOKEN_COOKIE_NAME);
            if (refreshToken != null) {
                jdbcClient.sql("UPDATE refresh_tokens SET revoked = 1 WHERE token_hash = ?")
                    .params(hashToken(refreshToken))
                    .update();
            }
        }
        ResponseCookie cookie = ResponseCookie.from(REFRESH_TOKEN_COOKIE_NAME, "")
            .httpOnly(true)
            .secure(cookieSecure)
            .path("/api/auth")
            .maxAge(0)
            .sameSite("Lax")
            .build();
        response.addHeader(HttpHeaders.SET_COOKIE, cookie.toString());
    }

    public UserDto getCurrentUser(UserPrincipal principal) {
        var userOptional = jdbcClient.sql("""
                SELECT id, email, full_name, role, active
                FROM users
                WHERE id = ?
            """)
            .params(principal.getUserId().toString())
            .query((rs, rowNum) -> new UserDto(
                rs.getString("id"),
                rs.getString("email"),
                rs.getString("full_name"),
                rs.getString("role"),
                rs.getBoolean("active")
            ))
            .optional();

        return userOptional.orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Usuario no hallado"));
    }

    private void persistRefreshToken(UUID userId, String refreshToken) {
        String expiresAt = Instant.now()
            .plusMillis(jwtTokenProvider.getRefreshTokenValidityMs())
            .toString();
        jdbcClient.sql("""
            INSERT INTO refresh_tokens (id, user_id, token_hash, expires_at, revoked)
            VALUES (?, ?, ?, ?, FALSE)
        """).params(UUID.randomUUID().toString(), userId.toString(), hashToken(refreshToken), expiresAt).update();
    }

    private static Instant parseTimestamp(String raw) {
        try {
            return Instant.parse(raw);
        } catch (Exception ignored) {
            String normalized = raw.trim().replace(' ', 'T');
            if (normalized.matches(".*[+-]\\d{2}$")) {
                normalized = normalized + ":00";
            }
            return java.time.OffsetDateTime.parse(normalized).toInstant();
        }
    }

    private String hashToken(String token) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] hash = digest.digest(token.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(hash);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 no disponible", e);
        }
    }

    private void addRefreshTokenCookie(HttpServletResponse response, String token) {
        long maxAgeSeconds = Math.max(1L, jwtTokenProvider.getRefreshTokenValidityMs() / 1000);
        ResponseCookie cookie = ResponseCookie.from(REFRESH_TOKEN_COOKIE_NAME, token)
            .httpOnly(true)
            .secure(cookieSecure)
            .path("/api/auth")
            .maxAge(maxAgeSeconds)
            .sameSite("Lax")
            .build();
        response.addHeader(HttpHeaders.SET_COOKIE, cookie.toString());
    }

    private String extractCookie(HttpServletRequest request, String cookieName) {
        if (request.getCookies() == null) return null;
        return Arrays.stream(request.getCookies())
            .filter(c -> cookieName.equals(c.getName()))
            .map(Cookie::getValue)
            .findFirst()
            .orElse(null);
    }
}
