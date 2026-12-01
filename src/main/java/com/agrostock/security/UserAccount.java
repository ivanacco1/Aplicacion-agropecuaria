package com.agrostock.security;

import java.time.LocalDateTime;
import java.util.UUID;

/**
 * Entidad de persistencia que almacena la cuenta de usuario y su rol RBAC.
 */
public record UserAccount(
    UUID id,
    String email,
    String passwordHash,
    String fullName,
    UserRole role,
    boolean active,
    LocalDateTime createdAt
) {}
