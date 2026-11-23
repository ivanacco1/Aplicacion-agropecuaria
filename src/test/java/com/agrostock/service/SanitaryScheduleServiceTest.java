package com.agrostock.service;

import com.agrostock.dto.SanitaryCampaignCompleteRequest;
import com.agrostock.dto.SanitaryCampaignCreate;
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

class SanitaryScheduleServiceTest {

    private SingleConnectionDataSource dataSource;
    private JdbcClient jdbcClient;
    private SanitaryScheduleService scheduleService;

    @BeforeEach
    void setUp() {
        dataSource = new SingleConnectionDataSource("jdbc:sqlite::memory:", true);
        jdbcClient = JdbcClient.create(dataSource);

        jdbcClient.sql("CREATE TABLE livestock_categories (id TEXT PRIMARY KEY, name TEXT NOT NULL, target_gender TEXT NOT NULL)").update();
        jdbcClient.sql("CREATE TABLE livestock_batches (id TEXT PRIMARY KEY, paddock_id TEXT, category_id TEXT, name TEXT NOT NULL, head_count INTEGER NOT NULL)").update();
        jdbcClient.sql("CREATE TABLE warehouses (id TEXT PRIMARY KEY, name TEXT NOT NULL)").update();
        jdbcClient.sql("CREATE TABLE supplies (id TEXT PRIMARY KEY, name TEXT NOT NULL, supply_type TEXT NOT NULL, unit_of_measure TEXT NOT NULL, withdrawal_days INTEGER DEFAULT 0)").update();
        jdbcClient.sql("CREATE TABLE supply_stocks (id TEXT PRIMARY KEY, warehouse_id TEXT NOT NULL, supply_id TEXT NOT NULL, current_quantity REAL NOT NULL)").update();
        jdbcClient.sql("CREATE TABLE supply_movements (id TEXT PRIMARY KEY, warehouse_id TEXT NOT NULL, supply_id TEXT NOT NULL, movement_type TEXT NOT NULL, quantity REAL NOT NULL, notes TEXT)").update();
        jdbcClient.sql("""
            CREATE TABLE health_events (
                id TEXT PRIMARY KEY, batch_id TEXT NOT NULL, supply_id TEXT NOT NULL,
                heads_treated INTEGER NOT NULL, dose_per_head REAL NOT NULL, total_consumed REAL NOT NULL,
                application_date TEXT DEFAULT (date('now', 'localtime')), withdrawal_end_date TEXT,
                operator_name TEXT, notes TEXT, created_at TEXT DEFAULT (datetime('now', 'localtime'))
            )
        """).update();
        jdbcClient.sql("""
            CREATE TABLE sanitary_campaigns (
                id TEXT PRIMARY KEY, name TEXT NOT NULL, campaign_type TEXT NOT NULL,
                target_batch_id TEXT, target_category_id TEXT, supply_id TEXT,
                dose_per_head REAL DEFAULT 2.0, scheduled_date TEXT NOT NULL, recurrence_days INTEGER DEFAULT 0,
                status TEXT NOT NULL DEFAULT 'pendiente', completed_date TEXT,
                generated_health_event_id TEXT, notes TEXT, created_at TEXT DEFAULT (datetime('now', 'localtime'))
            )
        """).update();

        HealthService healthService = new HealthService(jdbcClient);
        scheduleService = new SanitaryScheduleService(jdbcClient, healthService);
    }

    @AfterEach
    void tearDown() {
        if (dataSource != null) {
            dataSource.destroy();
        }
    }

    @Test
    @DisplayName("Debe calcular estados vencida, proxima y pendiente y resumir alertas del calendario")
    void testCampaignStatusComputationAndAlerts() {
        LocalDate today = LocalDate.now();
        scheduleService.createCampaign(new SanitaryCampaignCreate(
                "Carbunclo Vencido", "carbunclo", null, null, null, 2.0, today.minusDays(3).toString(), 365, null
        ));
        scheduleService.createCampaign(new SanitaryCampaignCreate(
                "Aftosa Próxima", "aftosa", null, null, null, 2.0, today.plusDays(5).toString(), 180, null
        ));
        scheduleService.createCampaign(new SanitaryCampaignCreate(
                "Desparasitación Futura", "desparasitacion", null, null, null, 5.0, today.plusDays(40).toString(), 90, null
        ));

        List<Map<String, Object>> all = scheduleService.getAllCampaigns(null);
        assertEquals(3, all.size());
        assertEquals("vencida", all.get(0).get("computed_status"));
        assertEquals("proxima", all.get(1).get("computed_status"));
        assertEquals("pendiente", all.get(2).get("computed_status"));

        Map<String, Object> alerts = scheduleService.getAlertsSummary();
        assertEquals(1, ((Number) alerts.get("overdue_count")).intValue());
        assertEquals(1, ((Number) alerts.get("upcoming_count")).intValue());
        assertEquals(2, ((Number) alerts.get("total_alerts")).intValue());
    }

    @Test
    @DisplayName("Al completar una campaña recurrente debe generar health_event, descontar stock y programar la siguiente")
    void testCompleteCampaign_GeneratesHealthEventAndSchedulesNext() {
        jdbcClient.sql("INSERT INTO livestock_categories (id, name, target_gender) VALUES ('cat-1', 'Novillito', 'macho')").update();
        jdbcClient.sql("INSERT INTO livestock_batches (id, category_id, name, head_count) VALUES ('b-1', 'cat-1', 'Lote Invernada', 50)").update();
        jdbcClient.sql("INSERT INTO warehouses (id, name) VALUES ('wh-1', 'Galpón Central')").update();
        jdbcClient.sql("INSERT INTO supplies (id, name, supply_type, unit_of_measure, withdrawal_days) VALUES ('sup-aft', 'Vacuna Antiaftosa', 'vacuna', 'ml', 21)").update();
        jdbcClient.sql("INSERT INTO supply_stocks (id, warehouse_id, supply_id, current_quantity) VALUES ('stk-1', 'wh-1', 'sup-aft', 500.0)").update();

        Map<String, Object> created = scheduleService.createCampaign(new SanitaryCampaignCreate(
                "Aftosa 1ra Campaña", "aftosa", "b-1", null, "sup-aft", 2.0,
                LocalDate.now().toString(), 180, "Obligatoria"
        ));
        String campId = (String) created.get("id");

        Map<String, Object> completed = scheduleService.completeCampaign(campId, new SanitaryCampaignCompleteRequest(
                "wh-1", "Dra. Martínez", null, "Aplicada sin novedades"
        ));

        assertEquals("success", completed.get("status"));
        assertEquals(1, ((Number) completed.get("batches_treated")).intValue());
        assertNotNull(completed.get("next_campaign_id"));
        assertEquals(LocalDate.now().plusDays(180).toString(), completed.get("next_scheduled_date"));

        // 50 cabezas * 2.0 ml = 100 ml descontados -> quedan 400 ml
        Double remainingStock = jdbcClient.sql("SELECT current_quantity FROM supply_stocks WHERE id = 'stk-1'").query(Double.class).single();
        assertEquals(400.0, remainingStock, 0.01);

        // Se generó 1 evento en health_events
        Integer healthCount = jdbcClient.sql("SELECT COUNT(*) FROM health_events WHERE batch_id = 'b-1'").query(Integer.class).single();
        assertEquals(1, healthCount);

        // No debe permitir completar la misma campaña dos veces
        assertThrows(ResponseStatusException.class, () -> scheduleService.completeCampaign(campId, null));
    }
}
