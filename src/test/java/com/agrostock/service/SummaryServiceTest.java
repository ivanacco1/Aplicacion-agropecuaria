package com.agrostock.service;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.jdbc.datasource.SingleConnectionDataSource;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class SummaryServiceTest {

    private SingleConnectionDataSource dataSource;
    private JdbcClient jdbcClient;
    private SummaryService summaryService;

    @BeforeEach
    void setUp() {
        dataSource = new SingleConnectionDataSource("jdbc:sqlite::memory:", true);
        jdbcClient = JdbcClient.create(dataSource);

        jdbcClient.sql("CREATE TABLE paddocks (id TEXT PRIMARY KEY, name TEXT NOT NULL, hectares REAL NOT NULL, status TEXT, created_at TEXT)").update();
        jdbcClient.sql("CREATE TABLE livestock_categories (id TEXT PRIMARY KEY, name TEXT NOT NULL, target_gender TEXT, average_weight_kg REAL)").update();
        jdbcClient.sql("CREATE TABLE livestock_batches (id TEXT PRIMARY KEY, paddock_id TEXT, category_id TEXT, name TEXT NOT NULL, head_count INTEGER NOT NULL, average_weight_kg REAL)").update();
        jdbcClient.sql("CREATE TABLE livestock_movements (id TEXT PRIMARY KEY, batch_id TEXT, movement_type TEXT, quantity INTEGER, origin_paddock_id TEXT, destination_paddock_id TEXT, movement_date TEXT)").update();
        jdbcClient.sql("CREATE TABLE supplies (id TEXT PRIMARY KEY, name TEXT, supply_type TEXT, unit_of_measure TEXT, min_stock_alert REAL, withdrawal_days INTEGER)").update();
        jdbcClient.sql("CREATE TABLE supply_stocks (id TEXT PRIMARY KEY, warehouse_id TEXT, supply_id TEXT, current_quantity REAL)").update();
        jdbcClient.sql("CREATE TABLE health_events (id TEXT PRIMARY KEY, batch_id TEXT, supply_id TEXT, application_date TEXT, withdrawal_end_date TEXT, heads_treated INTEGER)").update();
        jdbcClient.sql("""
            CREATE TABLE individual_animals (
                id TEXT PRIMARY KEY,
                tag_number TEXT,
                name TEXT,
                batch_id TEXT,
                paddock_id TEXT,
                breed TEXT,
                weight_kg REAL DEFAULT 0.0,
                target_weight_kg REAL DEFAULT 420.0,
                slaughter_target_date TEXT,
                status TEXT DEFAULT 'activo',
                expected_calving_date TEXT,
                reproductive_status TEXT
            )
        """).update();
        jdbcClient.sql("""
            CREATE TABLE animal_events (
                id TEXT PRIMARY KEY,
                animal_id TEXT,
                event_type TEXT,
                event_date TEXT,
                weight_kg REAL,
                created_at TEXT DEFAULT (datetime('now', 'localtime'))
            )
        """).update();

        // Seed data
        jdbcClient.sql("INSERT INTO paddocks (id, name, hectares, status, created_at) VALUES ('p-1', 'Potrero El Bajo', 100.0, 'activo', '2026-01-01 10:00:00')").update();
        jdbcClient.sql("INSERT INTO paddocks (id, name, hectares, status, created_at) VALUES ('p-2', 'Lote Norte', 50.0, 'activo', '2026-01-01 10:00:00')").update();

        jdbcClient.sql("INSERT INTO livestock_categories (id, name, target_gender, average_weight_kg) VALUES ('cat-1', 'Novillos', 'macho', 400.0)").update();
        jdbcClient.sql("INSERT INTO livestock_batches (id, paddock_id, category_id, name, head_count, average_weight_kg) VALUES ('b-1', 'p-1', 'cat-1', 'Lote 1', 80, 400.0)").update();

        // Insumo con stock crítico
        jdbcClient.sql("INSERT INTO supplies (id, name, supply_type, unit_of_measure, min_stock_alert, withdrawal_days) VALUES ('s-1', 'Antiparasitario', 'medicamento', 'litros', 10.0, 30)").update();
        jdbcClient.sql("INSERT INTO supply_stocks (id, warehouse_id, supply_id, current_quantity) VALUES ('st-1', 'wh-1', 's-1', 4.0)").update();

        // Evento de sanidad activo
        LocalDate today = LocalDate.now();
        jdbcClient.sql("""
            INSERT INTO health_events (id, batch_id, supply_id, application_date, withdrawal_end_date, heads_treated)
            VALUES ('he-1', 'b-1', 's-1', ?, ?, 80)
        """).params(today.minusDays(5).toString(), today.plusDays(25).toString()).update();

        summaryService = new SummaryService(jdbcClient);
    }

    @AfterEach
    void tearDown() {
        if (dataSource != null) {
            dataSource.destroy();
        }
    }

    @Test
    @DisplayName("Debe calcular resumen general del campo con métricas agronómicas y alertas de pastoreo")
    void testCalculateSummary() {
        Map<String, Object> summary = summaryService.calculateSummary();

        assertNotNull(summary);
        assertEquals(80, ((Number) summary.get("total_heads")).intValue());
        assertEquals(2, ((Number) summary.get("total_paddocks")).longValue());
        assertEquals(150.0, ((Number) summary.get("total_hectares")).doubleValue());

        // Verificar paddocks
        @SuppressWarnings("unchecked")
        List<Map<String, Object>> paddocks = (List<Map<String, Object>>) summary.get("paddocks");
        assertEquals(2, paddocks.size());

        // Verificar insumos críticos
        @SuppressWarnings("unchecked")
        List<Map<String, Object>> criticalSupplies = (List<Map<String, Object>>) summary.get("critical_supplies");
        assertEquals(1, criticalSupplies.size());
        assertEquals("Antiparasitario", criticalSupplies.get(0).get("name"));

        // Verificar alertas de carencia sanitaria
        @SuppressWarnings("unchecked")
        List<Map<String, Object>> activeWithdrawals = (List<Map<String, Object>>) summary.get("active_withdrawals");
        assertEquals(1, activeWithdrawals.size());
        assertEquals("Lote 1", activeWithdrawals.get(0).get("batch_name"));
    }

    @Test
    @DisplayName("Debe listar todos los lotes activos y categorías distintas por potrero excluyendo lotes vacíos")
    void testCalculateSummary_MultipleCategoriesPerPaddock() {
        jdbcClient.sql("INSERT INTO livestock_categories (id, name, target_gender, average_weight_kg) VALUES ('cat-toro', 'Toros', 'macho', 600.0)").update();
        jdbcClient.sql("INSERT INTO livestock_batches (id, paddock_id, category_id, name, head_count, average_weight_kg) VALUES ('b-toro', 'p-1', 'cat-toro', 'Rodeo Toros', 10, 600.0)").update();
        jdbcClient.sql("INSERT INTO livestock_batches (id, paddock_id, category_id, name, head_count, average_weight_kg) VALUES ('b-empty', 'p-1', 'cat-toro', 'Lote Vacío', 0, 600.0)").update();

        Map<String, Object> summary = summaryService.calculateSummary();
        assertEquals(90, ((Number) summary.get("total_heads")).intValue());

        @SuppressWarnings("unchecked")
        List<Map<String, Object>> paddocks = (List<Map<String, Object>>) summary.get("paddocks");
        Map<String, Object> p1 = paddocks.stream().filter(p -> "p-1".equals(p.get("id"))).findFirst().orElseThrow();

        assertEquals("Mixto", p1.get("category_name"));

        @SuppressWarnings("unchecked")
        List<Map<String, Object>> batches = (List<Map<String, Object>>) p1.get("batches");
        assertEquals(2, batches.size());
        assertTrue(batches.stream().anyMatch(b -> "Toros".equals(b.get("category_name")) && ((Number) b.get("head_count")).intValue() == 10));
        assertTrue(batches.stream().anyMatch(b -> "Novillos".equals(b.get("category_name")) && ((Number) b.get("head_count")).intValue() == 80));

        @SuppressWarnings("unchecked")
        List<Map<String, Object>> breakdown = (List<Map<String, Object>>) p1.get("categories_breakdown");
        assertEquals(2, breakdown.size());
    }
}
