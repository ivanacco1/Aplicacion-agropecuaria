package com.agrostock.service;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.jdbc.datasource.SingleConnectionDataSource;

import java.time.LocalDate;
import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class DispatchServiceTest {

    private SingleConnectionDataSource dataSource;
    private JdbcClient jdbcClient;
    private DispatchService dispatchService;

    @BeforeEach
    void setUp() {
        // SingleConnectionDataSource mantiene la conexión viva para SQLite en memoria
        dataSource = new SingleConnectionDataSource("jdbc:sqlite::memory:", true);
        jdbcClient = JdbcClient.create(dataSource);

        // Crear esquema necesario
        jdbcClient.sql("CREATE TABLE establishments (id TEXT PRIMARY KEY, name TEXT NOT NULL)").update();
        jdbcClient.sql("CREATE TABLE paddocks (id TEXT PRIMARY KEY, establishment_id TEXT, name TEXT NOT NULL, hectares REAL NOT NULL)").update();
        jdbcClient.sql("CREATE TABLE livestock_categories (id TEXT PRIMARY KEY, name TEXT NOT NULL, target_gender TEXT NOT NULL)").update();
        jdbcClient.sql("CREATE TABLE livestock_batches (id TEXT PRIMARY KEY, paddock_id TEXT, category_id TEXT, name TEXT NOT NULL, head_count INTEGER NOT NULL, average_weight_kg REAL)").update();
        jdbcClient.sql("CREATE TABLE supplies (id TEXT PRIMARY KEY, name TEXT NOT NULL, supply_type TEXT NOT NULL, unit_of_measure TEXT NOT NULL, withdrawal_days INTEGER DEFAULT 0)").update();
        jdbcClient.sql("CREATE TABLE health_events (id TEXT PRIMARY KEY, batch_id TEXT, supply_id TEXT, application_date TEXT, withdrawal_end_date TEXT, heads_treated INTEGER)").update();

        dispatchService = new DispatchService(jdbcClient);
    }

    @AfterEach
    void tearDown() {
        if (dataSource != null) {
            dataSource.destroy();
        }
    }

    @Test
    @DisplayName("Debe reportar que un lote sin tratamientos sanitarios no tiene período de carencia activo")
    void testCheckBatchWithdrawal_NoEvents() {
        String batchId = "batch-limpio";
        jdbcClient.sql("INSERT INTO livestock_batches (id, name, head_count) VALUES (?, 'Lote Limpio', 50)")
                .param(batchId).update();

        Map<String, Object> result = dispatchService.checkBatchWithdrawal(batchId);

        assertNotNull(result);
        assertEquals(false, result.get("has_active_withdrawal"));
        assertEquals(0L, ((Number) result.get("days_left")).longValue());
        assertNull(result.get("withdrawal_end_date"));
    }

    @Test
    @DisplayName("Debe alertar con período de carencia activo si el lote recibió medicación reciente")
    void testCheckBatchWithdrawal_ActiveWithdrawal() {
        String batchId = "batch-medicado";
        String supplyId = "sup-antibiotico";
        LocalDate today = LocalDate.now();
        LocalDate futureEnd = today.plusDays(7);

        jdbcClient.sql("INSERT INTO livestock_batches (id, name, head_count) VALUES (?, 'Lote Terneros', 30)")
                .param(batchId).update();
        jdbcClient.sql("INSERT INTO supplies (id, name, supply_type, unit_of_measure, withdrawal_days) VALUES (?, 'Ceftiofur 50mg', 'veterinario', 'ml', 10)")
                .param(supplyId).update();

        jdbcClient.sql("""
            INSERT INTO health_events (id, batch_id, supply_id, application_date, withdrawal_end_date, heads_treated)
            VALUES (?, ?, ?, ?, ?, 30)
        """).params(UUID.randomUUID().toString(), batchId, supplyId, today.minusDays(3).toString(), futureEnd.toString()).update();

        Map<String, Object> result = dispatchService.checkBatchWithdrawal(batchId);

        assertNotNull(result);
        assertEquals(true, result.get("has_active_withdrawal"));
        assertTrue(((Number) result.get("days_left")).longValue() > 0);
        assertEquals(futureEnd.toString(), result.get("withdrawal_end_date"));
        assertEquals("Ceftiofur 50mg", result.get("medicine_name"));
        assertTrue(((String) result.get("warning_message")).contains("ALERTA SANITARIA"));
    }
}
