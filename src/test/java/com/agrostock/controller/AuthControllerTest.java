package com.agrostock.controller;

import com.agrostock.dto.AuthResponse;
import com.agrostock.dto.LoginRequest;
import com.agrostock.dto.RegisterTenantRequest;
import com.agrostock.dto.UserDto;
import com.agrostock.security.UserPrincipal;
import com.agrostock.security.UserRole;
import com.agrostock.service.AuthService;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.MediaType;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.method.annotation.AuthenticationPrincipalArgumentResolver;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.util.UUID;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@ExtendWith(MockitoExtension.class)
class AuthControllerTest {

    private MockMvc mockMvc;
    private ObjectMapper objectMapper;

    @Mock
    private AuthService authService;

    @InjectMocks
    private AuthController authController;

    @BeforeEach
    void setUp() {
        mockMvc = MockMvcBuilders.standaloneSetup(authController)
                .setCustomArgumentResolvers(new AuthenticationPrincipalArgumentResolver())
                .build();
        objectMapper = new ObjectMapper();
        SecurityContextHolder.clearContext();
    }

    @Test
    @DisplayName("POST /api/auth/login debe retornar 200 y tokens de autenticación")
    void testLoginSuccess() throws Exception {
        LoginRequest req = new LoginRequest("owner@agrostock.com", "password123");
        AuthResponse resp = new AuthResponse(
                "mock-access-token-jwt",
                900L,
                UUID.randomUUID().toString(),
                UUID.randomUUID().toString(),
                "owner@agrostock.com",
                "OWNER",
                "Establecimiento Don Pedro"
        );

        when(authService.login(any(), any())).thenReturn(resp);

        mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(req)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.accessToken").value("mock-access-token-jwt"))
                .andExpect(jsonPath("$.role").value("OWNER"))
                .andExpect(jsonPath("$.email").value("owner@agrostock.com"));
    }

    @Test
    @DisplayName("POST /api/auth/refresh debe retornar 200 y nuevo access token")
    void testRefreshSuccess() throws Exception {
        AuthResponse resp = new AuthResponse(
                "new-access-token",
                900L,
                UUID.randomUUID().toString(),
                UUID.randomUUID().toString(),
                "owner@agrostock.com",
                "OWNER",
                "Establecimiento Don Pedro"
        );

        when(authService.refreshToken(any(), any())).thenReturn(resp);

        mockMvc.perform(post("/api/auth/refresh")
                        .contentType(MediaType.APPLICATION_JSON))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.accessToken").value("new-access-token"));
    }

    @Test
    @DisplayName("POST /api/auth/logout debe retornar 200 con mensaje de éxito")
    void testLogoutSuccess() throws Exception {
        mockMvc.perform(post("/api/auth/logout"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.message").value("Sesión finalizada exitosamente"));
    }

    @Test
    @DisplayName("POST /api/auth/register-establishment debe registrar tenant y retornar 201 Created")
    void testRegisterEstablishment() throws Exception {
        RegisterTenantRequest req = new RegisterTenantRequest(
                "Estancia El Ombú",
                "carlos@elombu.com",
                "SuperPassword2026!",
                "Carlos Sanchez",
                "01.023.0.00123/00"
        );

        AuthResponse resp = new AuthResponse(
                "token-nuevo-tenant",
                900L,
                UUID.randomUUID().toString(),
                UUID.randomUUID().toString(),
                "carlos@elombu.com",
                "OWNER",
                "Estancia El Ombú"
        );

        when(authService.registerEstablishment(any(), any())).thenReturn(resp);

        mockMvc.perform(post("/api/auth/register-establishment")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(req)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.establishmentName").value("Estancia El Ombú"))
                .andExpect(jsonPath("$.role").value("OWNER"));
    }

    @Test
    @DisplayName("GET /api/auth/me sin autenticación debe retornar 401 Unauthorized")
    void testGetCurrentUser_Unauthenticated() throws Exception {
        mockMvc.perform(get("/api/auth/me"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    @DisplayName("GET /api/auth/me autenticado debe retornar datos del usuario actual")
    void testGetCurrentUser_Authenticated() throws Exception {
        UUID uId = UUID.randomUUID();
        UUID tId = UUID.randomUUID();
        UserPrincipal principal = new UserPrincipal(
                uId, tId, "vet@agrostock.com", "", UserRole.VET, "Estancia El Ombú", true
        );
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken(principal, null, principal.getAuthorities())
        );

        UserDto userDto = new UserDto(
                uId.toString(), tId.toString(), "vet@agrostock.com", "Dr. Sanitario", "VET", "Estancia El Ombú", true
        );
        when(authService.getCurrentUser(any())).thenReturn(userDto);

        mockMvc.perform(get("/api/auth/me"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.email").value("vet@agrostock.com"))
                .andExpect(jsonPath("$.role").value("VET"));
    }
}
