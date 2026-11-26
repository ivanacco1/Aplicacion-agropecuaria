package com.agrostock.security;

import com.agrostock.config.IdempotencyFilter;
import com.agrostock.tenant.TenantFilter;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.web.servlet.FilterRegistrationBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.config.Customizer;
import org.springframework.security.config.annotation.authentication.configuration.AuthenticationConfiguration;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.annotation.web.configurers.HeadersConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.DelegatingPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;
import org.springframework.web.cors.CorsConfiguration;
import org.springframework.web.cors.CorsConfigurationSource;
import org.springframework.web.cors.UrlBasedCorsConfigurationSource;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;

/**
 * Configuración central de Seguridad Empresarial para AgroStock SaaS.
 * Define la política de autenticación JWT Stateless y el control de acceso
 * basado en roles (RBAC) con separación estricta de dominios de negocio.
 */
@Configuration
@EnableWebSecurity
@EnableMethodSecurity
public class SecurityConfig {

    private final JwtAuthenticationFilter jwtAuthenticationFilter;
    private final TenantFilter tenantFilter;
    private final IdempotencyFilter idempotencyFilter;
    private final String corsAllowedOrigins;
    private final boolean autoDevAuth;

    public SecurityConfig(JwtAuthenticationFilter jwtAuthenticationFilter,
                          TenantFilter tenantFilter,
                          IdempotencyFilter idempotencyFilter,
                          @Value("${cors.allowed-origins:http://localhost:*,http://127.0.0.1:*}") String corsAllowedOrigins,
                          @Value("${security.auto-dev-auth:false}") boolean autoDevAuth) {
        this.jwtAuthenticationFilter = jwtAuthenticationFilter;
        this.tenantFilter = tenantFilter;
        this.idempotencyFilter = idempotencyFilter;
        this.corsAllowedOrigins = corsAllowedOrigins;
        this.autoDevAuth = autoDevAuth;
    }

    @Bean
    public PasswordEncoder passwordEncoder() {
        BCryptPasswordEncoder defaultEncoder = new BCryptPasswordEncoder(12);
        DelegatingPasswordEncoder delegating = new DelegatingPasswordEncoder("bcrypt", Map.of("bcrypt", defaultEncoder));
        delegating.setDefaultPasswordEncoderForMatches(defaultEncoder);
        return delegating;
    }

    @Bean
    public AuthenticationManager authenticationManager(AuthenticationConfiguration config) throws Exception {
        return config.getAuthenticationManager();
    }

