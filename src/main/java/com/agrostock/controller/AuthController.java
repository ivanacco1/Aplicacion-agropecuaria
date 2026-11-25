package com.agrostock.controller;

import com.agrostock.dto.AuthResponse;
import com.agrostock.dto.LoginRequest;
import com.agrostock.dto.RegisterTenantRequest;
import com.agrostock.dto.UserDto;
import com.agrostock.security.UserPrincipal;
import com.agrostock.service.AuthService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.util.Map;

/**
 * Controlador REST para Autenticación JWT, Gestión de Sesiones y Aprovisionamiento Multi-Tenant.
 */
@RestController
@RequestMapping("/api/auth")
public class AuthController {

    private final AuthService authService;

    @Value("${security.quick-login-enabled:false}")
    private boolean quickLoginEnabled;

    @Value("${security.allow-public-registration:false}")
    private boolean allowPublicRegistration;

    public AuthController(AuthService authService) {
        this.authService = authService;
    }

    @GetMapping("/client-config")
    public ResponseEntity<Map<String, Boolean>> getClientConfig() {
        return ResponseEntity.ok(Map.of(
                "quickLoginEnabled", quickLoginEnabled,
                "allowPublicRegistration", allowPublicRegistration
        ));
    }

    @PostMapping("/login")
    public ResponseEntity<AuthResponse> login(@Valid @RequestBody LoginRequest request, HttpServletResponse response) {
        AuthResponse authResponse = authService.login(request, response);
        return ResponseEntity.ok(authResponse);
    }

    @PostMapping("/refresh")
    public ResponseEntity<AuthResponse> refresh(HttpServletRequest request, HttpServletResponse response) {
        AuthResponse authResponse = authService.refreshToken(request, response);
        return ResponseEntity.ok(authResponse);
    }

    @PostMapping("/logout")
    public ResponseEntity<Map<String, String>> logout(HttpServletRequest request, HttpServletResponse response) {
        authService.logout(request, response);
        return ResponseEntity.ok(Map.of("message", "Sesión finalizada exitosamente"));
    }

    @PostMapping("/register-establishment")
    public ResponseEntity<AuthResponse> registerEstablishment(@Valid @RequestBody RegisterTenantRequest request,
                                                              HttpServletResponse response) {
        AuthResponse authResponse = authService.registerEstablishment(request, response);
        return ResponseEntity.status(HttpStatus.CREATED).body(authResponse);
    }

    @GetMapping("/me")
    public ResponseEntity<UserDto> getCurrentUser(@AuthenticationPrincipal UserPrincipal principal) {
        if (principal == null) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).build();
        }
        return ResponseEntity.ok(authService.getCurrentUser(principal));
    }
}
