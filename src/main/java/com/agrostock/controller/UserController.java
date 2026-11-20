package com.agrostock.controller;

import com.agrostock.dto.CreateUserRequest;
import com.agrostock.dto.UserSummaryDto;
import com.agrostock.security.UserPrincipal;
import com.agrostock.service.UserService;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Controlador REST para la gestión de usuarios y roles del establecimiento.
 * Restringido exclusivamente al rol OWNER.
 */
@RestController
@RequestMapping("/api/users")
@PreAuthorize("hasRole('OWNER')")
public class UserController {

    private final UserService userService;

    public UserController(UserService userService) {
        this.userService = userService;
    }

    @GetMapping
    public ResponseEntity<List<UserSummaryDto>> listUsers(@AuthenticationPrincipal UserPrincipal principal) {
        List<UserSummaryDto> users = userService.listUsersForTenant(principal.getTenantId());
        return ResponseEntity.ok(users);
    }

    @PostMapping
    public ResponseEntity<UserSummaryDto> createUser(
            @Valid @RequestBody CreateUserRequest request,
            @AuthenticationPrincipal UserPrincipal principal) {
        UserSummaryDto created = userService.createUser(principal.getTenantId(), request);
        return ResponseEntity.status(HttpStatus.CREATED).body(created);
    }

    @PatchMapping("/{id}/toggle-status")
    public ResponseEntity<Map<String, String>> toggleUserStatus(
            @PathVariable UUID id,
            @AuthenticationPrincipal UserPrincipal principal) {
        userService.toggleUserStatus(principal.getTenantId(), id, principal);
        return ResponseEntity.ok(Map.of("message", "Estado de usuario actualizado correctamente"));
    }

    @DeleteMapping("/{id}")
    public ResponseEntity<Map<String, String>> deleteUser(
            @PathVariable UUID id,
            @AuthenticationPrincipal UserPrincipal principal) {
        userService.deleteUser(principal.getTenantId(), id, principal);
        return ResponseEntity.ok(Map.of("message", "Usuario eliminado del establecimiento"));
    }
}