    @Bean
    public SecurityFilterChain filterChain(HttpSecurity http) throws Exception {
        http
            .csrf(AbstractHttpConfigurer::disable)
            .cors(cors -> cors.configurationSource(corsConfigurationSource()))
            .sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
            .headers(headers -> headers
                .frameOptions(HeadersConfigurer.FrameOptionsConfig::deny)
                .contentTypeOptions(Customizer.withDefaults())
                .xssProtection(HeadersConfigurer.XXssConfig::disable)
                .httpStrictTransportSecurity(hsts -> hsts
                    .includeSubDomains(true)
                    .maxAgeInSeconds(31536000)
                )
                .contentSecurityPolicy(csp -> csp.policyDirectives(
                    "default-src 'self'; " +
                    "script-src 'self' 'unsafe-inline'; " +
                    "style-src 'self' 'unsafe-inline'; " +
                    "img-src 'self' data: blob:; " +
                    "font-src 'self' data:; " +
                    "connect-src 'self'; " +
                    "form-action 'self'; " +
                    "object-src 'none'; " +
                    "base-uri 'self'; " +
                    "frame-ancestors 'none'"
                ))
            )
            .authorizeHttpRequests(auth -> auth
                // 1. Archivos estáticos y Single Page App (PWA)
                .requestMatchers("/", "/index.html", "/manifest.json", "/sw.js", "/static/**", "/favicon.ico", "/css/**", "/js/**").permitAll()

                // 2. Endpoints públicos de autenticación y estado del sistema
                .requestMatchers("/api/auth/**").permitAll()
                .requestMatchers("/actuator/health", "/actuator/info").permitAll()
                .requestMatchers("/actuator/metrics", "/actuator/metrics/**").hasRole("OWNER")

                // 3. RBAC - OWNER: Gestión total, finanzas, valoración, usuarios, márgenes, facturación, backup
                .requestMatchers("/api/economics/**").hasRole("OWNER")
                .requestMatchers("/api/tenants/**").hasRole("OWNER")
                .requestMatchers("/api/users/**").hasRole("OWNER")
                .requestMatchers("/api/billing/**").hasRole("OWNER")
                .requestMatchers("/api/backup/**").hasRole("OWNER")

                // 4. RBAC - VET: Sanidad, insumos, tratamientos individuales y aprobación de guías de despacho
                .requestMatchers("/api/health-events/**").hasAnyRole("OWNER", "VET")
                .requestMatchers(HttpMethod.POST, "/api/health-schedule", "/api/health-schedule/**").hasAnyRole("OWNER", "VET")
                .requestMatchers(HttpMethod.PUT, "/api/health-schedule/**").hasAnyRole("OWNER", "VET")
                .requestMatchers(HttpMethod.DELETE, "/api/health-schedule/**").hasAnyRole("OWNER", "VET")
                .requestMatchers(HttpMethod.POST, "/api/reproduction/seasons").hasAnyRole("OWNER", "VET", "FOREMAN")
                .requestMatchers(HttpMethod.POST, "/api/reproduction/pregnancy-checks").hasAnyRole("OWNER", "VET")
                .requestMatchers(HttpMethod.PUT, "/api/reproduction/**").hasAnyRole("OWNER", "VET")
                .requestMatchers(HttpMethod.POST, "/api/animals/*/treatments").hasAnyRole("OWNER", "VET")
                .requestMatchers("/api/supplies/**").hasAnyRole("OWNER", "VET")
                .requestMatchers(HttpMethod.POST, "/api/dispatches/**").hasAnyRole("OWNER", "VET")
                .requestMatchers(HttpMethod.PUT, "/api/dispatches/**").hasAnyRole("OWNER", "VET")
                .requestMatchers(HttpMethod.DELETE, "/api/dispatches/**").hasRole("OWNER")

                // 5. RBAC - OPERACIONES DE CAMPO (OWNER, FOREMAN): Lotes, Potreros, Animales, Manga, Pesajes y Bajas
                .requestMatchers(HttpMethod.POST, "/api/batches", "/api/batches/**").hasAnyRole("OWNER", "FOREMAN")
                .requestMatchers(HttpMethod.PUT, "/api/batches", "/api/batches/**").hasAnyRole("OWNER", "FOREMAN")
                .requestMatchers(HttpMethod.DELETE, "/api/batches", "/api/batches/**").hasAnyRole("OWNER", "FOREMAN")
                .requestMatchers(HttpMethod.POST, "/api/paddocks", "/api/paddocks/**").hasAnyRole("OWNER", "FOREMAN")
                .requestMatchers(HttpMethod.PUT, "/api/paddocks", "/api/paddocks/**").hasAnyRole("OWNER", "FOREMAN")
                .requestMatchers(HttpMethod.DELETE, "/api/paddocks", "/api/paddocks/**").hasAnyRole("OWNER", "FOREMAN")
                .requestMatchers(HttpMethod.POST, "/api/animals", "/api/animals/**").hasAnyRole("OWNER", "FOREMAN")
                .requestMatchers(HttpMethod.PUT, "/api/animals", "/api/animals/**").hasAnyRole("OWNER", "FOREMAN")
                .requestMatchers(HttpMethod.DELETE, "/api/animals", "/api/animals/**").hasAnyRole("OWNER", "FOREMAN")
                .requestMatchers(HttpMethod.POST, "/api/rainfall", "/api/rainfall/**").hasAnyRole("OWNER", "FOREMAN")
                .requestMatchers(HttpMethod.DELETE, "/api/rainfall/**").hasAnyRole("OWNER", "FOREMAN")
                .requestMatchers(HttpMethod.POST, "/api/infrastructure", "/api/infrastructure/**").hasAnyRole("OWNER", "FOREMAN")
                .requestMatchers(HttpMethod.PUT, "/api/infrastructure/**").hasAnyRole("OWNER", "FOREMAN")
                .requestMatchers(HttpMethod.DELETE, "/api/infrastructure/**").hasRole("OWNER")

                // 6. BLOQUEO GLOBAL DE MUTADORES (Zero-Trust / Deny by Default)
                // Cualquier POST, PUT, PATCH o DELETE en /api/** que no esté explícitamente autorizado arriba es DENEGADO.
                // Esto garantiza que el rol VIEWER (u otros) jamás pueda mutar datos.
                .requestMatchers(HttpMethod.POST, "/api/**").denyAll()
                .requestMatchers(HttpMethod.PUT, "/api/**").denyAll()
                .requestMatchers(HttpMethod.PATCH, "/api/**").denyAll()
                .requestMatchers(HttpMethod.DELETE, "/api/**").denyAll()

                // 7. RBAC - VIEWER / Acceso Lectura General (Todos los roles autenticados)
                .requestMatchers(HttpMethod.GET, "/api/dispatches/**").hasAnyRole("OWNER", "VET", "FOREMAN", "VIEWER")
                .requestMatchers(HttpMethod.GET, "/api/health-schedule/**").hasAnyRole("OWNER", "VET", "FOREMAN", "VIEWER")
                .requestMatchers(HttpMethod.GET, "/api/reproduction/**").hasAnyRole("OWNER", "VET", "FOREMAN", "VIEWER")
                .requestMatchers(HttpMethod.GET, "/api/rainfall/**").hasAnyRole("OWNER", "VET", "FOREMAN", "VIEWER")
                .requestMatchers(HttpMethod.GET, "/api/infrastructure/**").hasAnyRole("OWNER", "VET", "FOREMAN", "VIEWER")
                .requestMatchers(HttpMethod.GET, "/api/summary/**").hasAnyRole("OWNER", "VET", "FOREMAN", "VIEWER")
                .requestMatchers(HttpMethod.GET, "/api/intelligence/**").hasAnyRole("OWNER", "VET", "FOREMAN", "VIEWER")
                .requestMatchers(HttpMethod.GET, "/api/reports/**").hasAnyRole("OWNER", "VET", "FOREMAN", "VIEWER")
                .requestMatchers(HttpMethod.GET, "/api/batches/**").hasAnyRole("OWNER", "VET", "FOREMAN", "VIEWER")
                .requestMatchers(HttpMethod.GET, "/api/paddocks/**").hasAnyRole("OWNER", "VET", "FOREMAN", "VIEWER")
                .requestMatchers(HttpMethod.GET, "/api/categories/**").hasAnyRole("OWNER", "VET", "FOREMAN", "VIEWER")
                .requestMatchers(HttpMethod.GET, "/api/warehouses/**").hasAnyRole("OWNER", "VET", "FOREMAN", "VIEWER")
                .requestMatchers(HttpMethod.GET, "/api/history/**").hasAnyRole("OWNER", "VET", "FOREMAN", "VIEWER")
                .requestMatchers(HttpMethod.GET, "/api/animals/**").hasAnyRole("OWNER", "VET", "FOREMAN", "VIEWER")

                // Bloqueo por defecto de cualquier otro GET bajo /api/** no declarado explícitamente
                .requestMatchers(HttpMethod.GET, "/api/**").denyAll()

                // Cualquier otro endpoint requiere usuario autenticado
                .anyRequest().authenticated()
            )
            .exceptionHandling(ex -> ex
                .authenticationEntryPoint((request, response, authException) -> {
                    response.setStatus(HttpServletResponse.SC_UNAUTHORIZED);
                    response.setContentType("application/json;charset=UTF-8");
                    response.getWriter().write(
                        "{\"timestamp\":\"" + Instant.now() + "\",\"status\":401,\"error\":\"Unauthorized\",\"message\":\"Sesión no iniciada o expirada. Inicia sesión nuevamente.\"}"
                    );
                })
                .accessDeniedHandler((request, response, accessDeniedException) -> {
                    response.setStatus(HttpServletResponse.SC_FORBIDDEN);
                    response.setContentType("application/json;charset=UTF-8");
                    response.getWriter().write(
                        "{\"timestamp\":\"" + Instant.now() + "\",\"status\":403,\"error\":\"Forbidden\",\"message\":\"No tienes permisos suficientes para realizar esta operación con tu rol actual.\"}"
                    );
                })
            )
            .addFilterBefore(jwtAuthenticationFilter, UsernamePasswordAuthenticationFilter.class)
            .addFilterAfter(tenantFilter, JwtAuthenticationFilter.class)
            .addFilterAfter(idempotencyFilter, TenantFilter.class);

        return http.build();
    }

