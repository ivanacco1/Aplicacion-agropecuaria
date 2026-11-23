package com.agrostock.tenant;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import javax.sql.DataSource;
import java.sql.Connection;
import java.sql.DatabaseMetaData;
import java.sql.PreparedStatement;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.*;

class TenantIsolationTest {

    @AfterEach
    void tearDown() {
        TenantContext.clear();
    }

    @Test
    @DisplayName("TenantAwareDataSource debe inyectar set_config RLS parametrizado en conexiones PostgreSQL")
    void testTenantAwareDataSource_AppliesPostgresRlsConfig() throws Exception {
        UUID tenantId = UUID.randomUUID();
        TenantContext.setTenantId(tenantId);

        DataSource delegate = mock(DataSource.class);
        Connection conn = mock(Connection.class);
        DatabaseMetaData meta = mock(DatabaseMetaData.class);
        PreparedStatement ps = mock(PreparedStatement.class);

        when(delegate.getConnection()).thenReturn(conn);
        when(conn.getMetaData()).thenReturn(meta);
        when(meta.getDatabaseProductName()).thenReturn("PostgreSQL");
        when(conn.prepareStatement("SELECT set_config('app.current_tenant_id', ?, false)")).thenReturn(ps);

        TenantDatabaseInterceptor interceptor = new TenantDatabaseInterceptor();
        TenantAwareDataSource awareDataSource = new TenantAwareDataSource(delegate, interceptor);

        Connection returned = awareDataSource.getConnection();
        assertSame(conn, returned);

        verify(ps).setString(1, tenantId.toString());
        verify(ps).execute();
        verify(ps).close();
    }

    @Test
    @DisplayName("TenantAwareDataSource debe omitir set_config de forma segura en conexiones SQLite")
    void testTenantAwareDataSource_SkipsOnSqlite() throws Exception {
        TenantContext.setTenantId(UUID.randomUUID());

        DataSource delegate = mock(DataSource.class);
        Connection conn = mock(Connection.class);
        DatabaseMetaData meta = mock(DatabaseMetaData.class);

        when(delegate.getConnection()).thenReturn(conn);
        when(conn.getMetaData()).thenReturn(meta);
        when(meta.getDatabaseProductName()).thenReturn("SQLite");

        TenantAwareDataSource awareDataSource = new TenantAwareDataSource(delegate, new TenantDatabaseInterceptor());
        awareDataSource.getConnection();

        verify(conn, never()).prepareStatement(anyString());
    }

    @Test
    @DisplayName("TenantAwareDataSource debe limpiar app.current_tenant_id en PostgreSQL cuando TenantContext es null")
    void testTenantAwareDataSource_ResetsWhenTenantNull() throws Exception {
        TenantContext.clear();

        DataSource delegate = mock(DataSource.class);
        Connection conn = mock(Connection.class);
        DatabaseMetaData meta = mock(DatabaseMetaData.class);
        PreparedStatement ps = mock(PreparedStatement.class);

        when(delegate.getConnection()).thenReturn(conn);
        when(conn.getMetaData()).thenReturn(meta);
        when(meta.getDatabaseProductName()).thenReturn("PostgreSQL");
        when(conn.prepareStatement("RESET app.current_tenant_id")).thenReturn(ps);

        TenantAwareDataSource awareDataSource = new TenantAwareDataSource(delegate, new TenantDatabaseInterceptor());
        awareDataSource.getConnection();

        verify(ps).execute();
        verify(ps).close();
    }
}
