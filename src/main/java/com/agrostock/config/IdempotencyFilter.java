package com.agrostock.config;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;
import org.springframework.web.filter.OncePerRequestFilter;
import org.springframework.web.util.ContentCachingResponseWrapper;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Optional;
import java.util.Set;

/**
 * Filtro de idempotencia para mutaciones offline-first usando X-Idempotency-Key.
 * Evita duplicar pesajes, movimientos o tratamientos cuando la cola offline reintenta una petición.
 */
@Component
public class IdempotencyFilter extends OncePerRequestFilter {

    private static final Logger log = LoggerFactory.getLogger(IdempotencyFilter.class);
    private static final Set<String> MUTATING_METHODS = Set.of("POST", "PUT", "PATCH", "DELETE");

    private final JdbcClient jdbcClient;

    public IdempotencyFilter(JdbcClient jdbcClient) {
        this.jdbcClient = jdbcClient;
    }

    private record StoredResponse(int statusCode, String responseBody) {}

    @Override
    protected void doFilterInternal(HttpServletRequest request,
                                    HttpServletResponse response,
                                    FilterChain filterChain) throws ServletException, IOException {
        String method = request.getMethod();
        String path = request.getRequestURI();
        String key = request.getHeader("X-Idempotency-Key");

        if (!MUTATING_METHODS.contains(method)
                || path == null
                || !path.startsWith("/api/")
                || !StringUtils.hasText(key)) {
            filterChain.doFilter(request, response);
            return;
        }

        String trimmedKey = key.trim();
        try {
            Optional<StoredResponse> existing = jdbcClient.sql("""
                    SELECT status_code, response_body
                    FROM idempotency_keys
                    WHERE idempotency_key = ? AND method = ? AND path = ?
                    LIMIT 1
                """)
                .params(trimmedKey, method, path)
                .query((rs, rowNum) -> new StoredResponse(rs.getInt("status_code"), rs.getString("response_body")))
                .optional();

            if (existing.isPresent()) {
                StoredResponse cached = existing.get();
                response.setStatus(cached.statusCode());
                response.setContentType("application/json;charset=UTF-8");
                if (cached.responseBody() != null) {
                    response.getWriter().write(cached.responseBody());
                }
                return;
            }
        } catch (Exception e) {
            log.warn("No se pudo consultar idempotency_keys: {}", e.getMessage());
        }

        ContentCachingResponseWrapper wrappedResponse = new ContentCachingResponseWrapper(response);
        filterChain.doFilter(request, wrappedResponse);

        int status = wrappedResponse.getStatus();
        byte[] content = wrappedResponse.getContentAsByteArray();
        String body = new String(content, StandardCharsets.UTF_8);

        if (status >= 200 && status < 300) {
            try {
                jdbcClient.sql("""
                        INSERT INTO idempotency_keys (idempotency_key, method, path, status_code, response_body)
                        VALUES (?, ?, ?, ?, ?)
                        ON CONFLICT DO NOTHING
                    """)
                    .params(trimmedKey, method, path, status, body)
                    .update();
            } catch (Exception e) {
                log.warn("No se pudo guardar clave de idempotencia {}: {}", trimmedKey, e.getMessage());
            }
        }

        wrappedResponse.copyBodyToResponse();
    }
}
