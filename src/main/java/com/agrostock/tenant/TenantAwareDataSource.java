package com.agrostock.tenant;

import org.springframework.jdbc.datasource.DelegatingDataSource;

import javax.sql.DataSource;
import java.sql.Connection;
import java.sql.SQLException;

/**
 * Proxy JDBC que envuelve el DataSource (HikariCP) para inyectar automáticamente
 * el contexto Multi-Tenant (PostgreSQL RLS via set_config) en cada conexión obtenida.
 */
public class TenantAwareDataSource extends DelegatingDataSource {

    private final TenantDatabaseInterceptor tenantDatabaseInterceptor;

    public TenantAwareDataSource(DataSource targetDataSource, TenantDatabaseInterceptor tenantDatabaseInterceptor) {
        super(targetDataSource);
        this.tenantDatabaseInterceptor = tenantDatabaseInterceptor;
    }

    @Override
    public Connection getConnection() throws SQLException {
        Connection connection = super.getConnection();
        tenantDatabaseInterceptor.applyTenantToConnection(connection);
        return connection;
    }

    @Override
    public Connection getConnection(String username, String password) throws SQLException {
        Connection connection = super.getConnection(username, password);
        tenantDatabaseInterceptor.applyTenantToConnection(connection);
        return connection;
    }
}
