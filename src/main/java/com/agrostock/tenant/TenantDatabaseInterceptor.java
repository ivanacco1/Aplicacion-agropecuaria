package com.agrostock.tenant;

import org.springframework.stereotype.Component;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.SQLException;
import java.util.UUID;

/**
 * Utilidad de enlace de sesión para PostgreSQL Row Level Security (RLS).
 * Ejecuta de forma parametrizada: SELECT set_config('app.current_tenant_id', ?, true)
 * (is_local = true) garantizando aislamiento transaccional seguro en pools HikariCP.
 */
@Component
public class TenantDatabaseInterceptor {

    /**
     * Aplica el tenant_id actual del contexto a la conexión PostgreSQL activa.
     * En SQLite es no-operativo de forma segura.
     */
    public void applyTenantToConnection(Connection connection) {
        UUID currentTenant = TenantContext.getTenantId();
        if (currentTenant == null || connection == null) {
            return;
        }

        try {
            String dbProductName = connection.getMetaData().getDatabaseProductName();
            if (dbProductName != null && dbProductName.toLowerCase().contains("postgres")) {
                try (PreparedStatement ps = connection.prepareStatement(
                        "SELECT set_config('app.current_tenant_id', ?, true)")) {
                    ps.setString(1, currentTenant.toString());
                    ps.execute();
                }
            }
        } catch (SQLException e) {
            throw new IllegalStateException("Fallo crítico configurando contexto RLS PostgreSQL para tenant " + currentTenant, e);
        }
    }
}
