package com.agrostock.config;

import com.agrostock.tenant.TenantAwareDataSource;
import com.agrostock.tenant.TenantDatabaseInterceptor;
import com.zaxxer.hikari.HikariDataSource;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.jdbc.core.simple.JdbcClient;

import javax.sql.DataSource;
import java.util.Map;

@Configuration
public class DatabaseConfig {

    @Value("${spring.datasource.url:jdbc:sqlite:ganaderia.db}")
    private String datasourceUrl;

    @Value("${spring.datasource.driver-class-name:org.sqlite.JDBC}")
    private String driverClassName;

    @Value("${spring.datasource.username:}")
    private String datasourceUsername;

    @Value("${spring.datasource.password:}")
    private String datasourcePassword;

    @Value("${spring.datasource.hikari.maximum-pool-size:5}")
    private int maxPoolSize;

    @Bean
    public DataSource dataSource(TenantDatabaseInterceptor tenantDatabaseInterceptor) {
        HikariDataSource hikari = new HikariDataSource();
        hikari.setDriverClassName(driverClassName);
        hikari.setJdbcUrl(datasourceUrl);
        if (datasourceUsername != null && !datasourceUsername.isBlank()) {
            hikari.setUsername(datasourceUsername);
        }
        if (datasourcePassword != null && !datasourcePassword.isBlank()) {
            hikari.setPassword(datasourcePassword);
        }
        hikari.setMaximumPoolSize(maxPoolSize);

        // Proxy Multi-Tenant: aplica set_config('app.current_tenant_id', ?, true) en PostgreSQL
        return new TenantAwareDataSource(hikari, tenantDatabaseInterceptor);
    }