    @Bean
    public CorsConfigurationSource corsConfigurationSource() {
        CorsConfiguration configuration = new CorsConfiguration();
        List<String> origins = Arrays.stream(corsAllowedOrigins.split(","))
            .map(String::trim)
            .filter(s -> !s.isEmpty())
            .toList();
        configuration.setAllowedOriginPatterns(origins);
        configuration.setAllowedMethods(List.of("GET", "POST", "PUT", "DELETE", "OPTIONS", "PATCH"));
        List<String> allowedHeaders = new ArrayList<>(List.of(
            "Authorization", "Content-Type", "X-Tenant-ID", "X-Idempotency-Key", "Accept", "Origin", "X-Requested-With"
        ));
        if (autoDevAuth) {
            allowedHeaders.add("X-Dev-Role");
        }
        configuration.setAllowedHeaders(allowedHeaders);
        configuration.setAllowCredentials(true);
        configuration.setMaxAge(3600L);
        UrlBasedCorsConfigurationSource source = new UrlBasedCorsConfigurationSource();
        source.registerCorsConfiguration("/**", configuration);
        return source;
    }

    @Bean
    public FilterRegistrationBean<JwtAuthenticationFilter> disableJwtFilterAutoReg(JwtAuthenticationFilter filter) {
        FilterRegistrationBean<JwtAuthenticationFilter> registration = new FilterRegistrationBean<>(filter);
        registration.setEnabled(false);
        return registration;
    }

    @Bean
    public FilterRegistrationBean<TenantFilter> disableTenantFilterAutoReg(TenantFilter filter) {
        FilterRegistrationBean<TenantFilter> registration = new FilterRegistrationBean<>(filter);
        registration.setEnabled(false);
        return registration;
    }

    @Bean
    public FilterRegistrationBean<IdempotencyFilter> disableIdempotencyFilterAutoReg(IdempotencyFilter filter) {
        FilterRegistrationBean<IdempotencyFilter> registration = new FilterRegistrationBean<>(filter);
        registration.setEnabled(false);
        return registration;
    }
}
