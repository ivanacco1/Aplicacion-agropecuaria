package com.agrostock.service;

import com.agrostock.dto.HealthEventCreate;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.jdbc.datasource.SingleConnectionDataSource;
import org.springframework.web.server.ResponseStatusException;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class HealthServiceTest {

    private SingleConnectionDataSource dataSource;
    private JdbcClient jdbcClient;
    private HealthService healthService;

    @BeforeEach
    void setUp() {
        dataSource = new SingleConnectionDataSource("jdbc:sqlite::memory:", true);
        jdbcClient = JdbcClient.create(dataSource);

        jdbcClient.sql("""
            CREATE TABLE livestock_batches (
                id TEXT PRIMARY KEY,
                name TEXT NOT NULL
            )
        """).update();

        jdbcClient.sql("""
            CREATE TABLE supplies (
                id TEXT PRIMARY KEY,
                name TEXT NOT NULL,
                supply_type TEXT DEFAULT 'medicamento',
                withdrawal_days INTEGER DEFAULT 0,
                unit_of_measure TEXT NOT NULL
            )
        """).update();

        jdbcClient.sql("""
            CREATE TABLE supply_stocks (
                id TEXT PRIMARY KEY,
                warehouse_id TEXT NOT NULL,
                supply_id TEXT NOT NULL,
                current_quantity REAL DEFAULT 0.0
            )
        """).update();

        jdbcClient.sql("""
            CREATE TABLE supply_movements (
                id TEXT PRIMARY KEY,
                warehouse_id TEXT,
                supply_id TEXT,
                movement_type TEXT,
                quantity REAL,
                notes TEXT
            )
        """).update();

        jdbcClient.sql("""
            CREATE TABLE health_events (
                id TEXT PRIMARY KEY,
                batch_id TEXT NOT NULL,
                supply_id TEXT NOT NULL,
                heads_treated INTEGER NOT NULL,
                dose_per_head REAL NOT NULL,
                total_consumed REAL NOT NULL,
                application_date TEXT NOT NULL,
                withdrawal_end_date TEXT,
                operator_name TEXT,
                notes TEXT,
                created_at TEXT DEFAULT (datetime('now', 'localtime'))
            )
        """).update();

        // Seed data
        jdbcClient.sql("INSERT INTO livestock_batches (id, name) VALUES ('batch-1', 'Lote Terneros')").update();
        jdbcClient.sql("INSERT INTO supplies (id, name, withdrawal_days, unit_of_measure) VALUES ('sup-1', 'Ivermectina 1%', 35, 'ml')").update();
        jdbcClient.sql("INSERT INTO supplies (id, name, withdrawal_days, unit_of_measure) VALUES ('sup-2', 'Vacuna Antiaftosa', 0, 'dosis')").update();
        jdbcClient.sql("INSERT INTO supply_stocks (id, warehouse_id, supply_id, current_quantity) VALUES ('stock-1', 'wh-1', 'sup-1', 500.0)").update();

        healthService = new HealthService(jdbcClient);
    }

    @AfterEach
    void tearDown() {
        if (dataSource != null) {
            dataSource.destroy();
        }
    }

    @Test
    @DisplayName("Debe registrar un tratamiento calculando fecha de carencia SENASA y descontando stock")
    void testRecordTreatment_WithWithdrawalAndStockDeduction() {
        HealthEventCreate dto = new HealthEventCreate(
                "batch-1",
                "sup-1",
                20,
                5.0, // 20 cabezas * 5 ml = 100 ml total
                "wh-1",
                "Dr. Veterinario Perez",
                "Tratamiento antiparasitario de otoño"
        );

        Map<String, Object> result = healthService.recordTreatment(dto);

        assertNotNull(result);
        assertEquals("success", result.get("status"));
        assertEquals(100.0, ((Number) result.get("total_consumed")).doubleValue());
        assertEquals(35, ((Number) result.get("days_of_withdrawal")).intValue());

        LocalDate expectedEndDate = LocalDate.now().plusDays(35);
        assertEquals(expectedEndDate.toString(), result.get("withdrawal_end_date"));

        // Verificar descuento en stock (500 - 100 = 400 ml)
        Double remainingStock = jdbcClient.sql("SELECT current_quantity FROM supply_stocks WHERE id = 'stock-1'")
                .query(Double.class).single();
        assertEquals(400.0, remainingStock);

        // Verificar movimiento en supply_movements
        Double movementQty = jdbcClient.sql("SELECT quantity FROM supply_movements WHERE supply_id = 'sup-1'")
                .query(Double.class).single();
        assertEquals(-100.0, movementQty);
    }

    @Test
    @DisplayName("Debe listar eventos sanitarios identificando carencias activas y días restantes")
    void testGetAllHealthEvents() {
        HealthEventCreate dto = new HealthEventCreate(
                "batch-1",
                "sup-1",
                10,
                2.0,
                null,
                "Capataz Juan",
                "Dosis preventiva"
        );
        healthService.recordTreatment(dto);

        List<Map<String, Object>> events = healthService.getAllHealthEvents();
        assertFalse(events.isEmpty());

        Map<String, Object> event = events.get(0);
        assertEquals("Lote Terneros", event.get("batch_name"));
        assertEquals("Ivermectina 1%", event.get("supply_name"));
        assertTrue((Boolean) event.get("is_active_withdrawal"));
        assertTrue(((Number) event.get("days_left")).longValue() >= 34);
    }

    @Test
    @DisplayName("Debe fallar al registrar tratamiento con medicamento inexistente")
    void testRecordTreatment_NotFoundSupply() {
        HealthEventCreate dto = new HealthEventCreate(
                "batch-1",
                "sup-inexistente",
                10,
                2.0,
                null,
                "Operador",
                "Nota"
        );

        assertThrows(ResponseStatusException.class, () -> healthService.recordTreatment(dto));
    }

    @Test
    @DisplayName("Debe permitir registrar tratamiento escribiendo un medicamento nuevo que no existe en BD")
    void testRecordTreatment_CustomSupplyName() {
        HealthEventCreate dto = new HealthEventCreate(
                "batch-1",
                null,
                "Penicilina G 5M",
                15,
                4.0,
                "wh-1",
                "Dr. Veterinario",
                "Aplicación directa"
        );

        Map<String, Object> result = healthService.recordTreatment(dto);
        assertEquals("success", result.get("status"));
        assertEquals(60.0, ((Number) result.get("total_consumed")).doubleValue());
        assertEquals(0, ((Number) result.get("days_of_withdrawal")).intValue());

        List<Map<String, Object>> events = healthService.getAllHealthEvents();
        assertEquals(1, events.size());
        assertEquals("Penicilina G 5M", events.get(0).get("supply_name"));
    }

    @Test
    @DisplayName("Debe reutilizar medicamento existente si se escribe su nombre")
    void testRecordTreatment_ExistingSupplyByName() {
        HealthEventCreate dto = new HealthEventCreate(
                "batch-1",
                "",
                "ivermectina 1%",
                10,
                5.0,
                "wh-1",
                "Dr. Veterinario",
                "Por nombre"
        );

        Map<String, Object> result = healthService.recordTreatment(dto);
        assertEquals("success", result.get("status"));
        assertEquals(35, ((Number) result.get("days_of_withdrawal")).intValue());

        Double remainingStock = jdbcClient.sql("SELECT current_quantity FROM supply_stocks WHERE id = 'stock-1'")
                .query(Double.class).single();
        assertEquals(450.0, remainingStock);
    }
}