    @Bean
    public JdbcClient jdbcClient(DataSource dataSource) {
        JdbcClient client = JdbcClient.create(dataSource);
        boolean isSqlite = datasourceUrl != null && datasourceUrl.toLowerCase().startsWith("jdbc:sqlite:");

        if (!isSqlite) {
            // En producción PostgreSQL el esquema y políticas RLS se gestionan vía migration-postgres.sql / migraciones
            return client;
        }

        try {
            client.sql("PRAGMA foreign_keys = ON;").update();
            client.sql("PRAGMA journal_mode = WAL;").query().listOfRows();

            client.sql("""
                CREATE TABLE IF NOT EXISTS individual_animals (
                    id TEXT PRIMARY KEY,
                    tag_number TEXT UNIQUE NOT NULL,
                    batch_id TEXT REFERENCES livestock_batches(id) ON DELETE SET NULL,
                    category_id TEXT REFERENCES livestock_categories(id),
                    paddock_id TEXT REFERENCES paddocks(id),
                    name TEXT,
                    breed TEXT NOT NULL,
                    gender TEXT NOT NULL,
                    birth_date TEXT,
                    weight_kg REAL DEFAULT 0.0,
                    status TEXT DEFAULT 'activo',
                    rfid_chip TEXT,
                    notes TEXT,
                    reproductive_status TEXT DEFAULT 'normal',
                    insemination_date TEXT,
                    expected_calving_date TEXT,
                    slaughter_target_date TEXT,
                    target_weight_kg REAL DEFAULT 420.0,
                    created_at TEXT DEFAULT (datetime('now', 'localtime')),
                    updated_at TEXT DEFAULT (datetime('now', 'localtime'))
                );
            """).update();

            client.sql("""
                CREATE TABLE IF NOT EXISTS animal_events (
                    id TEXT PRIMARY KEY,
                    animal_id TEXT NOT NULL REFERENCES individual_animals(id) ON DELETE CASCADE,
                    event_type TEXT NOT NULL,
                    event_date TEXT DEFAULT (date('now', 'localtime')),
                    weight_kg REAL,
                    supply_id TEXT REFERENCES supplies(id),
                    operator_name TEXT,
                    description TEXT,
                    created_at TEXT DEFAULT (datetime('now', 'localtime'))
                );
            """).update();

            client.sql("""
                CREATE TABLE IF NOT EXISTS dispatch_notes (
                    id TEXT PRIMARY KEY,
                    dispatch_number TEXT UNIQUE NOT NULL,
                    destination_type TEXT NOT NULL,
                    destination_name TEXT NOT NULL,
                    destination_locality TEXT,
                    transport_name TEXT,
                    driver_name TEXT NOT NULL,
                    driver_dni TEXT,
                    truck_plate TEXT NOT NULL,
                    batch_id TEXT REFERENCES livestock_batches(id),
                    category_id TEXT REFERENCES livestock_categories(id),
                    origin_paddock_id TEXT REFERENCES paddocks(id),
                    head_count INTEGER NOT NULL,
                    average_weight_kg REAL,
                    total_weight_kg REAL,
                    has_active_withdrawal INTEGER DEFAULT 0,
                    withdrawal_warning_text TEXT,
                    operator_name TEXT,
                    notes TEXT,
                    external_dte_number TEXT,
                    dispatch_date TEXT DEFAULT (datetime('now', 'localtime')),
                    created_at TEXT DEFAULT (datetime('now', 'localtime'))
                );
            """).update();

            client.sql("""
                CREATE TABLE IF NOT EXISTS market_prices (
                    category_name TEXT PRIMARY KEY,
                    price_per_kg REAL NOT NULL,
                    updated_at TEXT DEFAULT (datetime('now', 'localtime'))
                );
            """).update();

            client.sql("""
                CREATE TABLE IF NOT EXISTS batch_expenses (
                    id TEXT PRIMARY KEY,
                    batch_id TEXT NOT NULL REFERENCES livestock_batches(id) ON DELETE CASCADE,
                    expense_type TEXT NOT NULL,
                    description TEXT NOT NULL,
                    amount REAL NOT NULL,
                    expense_date TEXT DEFAULT (date('now', 'localtime')),
                    created_at TEXT DEFAULT (datetime('now', 'localtime'))
                );
            """).update();

            // Migraciones incrementales de columnas si faltan en SQLite local
            try { client.sql("ALTER TABLE individual_animals ADD COLUMN reproductive_status TEXT DEFAULT 'normal'").update(); } catch (Exception ignored) {}
            try { client.sql("ALTER TABLE individual_animals ADD COLUMN insemination_date TEXT").update(); } catch (Exception ignored) {}
            try { client.sql("ALTER TABLE individual_animals ADD COLUMN expected_calving_date TEXT").update(); } catch (Exception ignored) {}
            try { client.sql("ALTER TABLE individual_animals ADD COLUMN slaughter_target_date TEXT").update(); } catch (Exception ignored) {}
            try { client.sql("ALTER TABLE individual_animals ADD COLUMN target_weight_kg REAL DEFAULT 420.0").update(); } catch (Exception ignored) {}
            try { client.sql("ALTER TABLE supplies ADD COLUMN unit_cost REAL DEFAULT 0.0").update(); } catch (Exception ignored) {}
            try { client.sql("ALTER TABLE dispatch_notes ADD COLUMN external_dte_number TEXT").update(); } catch (Exception ignored) {}

            // Pre-poblar precios de referencia de mercado (Cañuelas / Liniers) si no existen
            try {
                long priceCount = client.sql("SELECT COUNT(*) FROM market_prices").query(Long.class).single();
                if (priceCount == 0) {
                    Map<String, Double> defaultPrices = Map.of(
                        "Ternero", 2450.0,
                        "Ternera", 2350.0,
                        "Novillito", 2200.0,
                        "Novillo", 2100.0,
                        "Vaquillona", 2050.0,
                        "Vaca de Cría", 1450.0,
                        "Toro", 1600.0
                    );
                    defaultPrices.forEach((cat, pr) -> {
                        client.sql("INSERT OR IGNORE INTO market_prices (category_name, price_per_kg) VALUES (?, ?)")
                              .params(cat, pr).update();
                    });
                }
            } catch (Exception ignored) {}

            // Asignar costos unitarios referenciales a insumos si están en 0
            try {
                client.sql("UPDATE supplies SET unit_cost = 18500.0 WHERE name LIKE '%Ivermectina%' AND (unit_cost IS NULL OR unit_cost = 0)").update();
                client.sql("UPDATE supplies SET unit_cost = 12000.0 WHERE name LIKE '%Anticarbunclosa%' AND (unit_cost IS NULL OR unit_cost = 0)").update();
                client.sql("UPDATE supplies SET unit_cost = 15200.0 WHERE name LIKE '%Oxitetraciclina%' AND (unit_cost IS NULL OR unit_cost = 0)").update();
                client.sql("UPDATE supplies SET unit_cost = 9800.0 WHERE name LIKE '%Ricobendazol%' AND (unit_cost IS NULL OR unit_cost = 0)").update();
                client.sql("UPDATE supplies SET unit_cost = 35000.0 WHERE name LIKE '%Rollo%' AND (unit_cost IS NULL OR unit_cost = 0)").update();
                client.sql("UPDATE supplies SET unit_cost = 195.0 WHERE name LIKE '%Maíz%' AND (unit_cost IS NULL OR unit_cost = 0)").update();
                client.sql("UPDATE supplies SET unit_cost = 420.0 WHERE name LIKE '%Mineral%' AND (unit_cost IS NULL OR unit_cost = 0)").update();
            } catch (Exception ignored) {}

        } catch (Exception e) {
            System.err.println("Aviso al configurar SQLite / Esquema: " + e.getMessage());
        }
        return client;
    }
}
