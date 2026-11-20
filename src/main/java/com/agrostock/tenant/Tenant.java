package com.agrostock.tenant;

import java.time.LocalDateTime;
import java.util.UUID;

/**
 * Modelo de Tenant que representa un establecimiento ganadero o empresa agropecuaria independiente.
 */
public record Tenant(
    UUID id,
    String name,
    String taxId,
    String renspa,
    String planTier,
    boolean active,
    LocalDateTime createdAt
) {}
