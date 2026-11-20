package com.agrostock.tenant;

import com.agrostock.security.UserPrincipal;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.util.UUID;

/**
 * Filtro que enlaza el Tenant ID del usuario autenticado con el ThreadLocal TenantContext.
 * Limpia rigurosamente el contexto en el bloque finally para prevenir fugas de datos entre hilos de Tomcat.
 */
@Component
public class TenantFilter extends OncePerRequestFilter {

    @Override
    protected void doFilterInternal(HttpServletRequest request,
                                    HttpServletResponse response,
                                    FilterChain filterChain) throws ServletException, IOException {
        try {
            UUID tenantId = null;
            Authentication auth = SecurityContextHolder.getContext().getAuthentication();

            if (auth != null && auth.getPrincipal() instanceof UserPrincipal principal) {
                tenantId = principal.getTenantId();
            } else {
                // Fallback para llamadas de servicio interno o desarrollo
                String headerTenant = request.getHeader("X-Tenant-ID");
                if (StringUtils.hasText(headerTenant)) {
                    try {
                        tenantId = UUID.fromString(headerTenant.trim());
                    } catch (IllegalArgumentException ignored) {}
                }
            }

            if (tenantId != null) {
                TenantContext.setTenantId(tenantId);
            }

            filterChain.doFilter(request, response);
        } finally {
            TenantContext.clear();
        }
    }
}
