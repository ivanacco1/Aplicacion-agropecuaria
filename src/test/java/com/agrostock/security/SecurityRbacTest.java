package com.agrostock.security;

import com.agrostock.tenant.TenantContext;
import com.agrostock.tenant.TenantFilter;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;

import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.*;

class SecurityRbacTest {

    private JwtTokenProvider jwtTokenProvider;
    private final String secretKey = "TestSuperSecretKeyForAgroStockSaasTestingPurposeAtLeast32BytesLong!";
    private final long accessValidityMs = 900000;      // 15 min
    private final long refreshValidityMs = 2592000000L; // 30 días

    @BeforeEach
    void setUp() {
        jwtTokenProvider = new JwtTokenProvider(secretKey, accessValidityMs, refreshValidityMs);
        SecurityContextHolder.clearContext();
        TenantContext.clear();
    }

    @AfterEach
    void tearDown() {
        SecurityContextHolder.clearContext();
        TenantContext.clear();
    }

    @Test
    @DisplayName("JwtTokenProvider debe generar tokens válidos con claims RBAC para cada rol")
    void testTokenGenerationAndClaimsForAllRoles() {
        UUID userId = UUID.randomUUID();
        UUID tenantId = UUID.randomUUID();

        for (UserRole role : UserRole.values()) {
            UserPrincipal principal = new UserPrincipal(
                    userId,
                    tenantId,
                    role.name().toLowerCase() + "@agrostock.com",
                    "password",
                    role,
                    "Estancia Santa María",
                    true
            );
            String token = jwtTokenProvider.generateAccessToken(principal);

            assertNotNull(token);
            assertTrue(jwtTokenProvider.validateToken(token));
            assertEquals(userId, jwtTokenProvider.getUserId(token));
            assertEquals(tenantId, jwtTokenProvider.getTenantId(token));
            assertEquals(role, jwtTokenProvider.getRole(token));
            assertEquals("Estancia Santa María", jwtTokenProvider.getEstablishmentName(token));
        }
    }

    @Test
    @DisplayName("JwtTokenProvider debe rechazar tokens alterados o malformados")
    void testInvalidTokenRejection() {
        assertFalse(jwtTokenProvider.validateToken("token.invalido.falso"));
        assertFalse(jwtTokenProvider.validateToken(""));
        assertFalse(jwtTokenProvider.validateToken(null));
    }

    @Test
    @DisplayName("TenantContext debe aislar rigurosamente el tenant por ThreadLocal")
    void testTenantContextThreadIsolation() throws InterruptedException {
        UUID tenantA = UUID.randomUUID();
        UUID tenantB = UUID.randomUUID();

        TenantContext.setTenantId(tenantA);
        assertEquals(tenantA, TenantContext.getTenantId());

        AtomicReference<UUID> threadTenant = new AtomicReference<>();
        Thread otherThread = new Thread(() -> {
            TenantContext.setTenantId(tenantB);
            threadTenant.set(TenantContext.getTenantId());
            TenantContext.clear();
        });

        otherThread.start();
        otherThread.join();

        assertEquals(tenantB, threadTenant.get());
        // En el hilo principal debe seguir siendo tenantA
        assertEquals(tenantA, TenantContext.getTenantId());

        TenantContext.clear();
        assertNull(TenantContext.getTenantId());
    }

    @Test
    @DisplayName("TenantFilter debe asociar el Tenant ID del UserPrincipal y limpiar al finalizar")
    void testTenantFilter_WithPrincipal() throws Exception {
        UUID tenantId = UUID.randomUUID();
        UserPrincipal principal = new UserPrincipal(
                UUID.randomUUID(), tenantId, "user@agrostock.com", "", UserRole.OWNER, "Estancia", true
        );

        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken(principal, null, principal.getAuthorities())
        );

        TenantFilter filter = new TenantFilter();
        MockHttpServletRequest request = new MockHttpServletRequest();
        MockHttpServletResponse response = new MockHttpServletResponse();
        MockFilterChain chain = new MockFilterChain();

        filter.doFilter(request, response, chain);

