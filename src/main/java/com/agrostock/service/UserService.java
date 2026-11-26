package com.agrostock.service;

import com.agrostock.dto.CreateUserRequest;
import com.agrostock.dto.UserSummaryDto;
import com.agrostock.security.UserPrincipal;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;
import java.util.UUID;

/**
 * Servicio para gestión administrativa de usuarios y colaboradores por establecimiento (Multi-Tenant).
 * Restringido a usuarios con rol OWNER.
 */
@Service
public class UserService {

    private final JdbcClient jdbcClient;
    private final PasswordEncoder passwordEncoder;

    public UserService(JdbcClient jdbcClient, PasswordEncoder passwordEncoder) {
        this.jdbcClient = jdbcClient;
        this.passwordEncoder = passwordEncoder;
    }

    public List<UserSummaryDto> listUsersForTenant(UUID tenantId) {
        return jdbcClient.sql("""
                SELECT id, email, full_name, role, active, created_at
                FROM users
                WHERE tenant_id = ?
                ORDER BY created_at DESC
            """)
            .params(tenantId.toString())
            .query((rs, rowNum) -> new UserSummaryDto(
                rs.getString("id"),
                rs.getString("email"),
                rs.getString("full_name"),
                rs.getString("role"),
                rs.getInt("active") == 1,
                rs.getString("created_at")
            ))
            .list();
    }

    @Transactional
    public UserSummaryDto createUser(UUID tenantId, CreateUserRequest request) {
        String cleanEmail = request.email().trim().toLowerCase();
        com.agrostock.security.PasswordPolicy.validate(request.password(), cleanEmail);

        // Validar si el email ya existe en el sistema
        long count = jdbcClient.sql("SELECT COUNT(*) FROM users WHERE LOWER(email) = LOWER(?)")
            .params(cleanEmail)
            .query(Long.class)
            .single();

        if (count > 0) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Ya existe una cuenta registrada con el correo: " + cleanEmail);
        }

        UUID newUserId = UUID.randomUUID();
        String passwordHash = passwordEncoder.encode(request.password());

        jdbcClient.sql("""
                INSERT INTO users (id, tenant_id, email, password_hash, full_name, role, active)
                VALUES (?, ?, ?, ?, ?, ?, 1)
            """)
            .params(
                newUserId.toString(),
                tenantId.toString(),
                cleanEmail,
                passwordHash,
                request.fullName().trim(),
                request.role().name()
            )
            .update();

        return new UserSummaryDto(
            newUserId.toString(),
            cleanEmail,
            request.fullName().trim(),
            request.role().name(),
            true,
            "Recién creado"
        );
    }

    @Transactional
    public void toggleUserStatus(UUID tenantId, UUID targetUserId, UserPrincipal currentPrincipal) {
        if (targetUserId.equals(currentPrincipal.getUserId())) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Por seguridad no puedes desactivar tu propia cuenta activa de Dueño.");
        }

        int updated = jdbcClient.sql("""
                UPDATE users
                SET active = CASE WHEN active = 1 THEN 0 ELSE 1 END
                WHERE id = ? AND tenant_id = ?
            """)
            .params(targetUserId.toString(), tenantId.toString())
            .update();

        if (updated == 0) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Usuario no encontrado en este establecimiento.");
        }

        // Si la cuenta quedó inactiva, revocar sus refresh tokens activos
        Integer isActive = jdbcClient.sql("SELECT active FROM users WHERE id = ? AND tenant_id = ?")
            .params(targetUserId.toString(), tenantId.toString())
            .query(Integer.class)
            .optional()
            .orElse(0);
        if (isActive == 0) {
            jdbcClient.sql("UPDATE refresh_tokens SET revoked = 1 WHERE user_id = ?")
                .params(targetUserId.toString())
                .update();
        }
    }

    @Transactional
    public void deleteUser(UUID tenantId, UUID targetUserId, UserPrincipal currentPrincipal) {
        if (targetUserId.equals(currentPrincipal.getUserId())) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Por seguridad no puedes eliminar tu propia cuenta activa de Dueño.");
        }

        // Eliminar tokens de refresco asociados primero
        jdbcClient.sql("DELETE FROM refresh_tokens WHERE user_id = ?")
            .params(targetUserId.toString())
            .update();

        int deleted = jdbcClient.sql("DELETE FROM users WHERE id = ? AND tenant_id = ?")
            .params(targetUserId.toString(), tenantId.toString())
            .update();

        if (deleted == 0) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Usuario no encontrado en este establecimiento.");
        }
    }
}
