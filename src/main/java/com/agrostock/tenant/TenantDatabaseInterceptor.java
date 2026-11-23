package com.agrostock.tenant;

import org.springframework.stereotype.Component;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.SQLException;
import java.util.UUID;

/**
 * Utilidad de enlace de sesión para PostgreSQL Row Level Security (RLS).
 * Ejecuta de forma parametrizada: SELECT set_config('app.current_tenant_id', ?, false)
 * y limpia la variable de sesión cuando no hay tenant activo para evitar fugas en pools HikariCP.
 */
@Component
public class TenantDatabaseInterceptor {

    /**
     * Aplica o limpia el tenant_id actual del contexto en la conexión PostgreSQL activa.
     * En SQLite es no-operativo de forma segura.
     */
    public void applyTenantToConnection(Connection connection) {
        if (connection == null) {
            return;
        }
        UUID currentTenant = TenantContext.getTenantId();

        try {
            String dbProductName = connection.getMetaData().getDatabaseProductName();
            if (dbProductName != null && dbProductName.toLowerCase().contains("postgres")) {
                if (currentTenant == null) {
                    try (PreparedStatement ps = connection.prepareStatement("RESET app.current_tenant_id")) {
                        ps.execute();
                    }
                } else {
                    try (PreparedStatement ps = connection.prepareStatement(
                            "SELECT set_config('app.current_tenant_id', ?, false)")) {
                        ps.setString(1, currentTenant.toString());
                        ps.execute();
                    }
                }
            }
        } catch (SQLException e) {
            throw new IllegalStateException("Fallo crítico configurando contexto RLS PostgreSQL para tenant " + currentTenant, e);
        }
    }
}
