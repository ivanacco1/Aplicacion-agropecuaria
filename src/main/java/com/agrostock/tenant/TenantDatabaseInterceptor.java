package com.agrostock.tenant;

import org.springframework.stereotype.Component;

import java.sql.Connection;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.UUID;

/**
 * Utilidad de enlace de sesión para PostgreSQL Row Level Security (RLS).
 * Ejecuta 'SET LOCAL app.current_tenant_id = ...' en la conexión JDBC
 * garantizando que el motor de PostgreSQL filtre físicamente las filas por estancia.
 */
@Component
public class TenantDatabaseInterceptor {

    /**
     * Aplica el tenant_id actual del contexto a la conexión de base de datos activa.
     * En SQLite es no-operativo (ignora de forma segura el comando PostgreSQL).
     */
    public void applyTenantToConnection(Connection connection) {
        UUID currentTenant = TenantContext.getTenantId();
        if (currentTenant == null) {
            return;
        }

        try {
            String dbProductName = connection.getMetaData().getDatabaseProductName();
            if (dbProductName != null && dbProductName.toLowerCase().contains("postgres")) {
                try (Statement stmt = connection.createStatement()) {
                    stmt.execute("SET LOCAL app.current_tenant_id = '" + currentTenant + "'");
                }
            }
        } catch (SQLException e) {
            // Log de advertencia sin interrumpir flujo si la base no soporta la variable de sesión
            System.err.println("Advertencia configurando tenant de sesión PostgreSQL: " + e.getMessage());
        }
    }
}
