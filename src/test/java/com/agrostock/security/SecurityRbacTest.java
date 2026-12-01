package com.agrostock.security;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.core.context.SecurityContextHolder;

import java.util.UUID;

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
    }

    @AfterEach
    void tearDown() {
        SecurityContextHolder.clearContext();
    }

    @Test
    @DisplayName("JwtTokenProvider debe generar tokens válidos con claims RBAC para cada rol")
    void testTokenGenerationAndClaimsForAllRoles() {
        UUID userId = UUID.randomUUID();

        for (UserRole role : UserRole.values()) {
            UserPrincipal principal = new UserPrincipal(
                    userId,
                    role.name().toLowerCase() + "@agrostock.com",
                    "password",
                    role,
                    true
            );
            String token = jwtTokenProvider.generateAccessToken(principal);

            assertNotNull(token);
            assertTrue(jwtTokenProvider.validateToken(token));
            assertEquals(userId, jwtTokenProvider.getUserId(token));
            assertEquals(role, jwtTokenProvider.getRole(token));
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
    @DisplayName("JwtAuthenticationFilter debe cargar rol VIEWER cuando se presenta token con rol VIEWER")
    void testJwtAuthenticationFilter_LoadsViewerRoleFromToken() throws Exception {
        UUID userId = UUID.randomUUID();
        UserPrincipal viewerPrincipal = new UserPrincipal(
                userId, "viewer@agrostock.com", "", UserRole.VIEWER, true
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
