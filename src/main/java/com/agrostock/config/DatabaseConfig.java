package com.agrostock.config;

import com.zaxxer.hikari.HikariDataSource;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.jdbc.core.simple.JdbcClient;

import javax.sql.DataSource;

@Configuration
public class DatabaseConfig {

    @Bean
    public DataSource dataSource() {
        HikariDataSource ds = new HikariDataSource();
        ds.setDriverClassName("org.sqlite.JDBC");
        ds.setJdbcUrl("jdbc:sqlite:ganaderia.db");
        ds.setMaximumPoolSize(5);
        return ds;
    }

    @Bean
    public JdbcClient jdbcClient(DataSource dataSource) {
        JdbcClient client = JdbcClient.create(dataSource);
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
                    dispatch_date TEXT DEFAULT (datetime('now', 'localtime')),
                    created_at TEXT DEFAULT (datetime('now', 'localtime'))
                );
            """).update();

            // Migraciones de columnas adicionales si faltan
            try { client.sql("ALTER TABLE individual_animals ADD COLUMN reproductive_status TEXT DEFAULT 'normal'").update(); } catch (Exception ignored) {}
            try { client.sql("ALTER TABLE individual_animals ADD COLUMN insemination_date TEXT").update(); } catch (Exception ignored) {}
            try { client.sql("ALTER TABLE individual_animals ADD COLUMN expected_calving_date TEXT").update(); } catch (Exception ignored) {}
            try { client.sql("ALTER TABLE individual_animals ADD COLUMN slaughter_target_date TEXT").update(); } catch (Exception ignored) {}
            try { client.sql("ALTER TABLE individual_animals ADD COLUMN target_weight_kg REAL DEFAULT 420.0").update(); } catch (Exception ignored) {}

        } catch (Exception e) {
            System.err.println("Aviso al configurar SQLite / Esquema: " + e.getMessage());
        }
        return client;
    }
}
