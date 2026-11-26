package com.agrostock.security;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.env.Environment;
import org.springframework.core.env.Profiles;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.authentication.WebAuthenticationDetailsSource;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.util.UUID;

/**
 * Filtro interceptor HTTP que extrae el token JWT del encabezado Authorization: Bearer <token>,
 * valida su firma criptográfica y establece la autenticación en el SecurityContext de Spring.
 * En modo desarrollo local (autoDevAuth=true), provee una sesión por defecto como OWNER de Don Pedro
 * para que el navegador y run_java.bat conecten de forma inmediata con la base de datos sin fricción.
 */
@Component
public class JwtAuthenticationFilter extends OncePerRequestFilter {

    private final JwtTokenProvider jwtTokenProvider;
    private final boolean autoDevAuth;

    public JwtAuthenticationFilter(JwtTokenProvider jwtTokenProvider, boolean autoDevAuth) {
        this.jwtTokenProvider = jwtTokenProvider;
        this.autoDevAuth = autoDevAuth;
    }

    @Autowired
    public JwtAuthenticationFilter(JwtTokenProvider jwtTokenProvider,
                                   @Value("${security.auto-dev-auth:false}") boolean autoDevAuth,
                                   Environment environment) {
        if (autoDevAuth && environment != null && environment.acceptsProfiles(Profiles.of("prod"))) {
            throw new IllegalStateException("security.auto-dev-auth=true está estrictamente prohibido con el perfil 'prod'.");
        }
        this.jwtTokenProvider = jwtTokenProvider;
        this.autoDevAuth = autoDevAuth;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request,
                                    HttpServletResponse response,
                                    FilterChain filterChain) throws ServletException, IOException {
        String token = resolveToken(request);

        if (StringUtils.hasText(token) && jwtTokenProvider.validateToken(token)) {
            if (jwtTokenProvider.isRefreshToken(token)) {
                SecurityContextHolder.clearContext();
                filterChain.doFilter(request, response);
                return;
            }
            try {
                UUID userId = jwtTokenProvider.getUserId(token);
                UUID tenantId = jwtTokenProvider.getTenantId(token);
                String email = jwtTokenProvider.getEmail(token);
                UserRole role = jwtTokenProvider.getRole(token);
                String establishment = jwtTokenProvider.getEstablishmentName(token);

                UserPrincipal principal = new UserPrincipal(
                        userId,
                        tenantId,
                        email,
                        "", // Sin contraseña en el contexto de sesión/token
                        role,
                        establishment,
                        true
                );

                UsernamePasswordAuthenticationToken authentication =
                        new UsernamePasswordAuthenticationToken(principal, null, principal.getAuthorities());
                authentication.setDetails(new WebAuthenticationDetailsSource().buildDetails(request));

                SecurityContextHolder.getContext().setAuthentication(authentication);
            } catch (Exception ex) {
                // Si ocurre algún error deserializando los claims, limpiamos el contexto
                SecurityContextHolder.clearContext();
            }
        } else if (autoDevAuth && !StringUtils.hasText(token)) {
            // MODO DESARROLLO LOCAL AUTOMÁTICO:
            // Permite que la interfaz web cargue los datos de ganaderia.db directamente al abrir localhost:8000
            String roleHeader = request.getHeader("X-Dev-Role");
            UserRole devRole = UserRole.OWNER;
            if (StringUtils.hasText(roleHeader)) {
                try {
                    devRole = UserRole.valueOf(roleHeader.toUpperCase().trim());
                } catch (IllegalArgumentException ignored) {}
            }

            UserPrincipal devPrincipal = new UserPrincipal(
                    UUID.fromString("10000000-0000-0000-0000-000000000001"),
                    UUID.fromString("00000000-0000-0000-0000-000000000001"),
                    "owner@agrostock.com",
                    "",
                    devRole,
                    "Establecimiento Don Pedro",
                    true
            );

            UsernamePasswordAuthenticationToken authentication =
                    new UsernamePasswordAuthenticationToken(devPrincipal, null, devPrincipal.getAuthorities());
            authentication.setDetails(new WebAuthenticationDetailsSource().buildDetails(request));

            SecurityContextHolder.getContext().setAuthentication(authentication);
        }

        filterChain.doFilter(request, response);
    }

    private String resolveToken(HttpServletRequest request) {
        String bearerToken = request.getHeader("Authorization");
        if (StringUtils.hasText(bearerToken) && bearerToken.startsWith("Bearer ")) {
            return bearerToken.substring(7);
        }
        return null;
    }
}