        // El filtro debe haber limpiado el ThreadLocal en el bloque finally
        assertNull(TenantContext.getTenantId());
    }

    @Test
    @DisplayName("TenantFilter debe ignorar encabezado X-Tenant-ID falsificado si no hay autenticación")
    void testTenantFilter_IgnoresSpoofedHeaderWithoutAuth() throws Exception {
        UUID spoofedTenantId = UUID.randomUUID();
        TenantFilter filter = new TenantFilter();
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.addHeader("X-Tenant-ID", spoofedTenantId.toString());

        MockHttpServletResponse response = new MockHttpServletResponse();
        AtomicReference<UUID> seenDuringRequest = new AtomicReference<>();
        jakarta.servlet.FilterChain chain = (req, res) -> seenDuringRequest.set(TenantContext.getTenantId());

        filter.doFilter(request, response, chain);

        assertNull(seenDuringRequest.get(), "Un header X-Tenant-ID sin autenticación nunca debe fijar TenantContext");
        assertNull(TenantContext.getTenantId());
    }

    @Test
    @DisplayName("JwtAuthenticationFilter debe cargar rol VIEWER cuando se presenta token con rol VIEWER")
    void testJwtAuthenticationFilter_LoadsViewerRoleFromToken() throws Exception {
        UUID userId = UUID.randomUUID();
        UUID tenantId = UUID.randomUUID();
        UserPrincipal viewerPrincipal = new UserPrincipal(
                userId, tenantId, "viewer@agrostock.com", "", UserRole.VIEWER, "Estancia San Pedro", true
        );
        String viewerToken = jwtTokenProvider.generateAccessToken(viewerPrincipal);

        JwtAuthenticationFilter filter = new JwtAuthenticationFilter(jwtTokenProvider, false);
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.addHeader("Authorization", "Bearer " + viewerToken);
        MockHttpServletResponse response = new MockHttpServletResponse();
        MockFilterChain chain = new MockFilterChain();

        filter.doFilter(request, response, chain);

        var auth = SecurityContextHolder.getContext().getAuthentication();
        assertNotNull(auth, "La autenticación no debe ser nula");
        assertTrue(auth.isAuthenticated());
        assertEquals("ROLE_VIEWER", auth.getAuthorities().iterator().next().getAuthority());
        
        UserPrincipal principal = (UserPrincipal) auth.getPrincipal();
        assertEquals(UserRole.VIEWER, principal.getRole());
        assertEquals(tenantId, principal.getTenantId());
    }

    @Test
    @DisplayName("JwtAuthenticationFilter en modo dev debe asignar rol VIEWER cuando se envía X-Dev-Role: VIEWER")
    void testJwtAuthenticationFilter_DevModeViewerRole() throws Exception {
        JwtAuthenticationFilter filter = new JwtAuthenticationFilter(jwtTokenProvider, true);
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.addHeader("X-Dev-Role", "VIEWER");
        MockHttpServletResponse response = new MockHttpServletResponse();
        MockFilterChain chain = new MockFilterChain();

        filter.doFilter(request, response, chain);

        var auth = SecurityContextHolder.getContext().getAuthentication();
        assertNotNull(auth, "La autenticación no debe ser nula");
        assertEquals("ROLE_VIEWER", auth.getAuthorities().iterator().next().getAuthority());

        UserPrincipal principal = (UserPrincipal) auth.getPrincipal();
        assertEquals(UserRole.VIEWER, principal.getRole());
    }

    @Test
    @DisplayName("Rol VIEWER no debe tener autoridades de OWNER o FOREMAN")
    void testViewerRoleAuthoritiesSeparation() {
        assertEquals("ROLE_VIEWER", UserRole.VIEWER.getAuthority());
        assertNotEquals(UserRole.OWNER.getAuthority(), UserRole.VIEWER.getAuthority());
        assertNotEquals(UserRole.FOREMAN.getAuthority(), UserRole.VIEWER.getAuthority());
        assertNotEquals(UserRole.VET.getAuthority(), UserRole.VIEWER.getAuthority());
    }
}
