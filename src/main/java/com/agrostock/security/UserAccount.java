package com.agrostock.security;

import java.time.LocalDateTime;
import java.util.UUID;

/**
 * Entidad de persistencia que almacena la cuenta de usuario, su tenant asociado y su rol RBAC.
 */
public record UserAccount(
    UUID id,
    UUID tenantId,
    String email,
    String passwordHash,
    String fullName,
    UserRole role,
    boolean active,
    LocalDateTime createdAt
) {}
