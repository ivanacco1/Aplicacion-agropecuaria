package com.agrostock.tenant;

import java.util.UUID;

/**
 * Almacén ThreadLocal para el Tenant ID del contexto de ejecución actual.
 * Garantiza que cada petición web conozca a qué estancia pertenece.
 */
public final class TenantContext {

    private static final ThreadLocal<UUID> CURRENT_TENANT = new ThreadLocal<>();

    private TenantContext() {}

    public static void setTenantId(UUID tenantId) {
        CURRENT_TENANT.set(tenantId);
    }

    public static UUID getTenantId() {
        return CURRENT_TENANT.get();
    }

    public static String getTenantIdString() {
        UUID id = CURRENT_TENANT.get();
        return id != null ? id.toString() : null;
    }

    public static void clear() {
        CURRENT_TENANT.remove();
    }
}
