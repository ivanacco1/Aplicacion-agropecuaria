package com.agrostock.security;

import io.jsonwebtoken.Claims;
import io.jsonwebtoken.JwtException;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.io.Decoders;
import io.jsonwebtoken.security.Keys;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import javax.crypto.SecretKey;
import java.nio.charset.StandardCharsets;
import java.util.Date;
import java.util.HashSet;
import java.util.Set;
import java.util.UUID;

/**
 * Proveedor y validador de Json Web Tokens (JWT) con JJWT 0.12.x.
 * Administra la creación de Access Tokens (15 minutos) y Refresh Tokens (30 días).
 */
@Component
public class JwtTokenProvider {

    private static final String ISSUER = "agrostock-api";
    private static final String AUDIENCE = "agrostock-client";

    private final SecretKey secretKey;
    private final long accessTokenValidityMs;
    private final long refreshTokenValidityMs;

    public JwtTokenProvider(
            @Value("${jwt.secret:}") String secret,
            @Value("${jwt.access-token-validity-ms:900000}") long accessTokenValidityMs, // 15 minutos por defecto
            @Value("${jwt.refresh-token-validity-ms:2592000000}") long refreshTokenValidityMs // 30 días por defecto
    ) {
        if (secret == null || secret.isBlank()) {
            throw new IllegalStateException("JWT_SECRET (o propiedad jwt.secret) es obligatorio y debe tener al menos 32 bytes.");
        }
        byte[] keyBytes;
        if (secret.startsWith("base64:")) {
            keyBytes = Decoders.BASE64.decode(secret.substring("base64:".length()).trim());
        } else {
            keyBytes = secret.getBytes(StandardCharsets.UTF_8);
        }
        if (keyBytes.length < 32) {
            throw new IllegalStateException("JWT_SECRET debe tener al menos 32 bytes (256 bits) para HMAC-SHA256.");
        }
        Set<Byte> distinctBytes = new HashSet<>();
        for (byte b : keyBytes) {
            distinctBytes.add(b);
        }
        if (distinctBytes.size() < 12) {
            throw new IllegalStateException("JWT_SECRET tiene entropía insuficiente; usa una clave aleatoria segura.");
        }
        this.secretKey = Keys.hmacShaKeyFor(keyBytes);
        this.accessTokenValidityMs = accessTokenValidityMs;
        this.refreshTokenValidityMs = refreshTokenValidityMs;
    }

    public String generateAccessToken(UserPrincipal principal) {
        Date now = new Date();
        Date validity = new Date(now.getTime() + accessTokenValidityMs);

        return Jwts.builder()
                .id(UUID.randomUUID().toString())
                .issuer(ISSUER)
                .audience().add(AUDIENCE).and()
                .subject(principal.getUserId().toString())
                .claim("tenant_id", principal.getTenantId().toString())
                .claim("email", principal.getEmail())
                .claim("role", principal.getRole().name())
                .claim("establishment", principal.getEstablishmentName())
                .issuedAt(now)
                .expiration(validity)
                .signWith(secretKey, Jwts.SIG.HS256)
                .compact();
    }

    public String generateRefreshToken(UserPrincipal principal) {
        Date now = new Date();
        Date validity = new Date(now.getTime() + refreshTokenValidityMs);

        return Jwts.builder()
                .id(UUID.randomUUID().toString())
                .issuer(ISSUER)
                .audience().add(AUDIENCE).and()
                .subject(principal.getUserId().toString())
                .claim("tenant_id", principal.getTenantId().toString())
                .claim("token_type", "REFRESH")
                .issuedAt(now)
                .expiration(validity)
                .signWith(secretKey, Jwts.SIG.HS256)
                .compact();
    }

    public boolean validateToken(String token) {
        try {
            Jwts.parser()
                    .verifyWith(secretKey)
                    .requireIssuer(ISSUER)
                    .requireAudience(AUDIENCE)
                    .build()
                    .parseSignedClaims(token);
            return true;
        } catch (JwtException | IllegalArgumentException e) {
            return false;
        }
    }

    public Claims getClaims(String token) {
        return Jwts.parser()
                .verifyWith(secretKey)
                .requireIssuer(ISSUER)
                .requireAudience(AUDIENCE)
                .build()
                .parseSignedClaims(token)
                .getPayload();
    }

    public UUID getUserId(String token) {
        return UUID.fromString(getClaims(token).getSubject());
    }

    public UUID getTenantId(String token) {
        String tenantStr = getClaims(token).get("tenant_id", String.class);
        return tenantStr != null ? UUID.fromString(tenantStr) : null;
    }

    public String getEmail(String token) {
        return getClaims(token).get("email", String.class);
    }

    public UserRole getRole(String token) {
        String roleStr = getClaims(token).get("role", String.class);
        return roleStr != null ? UserRole.valueOf(roleStr) : UserRole.VIEWER;
    }

    public String getEstablishmentName(String token) {
        return getClaims(token).get("establishment", String.class);
    }

    public boolean isRefreshToken(String token) {
        try {
            return "REFRESH".equals(getClaims(token).get("token_type", String.class));
        } catch (JwtException | IllegalArgumentException e) {
            return false;
        }
    }

    public long getAccessTokenValidityMs() {
        return accessTokenValidityMs;
    }

    public long getRefreshTokenValidityMs() {
        return refreshTokenValidityMs;
    }
}
