package com.agrostock.config;

import com.zaxxer.hikari.HikariDataSource;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.jdbc.core.simple.JdbcClient;

import javax.sql.DataSource;
import java.time.LocalDate;
import java.util.Map;
import java.util.UUID;

@Configuration
public class DatabaseConfig {

    private static final Logger log = LoggerFactory.getLogger(DatabaseConfig.class);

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
    public DataSource dataSource() {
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
        if (datasourceUrl != null && datasourceUrl.toLowerCase().startsWith("jdbc:sqlite:")) {
            // Aplicar PRAGMAs en TODAS las conexiones del pool HikariCP
            hikari.setConnectionInitSql("PRAGMA foreign_keys = ON; PRAGMA busy_timeout = 5000;");
        } else if (datasourceUrl != null && datasourceUrl.toLowerCase().startsWith("jdbc:postgresql:")) {
            // Permite que PostgreSQL convierta parámetros String a UUID, DATE y TIMESTAMPTZ automáticamente
            hikari.addDataSourceProperty("stringtype", "unspecified");
        }

        return hikari;
    }

    @Bean
    public JdbcClient jdbcClient(DataSource dataSource) {
        JdbcClient client = JdbcClient.create(dataSource);
        boolean isSqlite = datasourceUrl != null && datasourceUrl.toLowerCase().startsWith("jdbc:sqlite:");

        if (!isSqlite) {
            // En PostgreSQL el esquema se gestiona vía migration-postgres.sql;
            // si la tabla de categorías está vacía, sembramos los tipos estándar por defecto.
            try {
                long catCount = client.sql("SELECT COUNT(*) FROM livestock_categories").query(Long.class).single();
                if (catCount == 0) {
                    Map.of(
                        "Vaca de Cría", "Hembra adulta en producción",
                        "Vaquillona", "Hembra joven para entore/reposición",
                        "Novillito", "Macho castrado joven en recría/invernada",
                        "Novillo", "Macho castrado adulto en terminación",
                        "Ternero", "Macho al pie o destete reciente",
                        "Ternera", "Hembra al pie o destete reciente",
                        "Toro", "Macho reproductor"
                    ).forEach((name, desc) ->
                        client.sql("INSERT INTO livestock_categories (id, name, description) VALUES (?, ?, ?) ON CONFLICT (name) DO NOTHING")
                              .params(UUID.randomUUID().toString(), name, desc).update()
                    );
                }
            } catch (Exception e) {
                log.warn("Aviso al verificar categorías iniciales en PostgreSQL: {}", e.getMessage());
            }
            return client;
        }

        try {
            client.sql("PRAGMA foreign_keys = ON;").update();
            client.sql("PRAGMA journal_mode = WAL;").query().listOfRows();

            // Tablas troncales del dominio ganadero (garantiza arranque en clon limpio sin ganaderia.db)
            client.sql("""
                CREATE TABLE IF NOT EXISTS paddocks (
                    id TEXT PRIMARY KEY,
                    name TEXT NOT NULL,
                    hectares REAL NOT NULL,
                    status TEXT DEFAULT 'en_uso',
                    forage_type TEXT DEFAULT 'campo_natural',
                    estimated_biomass_kg_dm_ha REAL DEFAULT 1800.0,
                    min_residual_kg_dm_ha REAL DEFAULT 800.0,
                    max_grazing_days INTEGER,
                    min_rest_days INTEGER,
                    last_forage_assessment_date TEXT,
                    geometry_geojson TEXT,
                    created_at TEXT DEFAULT (datetime('now', 'localtime'))
                );
            """).update();

            client.sql("""
                CREATE TABLE IF NOT EXISTS warehouses (
                    id TEXT PRIMARY KEY,
                    name TEXT NOT NULL,
                    created_at TEXT DEFAULT (datetime('now', 'localtime'))
                );
            """).update();

            client.sql("""
                CREATE TABLE IF NOT EXISTS livestock_categories (
                    id TEXT PRIMARY KEY,
                    name TEXT NOT NULL UNIQUE,
                    target_gender TEXT NOT NULL,
                    average_weight_kg REAL
                );
            """).update();

            client.sql("""
                CREATE TABLE IF NOT EXISTS livestock_batches (
                    id TEXT PRIMARY KEY,
                    paddock_id TEXT NOT NULL REFERENCES paddocks(id),
                    category_id TEXT NOT NULL REFERENCES livestock_categories(id),
                    name TEXT NOT NULL,
                    head_count INTEGER NOT NULL CHECK (head_count >= 0),
                    average_weight_kg REAL,
                    physiological_state TEXT DEFAULT 'general',
                    created_at TEXT DEFAULT (datetime('now', 'localtime')),
                    updated_at TEXT DEFAULT (datetime('now', 'localtime'))
                );
            """).update();

            client.sql("""
                CREATE TABLE IF NOT EXISTS livestock_movements (
                    id TEXT PRIMARY KEY,
                    batch_id TEXT NOT NULL REFERENCES livestock_batches(id) ON DELETE CASCADE,
                    movement_type TEXT NOT NULL,
                    quantity INTEGER NOT NULL,
                    origin_paddock_id TEXT REFERENCES paddocks(id),
                    destination_paddock_id TEXT REFERENCES paddocks(id),
                    cause_reason TEXT,
                    movement_date TEXT DEFAULT (date('now', 'localtime')),
                    notes TEXT,
                    created_at TEXT DEFAULT (datetime('now', 'localtime'))
                );
            """).update();

            client.sql("""
                CREATE TABLE IF NOT EXISTS supplies (
                    id TEXT PRIMARY KEY,
                    name TEXT NOT NULL,
                    supply_type TEXT NOT NULL,
                    unit_of_measure TEXT NOT NULL,
                    min_stock_alert REAL DEFAULT 0,
                    withdrawal_days INTEGER DEFAULT 0,
                    unit_cost REAL DEFAULT 0.0,
                    created_at TEXT DEFAULT (datetime('now', 'localtime'))
                );
            """).update();

            client.sql("""
                CREATE TABLE IF NOT EXISTS supply_stocks (
                    id TEXT PRIMARY KEY,
                    warehouse_id TEXT NOT NULL REFERENCES warehouses(id) ON DELETE CASCADE,
                    supply_id TEXT NOT NULL REFERENCES supplies(id) ON DELETE CASCADE,
                    batch_code TEXT,
                    expiration_date TEXT,
                    current_quantity REAL NOT NULL DEFAULT 0 CHECK (current_quantity >= 0),
                    updated_at TEXT DEFAULT (datetime('now', 'localtime'))
                );
            """).update();

            client.sql("""
                CREATE TABLE IF NOT EXISTS supply_movements (
                    id TEXT PRIMARY KEY,
                    warehouse_id TEXT NOT NULL REFERENCES warehouses(id),
                    supply_id TEXT NOT NULL REFERENCES supplies(id),
                    movement_type TEXT NOT NULL,
                    quantity REAL NOT NULL,
                    movement_date TEXT DEFAULT (date('now', 'localtime')),
                    reference_invoice TEXT,
                    notes TEXT,
                    created_at TEXT DEFAULT (datetime('now', 'localtime'))
                );
            """).update();

            client.sql("""
                CREATE TABLE IF NOT EXISTS health_events (
                    id TEXT PRIMARY KEY,
                    batch_id TEXT NOT NULL REFERENCES livestock_batches(id) ON DELETE CASCADE,
                    supply_id TEXT NOT NULL REFERENCES supplies(id),
                    heads_treated INTEGER NOT NULL,
                    dose_per_head REAL NOT NULL,
                    total_consumed REAL NOT NULL,
                    application_date TEXT DEFAULT (date('now', 'localtime')),
                    withdrawal_end_date TEXT,
                    operator_name TEXT,
                    notes TEXT,
                    created_at TEXT DEFAULT (datetime('now', 'localtime'))
                );
            """).update();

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
                    mother_id TEXT REFERENCES individual_animals(id) ON DELETE SET NULL,
                    father_id TEXT REFERENCES individual_animals(id) ON DELETE SET NULL,
                    pregnancy_stage TEXT,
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
                    dose REAL,
                    withdrawal_end_date TEXT,
                    warehouse_id TEXT REFERENCES warehouses(id),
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
                CREATE TABLE IF NOT EXISTS dispatch_note_animals (
                    id TEXT PRIMARY KEY,
                    dispatch_note_id TEXT NOT NULL REFERENCES dispatch_notes(id) ON DELETE CASCADE,
                    animal_id TEXT NOT NULL REFERENCES individual_animals(id),
                    tag_number TEXT NOT NULL,
                    weight_kg REAL,
                    created_at TEXT DEFAULT (datetime('now', 'localtime')),
                    UNIQUE(dispatch_note_id, animal_id)
                );
            """).update();

            client.sql("""
                CREATE TABLE IF NOT EXISTS sanitary_campaigns (
                    id TEXT PRIMARY KEY,
                    name TEXT NOT NULL,
                    campaign_type TEXT NOT NULL,
                    target_batch_id TEXT REFERENCES livestock_batches(id) ON DELETE SET NULL,
                    target_category_id TEXT REFERENCES livestock_categories(id) ON DELETE SET NULL,
                    supply_id TEXT REFERENCES supplies(id),
                    dose_per_head REAL DEFAULT 2.0,
                    scheduled_date TEXT NOT NULL,
                    recurrence_days INTEGER DEFAULT 0,
                    status TEXT NOT NULL DEFAULT 'pendiente',
                    completed_date TEXT,
                    generated_health_event_id TEXT REFERENCES health_events(id) ON DELETE SET NULL,
                    notes TEXT,
                    created_at TEXT DEFAULT (datetime('now', 'localtime'))
                );
            """).update();

            client.sql("""
                CREATE TABLE IF NOT EXISTS breeding_seasons (
                    id TEXT PRIMARY KEY,
                    name TEXT NOT NULL,
                    female_batch_id TEXT NOT NULL REFERENCES livestock_batches(id) ON DELETE CASCADE,
                    start_date TEXT NOT NULL,
                    end_date TEXT,
                    service_type TEXT DEFAULT 'servicio_natural',
                    bull_count INTEGER DEFAULT 0,
                    venereal_test_status TEXT DEFAULT 'pendiente',
                    venereal_test_date TEXT,
                    status TEXT DEFAULT 'activo',
                    notes TEXT,
                    created_at TEXT DEFAULT (datetime('now', 'localtime'))
                );
            """).update();

            client.sql("""
                CREATE TABLE IF NOT EXISTS breeding_season_bulls (
                    id TEXT PRIMARY KEY,
                    breeding_season_id TEXT NOT NULL REFERENCES breeding_seasons(id) ON DELETE CASCADE,
                    animal_id TEXT NOT NULL REFERENCES individual_animals(id) ON DELETE CASCADE,
                    tag_number TEXT NOT NULL,
                    UNIQUE(breeding_season_id, animal_id)
                );
            """).update();

            client.sql("""
                CREATE TABLE IF NOT EXISTS pregnancy_checks (
                    id TEXT PRIMARY KEY,
                    breeding_season_id TEXT REFERENCES breeding_seasons(id) ON DELETE SET NULL,
                    batch_id TEXT REFERENCES livestock_batches(id) ON DELETE CASCADE,
                    animal_id TEXT REFERENCES individual_animals(id) ON DELETE SET NULL,
                    check_date TEXT NOT NULL,
                    result TEXT NOT NULL,
                    heads_checked INTEGER DEFAULT 1,
                    operator_name TEXT,
                    notes TEXT,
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

            client.sql("""
                CREATE TABLE IF NOT EXISTS livestock_purchases (
                    id TEXT PRIMARY KEY,
                    batch_id TEXT REFERENCES livestock_batches(id) ON DELETE SET NULL,
                    category_id TEXT REFERENCES livestock_categories(id),
                    purchase_date TEXT NOT NULL,
                    supplier_name TEXT,
                    head_count INTEGER NOT NULL CHECK (head_count > 0),
                    total_weight_kg REAL NOT NULL CHECK (total_weight_kg > 0),
                    price_per_kg REAL NOT NULL CHECK (price_per_kg > 0),
                    freight_cost REAL DEFAULT 0.0,
                    commission_cost REAL DEFAULT 0.0,
                    total_cost REAL NOT NULL,
                    notes TEXT,
                    created_at TEXT DEFAULT (datetime('now', 'localtime'))
                );
            """).update();

            client.sql("""
                CREATE TABLE IF NOT EXISTS sale_settlements (
                    id TEXT PRIMARY KEY,
                    dispatch_note_id TEXT REFERENCES dispatch_notes(id) ON DELETE SET NULL,
                    batch_id TEXT REFERENCES livestock_batches(id) ON DELETE SET NULL,
                    settlement_date TEXT NOT NULL,
                    buyer_name TEXT NOT NULL,
                    head_count INTEGER NOT NULL CHECK (head_count > 0),
                    live_weight_kg REAL NOT NULL CHECK (live_weight_kg > 0),
                    carcass_weight_kg REAL,
                    dressing_pct REAL,
                    price_per_kg REAL NOT NULL CHECK (price_per_kg > 0),
                    gross_amount REAL NOT NULL,
                    commission_amount REAL DEFAULT 0.0,
                    freight_amount REAL DEFAULT 0.0,
                    tax_amount REAL DEFAULT 0.0,
                    net_amount REAL NOT NULL,
                    notes TEXT,
                    created_at TEXT DEFAULT (datetime('now', 'localtime'))
                );
            """).update();

            client.sql("""
                CREATE TABLE IF NOT EXISTS fixed_operating_costs (
                    id TEXT PRIMARY KEY,
                    cost_category TEXT NOT NULL,
                    description TEXT NOT NULL,
                    amount REAL NOT NULL CHECK (amount > 0),
                    cost_date TEXT NOT NULL,
                    period_month TEXT,
                    created_at TEXT DEFAULT (datetime('now', 'localtime'))
                );
            """).update();

            client.sql("""
                CREATE TABLE IF NOT EXISTS rainfall_records (
                    id TEXT PRIMARY KEY,
                    paddock_id TEXT REFERENCES paddocks(id) ON DELETE SET NULL,
                    record_date TEXT NOT NULL,
                    millimeters REAL NOT NULL CHECK (millimeters >= 0),
                    operator_name TEXT,
                    notes TEXT,
                    created_at TEXT DEFAULT (datetime('now', 'localtime'))
                );
            """).update();

            client.sql("""
                CREATE TABLE IF NOT EXISTS paddock_infrastructure (
                    id TEXT PRIMARY KEY,
                    paddock_id TEXT NOT NULL REFERENCES paddocks(id) ON DELETE CASCADE,
                    asset_type TEXT NOT NULL,
                    name TEXT NOT NULL,
                    condition_status TEXT NOT NULL DEFAULT 'operativo',
                    last_inspection_date TEXT,
                    reported_by TEXT,
                    notes TEXT,
                    updated_at TEXT DEFAULT (datetime('now', 'localtime'))
                );
            """).update();

            client.sql("""
                CREATE TABLE IF NOT EXISTS idempotency_keys (
                    idempotency_key TEXT NOT NULL,
                    method TEXT NOT NULL,
                    path TEXT NOT NULL,
                    status_code INTEGER NOT NULL,
                    response_body TEXT,
                    created_at TEXT DEFAULT (datetime('now', 'localtime')),
                    PRIMARY KEY (idempotency_key, method, path)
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
            try { client.sql("ALTER TABLE animal_events ADD COLUMN dose REAL").update(); } catch (Exception ignored) {}
            try { client.sql("ALTER TABLE animal_events ADD COLUMN withdrawal_end_date TEXT").update(); } catch (Exception ignored) {}
            try { client.sql("ALTER TABLE animal_events ADD COLUMN warehouse_id TEXT REFERENCES warehouses(id)").update(); } catch (Exception ignored) {}
            try { client.sql("ALTER TABLE paddocks ADD COLUMN forage_type TEXT DEFAULT 'campo_natural'").update(); } catch (Exception ignored) {}
            try { client.sql("ALTER TABLE paddocks ADD COLUMN estimated_biomass_kg_dm_ha REAL DEFAULT 1800.0").update(); } catch (Exception ignored) {}
            try { client.sql("ALTER TABLE paddocks ADD COLUMN min_residual_kg_dm_ha REAL DEFAULT 800.0").update(); } catch (Exception ignored) {}
            try { client.sql("ALTER TABLE paddocks ADD COLUMN max_grazing_days INTEGER").update(); } catch (Exception ignored) {}
            try { client.sql("ALTER TABLE paddocks ADD COLUMN min_rest_days INTEGER").update(); } catch (Exception ignored) {}
            try { client.sql("ALTER TABLE paddocks ADD COLUMN last_forage_assessment_date TEXT").update(); } catch (Exception ignored) {}
            try { client.sql("ALTER TABLE paddocks ADD COLUMN geometry_geojson TEXT").update(); } catch (Exception ignored) {}
            try { client.sql("ALTER TABLE livestock_batches ADD COLUMN physiological_state TEXT DEFAULT 'general'").update(); } catch (Exception ignored) {}
            try { client.sql("ALTER TABLE individual_animals ADD COLUMN mother_id TEXT REFERENCES individual_animals(id) ON DELETE SET NULL").update(); } catch (Exception ignored) {}
            try { client.sql("ALTER TABLE individual_animals ADD COLUMN father_id TEXT REFERENCES individual_animals(id) ON DELETE SET NULL").update(); } catch (Exception ignored) {}
            try { client.sql("ALTER TABLE individual_animals ADD COLUMN pregnancy_stage TEXT").update(); } catch (Exception ignored) {}

            // Índices para acelerar consultas frecuentes en caravanas, lotes, eventos y carencias
            String[] indexes = {
                "CREATE INDEX IF NOT EXISTS idx_batches_paddock_id ON livestock_batches(paddock_id)",
                "CREATE INDEX IF NOT EXISTS idx_batches_category_id ON livestock_batches(category_id)",
                "CREATE INDEX IF NOT EXISTS idx_animals_batch_id ON individual_animals(batch_id)",
                "CREATE INDEX IF NOT EXISTS idx_animals_category_id ON individual_animals(category_id)",
                "CREATE INDEX IF NOT EXISTS idx_animals_paddock_id ON individual_animals(paddock_id)",
                "CREATE INDEX IF NOT EXISTS idx_animals_status ON individual_animals(status)",
                "CREATE INDEX IF NOT EXISTS idx_animal_events_animal_type ON animal_events(animal_id, event_type, event_date)",
                "CREATE INDEX IF NOT EXISTS idx_health_events_batch_withdrawal ON health_events(batch_id, withdrawal_end_date)",
                "CREATE INDEX IF NOT EXISTS idx_movements_batch_date ON livestock_movements(batch_id, movement_date)"
            };
            for (String idxSql : indexes) {
                try { client.sql(idxSql).update(); } catch (Exception ignored) {}
            }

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

            // Sembrar datos operativos iniciales si la base de datos SQLite está vacía (clon limpio)
            try {
                long paddockCount = client.sql("SELECT COUNT(*) FROM paddocks").query(Long.class).single();
                if (paddockCount == 0) {
                    seedInitialLivestockData(client);
                }
            } catch (Exception ignored) {}

            // Sembrar campañas sanitarias preventivas iniciales si no hay ninguna
            try {
                long campCount = client.sql("SELECT COUNT(*) FROM sanitary_campaigns").query(Long.class).single();
                if (campCount == 0) {
                    seedDefaultSanitaryCampaigns(client);
                }
            } catch (Exception ignored) {}

        } catch (Exception e) {
            log.warn("Aviso al configurar SQLite / Esquema: {}", e.getMessage());
        }
        return client;
    }

    private void seedInitialLivestockData(JdbcClient client) {
        String p1 = UUID.randomUUID().toString();
        String p2 = UUID.randomUUID().toString();
        String p3 = UUID.randomUUID().toString();
        String p4 = UUID.randomUUID().toString();
        client.sql("INSERT INTO paddocks (id, name, hectares, status, forage_type, estimated_biomass_kg_dm_ha, min_residual_kg_dm_ha) VALUES (?, ?, ?, 'en_uso', 'campo_natural', 1900.0, 800.0)").params(p1, "Potrero El Bajo", 350.0).update();
        client.sql("INSERT INTO paddocks (id, name, hectares, status, forage_type, estimated_biomass_kg_dm_ha, min_residual_kg_dm_ha) VALUES (?, ?, ?, 'en_uso', 'pastura_consociada', 2400.0, 950.0)").params(p2, "Potrero El Molino", 220.0).update();
        client.sql("INSERT INTO paddocks (id, name, hectares, status, forage_type, estimated_biomass_kg_dm_ha, min_residual_kg_dm_ha) VALUES (?, ?, ?, 'en_uso', 'alfalfa', 2600.0, 1000.0)").params(p3, "Lote Norte", 380.0).update();
        client.sql("INSERT INTO paddocks (id, name, hectares, status, forage_type, estimated_biomass_kg_dm_ha, min_residual_kg_dm_ha) VALUES (?, ?, ?, 'en_uso', 'diferido', 1500.0, 700.0)").params(p4, "Corral de Encierre & Feedlot", 100.0).update();

        String w1 = UUID.randomUUID().toString();
        String w2 = UUID.randomUUID().toString();
        client.sql("INSERT INTO warehouses (id, name) VALUES (?, ?)").params(w1, "Galpón Principal de Insumos").update();
        client.sql("INSERT INTO warehouses (id, name) VALUES (?, ?)").params(w2, "Tinglado Forrajero & Silos").update();

        String cVaca = UUID.randomUUID().toString();
        String cVaq = UUID.randomUUID().toString();
        String cNovillito = UUID.randomUUID().toString();
        String cNovillo = UUID.randomUUID().toString();
        String cTernero = UUID.randomUUID().toString();
        String cTernera = UUID.randomUUID().toString();
        String cToro = UUID.randomUUID().toString();
        client.sql("INSERT INTO livestock_categories (id, name, target_gender, average_weight_kg) VALUES (?, 'Vaca de Cría', 'hembra', 440.0)").params(cVaca).update();
        client.sql("INSERT INTO livestock_categories (id, name, target_gender, average_weight_kg) VALUES (?, 'Vaquillona', 'hembra', 320.0)").params(cVaq).update();
        client.sql("INSERT INTO livestock_categories (id, name, target_gender, average_weight_kg) VALUES (?, 'Novillito', 'macho', 280.0)").params(cNovillito).update();
        client.sql("INSERT INTO livestock_categories (id, name, target_gender, average_weight_kg) VALUES (?, 'Novillo', 'macho', 420.0)").params(cNovillo).update();
        client.sql("INSERT INTO livestock_categories (id, name, target_gender, average_weight_kg) VALUES (?, 'Ternero', 'macho', 160.0)").params(cTernero).update();
        client.sql("INSERT INTO livestock_categories (id, name, target_gender, average_weight_kg) VALUES (?, 'Ternera', 'hembra', 150.0)").params(cTernera).update();
        client.sql("INSERT INTO livestock_categories (id, name, target_gender, average_weight_kg) VALUES (?, 'Toro', 'macho', 750.0)").params(cToro).update();

        String b1 = UUID.randomUUID().toString();
        String b2 = UUID.randomUUID().toString();
        String b3 = UUID.randomUUID().toString();
        String b4 = UUID.randomUUID().toString();
        String b5 = UUID.randomUUID().toString();
        insertSeedBatch(client, b1, p1, cVaca, "Rodeo Vacas Aberdeen Angus", 185, 450.0);
        insertSeedBatch(client, b2, p2, cToro, "Toros Reproductores Plantel", 12, 780.0);
        insertSeedBatch(client, b3, p2, cVaq, "Vaquillonas para Entore", 65, 335.0);
        insertSeedBatch(client, b4, p3, cNovillito, "Novillitos Invernada 2026", 140, 290.0);
        insertSeedBatch(client, b5, p4, cTernero, "Terneros Destetados Lote A", 90, 175.0);

        String sIver = UUID.randomUUID().toString();
        String sAntic = UUID.randomUUID().toString();
        String sOxi = UUID.randomUUID().toString();
        String sRico = UUID.randomUUID().toString();
        String sRollo = UUID.randomUUID().toString();
        String sMaiz = UUID.randomUUID().toString();
        String sMin = UUID.randomUUID().toString();
        insertSeedSupply(client, sIver, w1, "Ivermectina 1% L.A. (500 ml)", "medicamento", "frascos", 5.0, 35, 18500.0, "L-IV2401", "2027-08-30", 14.0);
        insertSeedSupply(client, sAntic, w1, "Vacuna Anticarbunclosa (50 dosis)", "vacuna", "frascos", 10.0, 21, 12000.0, "L-AC8892", "2027-04-15", 18.0);
        insertSeedSupply(client, sOxi, w1, "Oxitetraciclina L.A. 200 (250 ml)", "medicamento", "frascos", 4.0, 28, 15200.0, "L-OXI551", "2026-12-10", 3.0);
        insertSeedSupply(client, sRico, w1, "Antiparasitario Ricobendazol 10%", "medicamento", "litros", 6.0, 14, 9800.0, "L-RB90", "2027-06-20", 25.0);
        insertSeedSupply(client, sRollo, w2, "Rollo de Alfalfa Primera Calidad", "alimento", "rollos", 20.0, 0, 35000.0, "L-ROL26", null, 45.0);
        insertSeedSupply(client, sMaiz, w2, "Maíz Grano Partido a Granel", "alimento", "kg", 5000.0, 0, 195.0, "L-MZ26", null, 18500.0);
        insertSeedSupply(client, sMin, w2, "Suplemento Mineral Bovina en Bloque", "alimento", "kg", 300.0, 0, 420.0, "L-MIN04", "2028-02-01", 650.0);

        String appliedDate = LocalDate.now().minusDays(5).toString();
        String endDate = LocalDate.now().plusDays(23).toString();
        client.sql("""
            INSERT INTO health_events (id, batch_id, supply_id, heads_treated, dose_per_head, total_consumed, application_date, withdrawal_end_date, operator_name, notes)
            VALUES (?, ?, ?, 140, 5.0, 700.0, ?, ?, 'Dra. Sofía Martínez (Veterinaria)', 'Tratamiento preventivo respiratorio de entrada')
        """).params(UUID.randomUUID().toString(), b4, sOxi, appliedDate, endDate).update();
    }

    private void insertSeedBatch(JdbcClient client, String batchId, String paddockId, String categoryId, String name, int headCount, double avgWeight) {
        client.sql("INSERT INTO livestock_batches (id, paddock_id, category_id, name, head_count, average_weight_kg) VALUES (?, ?, ?, ?, ?, ?)")
              .params(batchId, paddockId, categoryId, name, headCount, avgWeight).update();
        client.sql("INSERT INTO livestock_movements (id, batch_id, movement_type, quantity, destination_paddock_id, notes) VALUES (?, ?, 'ingreso_compra', ?, ?, 'Inventario inicial del establecimiento')")
              .params(UUID.randomUUID().toString(), batchId, headCount, paddockId).update();
    }

    private void insertSeedSupply(JdbcClient client, String supplyId, String warehouseId, String name, String type, String uom,
                                  double minAlert, int withdrawalDays, double unitCost, String batchCode, String expDate, double qty) {
        client.sql("INSERT INTO supplies (id, name, supply_type, unit_of_measure, min_stock_alert, withdrawal_days, unit_cost) VALUES (?, ?, ?, ?, ?, ?, ?)")
              .params(supplyId, name, type, uom, minAlert, withdrawalDays, unitCost).update();
        client.sql("INSERT INTO supply_stocks (id, warehouse_id, supply_id, batch_code, expiration_date, current_quantity) VALUES (?, ?, ?, ?, ?, ?)")
              .params(UUID.randomUUID().toString(), warehouseId, supplyId, batchCode, expDate, qty).update();
        client.sql("INSERT INTO supply_movements (id, warehouse_id, supply_id, movement_type, quantity, reference_invoice, notes) VALUES (?, ?, ?, 'ingreso_compra', ?, 'REMITO-001', 'Ingreso inicial a galpón')")
              .params(UUID.randomUUID().toString(), warehouseId, supplyId, qty).update();
    }

    private void seedDefaultSanitaryCampaigns(JdbcClient client) {
        try {
            String batchId = client.sql("SELECT id FROM livestock_batches WHERE head_count > 0 ORDER BY head_count DESC LIMIT 1")
                    .query(String.class).optional().orElse(null);
            String supplyVacId = client.sql("SELECT id FROM supplies WHERE supply_type = 'vacuna' LIMIT 1")
                    .query(String.class).optional().orElse(null);
            String supplyParaId = client.sql("SELECT id FROM supplies WHERE name LIKE '%Ivermectina%' OR name LIKE '%Ricobendazol%' LIMIT 1")
                    .query(String.class).optional().orElse(null);

            if (batchId == null) return;

            LocalDate today = LocalDate.now();
            client.sql("""
                INSERT INTO sanitary_campaigns (id, name, campaign_type, target_batch_id, supply_id, dose_per_head, scheduled_date, recurrence_days, status, notes)
                VALUES (?, ?, 'aftosa', ?, ?, 2.0, ?, 180, 'pendiente', 'Campaña obligatoria SENASA — 2da dosis anual')
            """).params(UUID.randomUUID().toString(), "Vacunación Antiaftosa Obligatoria", batchId, supplyVacId, today.plusDays(7).toString()).update();

            client.sql("""
                INSERT INTO sanitary_campaigns (id, name, campaign_type, target_batch_id, supply_id, dose_per_head, scheduled_date, recurrence_days, status, notes)
                VALUES (?, ?, 'carbunclo', ?, ?, 2.0, ?, 365, 'pendiente', 'Refuerzo anual de Carbunclo Bacteridiano')
            """).params(UUID.randomUUID().toString(), "Carbunclo Bacteridiano Anual", batchId, supplyVacId, today.minusDays(2).toString()).update();

            client.sql("""
                INSERT INTO sanitary_campaigns (id, name, campaign_type, target_batch_id, supply_id, dose_per_head, scheduled_date, recurrence_days, status, notes)
                VALUES (?, ?, 'desparasitacion', ?, ?, 5.0, ?, 90, 'pendiente', 'Control antiparasitario estratégico de rodeo')
            """).params(UUID.randomUUID().toString(), "Desparasitación Estratégica", batchId, supplyParaId, today.plusDays(25).toString()).update();
        } catch (Exception ignored) {}
    }
}
