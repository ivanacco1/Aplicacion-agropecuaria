package com.agrostock.service;

import com.agrostock.dto.DispatchCreate;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.jdbc.datasource.SingleConnectionDataSource;
import org.springframework.web.server.ResponseStatusException;

import java.time.LocalDate;
import java.util.List;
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
        jdbcClient.sql("CREATE TABLE livestock_batches (id TEXT PRIMARY KEY, paddock_id TEXT, category_id TEXT, name TEXT NOT NULL, head_count INTEGER NOT NULL, average_weight_kg REAL, updated_at TEXT)").update();
        jdbcClient.sql("CREATE TABLE supplies (id TEXT PRIMARY KEY, name TEXT NOT NULL, supply_type TEXT NOT NULL, unit_of_measure TEXT NOT NULL, withdrawal_days INTEGER DEFAULT 0)").update();
        jdbcClient.sql("CREATE TABLE health_events (id TEXT PRIMARY KEY, batch_id TEXT, supply_id TEXT, application_date TEXT, withdrawal_end_date TEXT, heads_treated INTEGER)").update();
        jdbcClient.sql("""
            CREATE TABLE dispatch_notes (
                id TEXT PRIMARY KEY, dispatch_number TEXT UNIQUE NOT NULL, destination_type TEXT NOT NULL,
                destination_name TEXT NOT NULL, destination_locality TEXT, transport_name TEXT,
                driver_name TEXT NOT NULL, driver_dni TEXT, truck_plate TEXT NOT NULL, batch_id TEXT,
                category_id TEXT, origin_paddock_id TEXT, head_count INTEGER NOT NULL, average_weight_kg REAL,
                total_weight_kg REAL, has_active_withdrawal INTEGER DEFAULT 0, withdrawal_warning_text TEXT,
                operator_name TEXT, notes TEXT, dispatch_date TEXT DEFAULT (datetime('now', 'localtime')),
                created_at TEXT DEFAULT (datetime('now', 'localtime'))
            )
        """).update();
        jdbcClient.sql("CREATE TABLE livestock_movements (id TEXT PRIMARY KEY, batch_id TEXT, movement_type TEXT, quantity INTEGER, origin_paddock_id TEXT, cause_reason TEXT, notes TEXT)").update();
        jdbcClient.sql("""
            CREATE TABLE individual_animals (
                id TEXT PRIMARY KEY, tag_number TEXT UNIQUE NOT NULL, batch_id TEXT, category_id TEXT,
                paddock_id TEXT, breed TEXT DEFAULT 'Angus', gender TEXT DEFAULT 'macho',
                weight_kg REAL DEFAULT 400.0, status TEXT DEFAULT 'activo', updated_at TEXT
            )
        """).update();
        jdbcClient.sql("""
            CREATE TABLE animal_events (
                id TEXT PRIMARY KEY, animal_id TEXT NOT NULL, event_type TEXT NOT NULL,
                event_date TEXT DEFAULT (date('now', 'localtime')), weight_kg REAL,
                supply_id TEXT, dose REAL, withdrawal_end_date TEXT, warehouse_id TEXT,
                operator_name TEXT, description TEXT, created_at TEXT DEFAULT (datetime('now', 'localtime'))
            )
        """).update();
        jdbcClient.sql("""
            CREATE TABLE dispatch_note_animals (
                id TEXT PRIMARY KEY, dispatch_note_id TEXT NOT NULL, animal_id TEXT NOT NULL,
                tag_number TEXT NOT NULL, weight_kg REAL, created_at TEXT DEFAULT (datetime('now', 'localtime'))
            )
        """).update();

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

    @Test
    @DisplayName("Debe bloquear estrictamente con HTTP 422 el despacho de un lote bajo carencia sanitaria activa")
    void testCreateDispatch_BlocksWithHttp422WhenWithdrawalActive() {
        String batchId = "batch-bloqueado";
        String supplyId = "sup-ivermectina";
        LocalDate today = LocalDate.now();
        LocalDate futureEnd = today.plusDays(15);

        jdbcClient.sql("INSERT INTO livestock_batches (id, name, head_count) VALUES (?, 'Lote En Carencia', 40)")
                .param(batchId).update();
        jdbcClient.sql("INSERT INTO supplies (id, name, supply_type, unit_of_measure, withdrawal_days) VALUES (?, 'Ivermectina 3.15%', 'medicamento', 'ml', 35)")
                .param(supplyId).update();
        jdbcClient.sql("""
            INSERT INTO health_events (id, batch_id, supply_id, application_date, withdrawal_end_date, heads_treated)
            VALUES (?, ?, ?, ?, ?, 40)
        """).params(UUID.randomUUID().toString(), batchId, supplyId, today.minusDays(20).toString(), futureEnd.toString()).update();

        DispatchCreate dto = new DispatchCreate(
                "frigorifico", "Frigorífico Swift", "Rosario", "Transp. Sur",
                "Carlos Chofer", "28123456", "AB123CD", batchId, 20, 440.0,
                "Capataz", "Intento de faena", true
        );

        ResponseStatusException ex = assertThrows(ResponseStatusException.class, () -> dispatchService.createDispatch(dto));
        assertEquals(HttpStatus.UNPROCESSABLE_ENTITY, ex.getStatusCode());
        assertTrue(ex.getReason() != null && ex.getReason().contains("ALERTA SANITARIA"));

        // Verificar que NO se persistió la guía ni se descontó stock
        Integer dispatchCount = jdbcClient.sql("SELECT COUNT(*) FROM dispatch_notes").query(Integer.class).single();
        Integer remainingHeads = jdbcClient.sql("SELECT head_count FROM livestock_batches WHERE id = ?").param(batchId).query(Integer.class).single();
        assertEquals(0, dispatchCount);
        assertEquals(40, remainingHeads);
    }

    @Test
    @DisplayName("Debe emitir Remito Interno (REM-) sin RENSPA hardcodeado cuando el lote está limpio")
    void testCreateDispatch_CleanBatchEmitsInternalRemito() {
        String batchId = "batch-apto";
        jdbcClient.sql("INSERT INTO establishments (id, name) VALUES ('est-1', 'Estancia Real del Tenant')").update();
        jdbcClient.sql("INSERT INTO livestock_batches (id, name, head_count) VALUES (?, 'Lote Apto', 30)")
                .param(batchId).update();

        DispatchCreate dto = new DispatchCreate(
                "frigorifico", "Frigorífico Rioplatense", "Campana", "Transp. Norte",
                "Luis Chofer", "31123456", "AD999ZZ", batchId, 15, 430.0,
                "Capataz", "Carga normal", true, "DTE-987654321"
        );

        Map<String, Object> created = dispatchService.createDispatch(dto);
        String number = (String) created.get("dispatch_number");
        assertNotNull(number);
        assertTrue(number.startsWith("REM-"), "Debe emitir numeración REM- de remito interno");

        Map<String, Object> receipt = dispatchService.getDispatchById((String) created.get("id"));
        assertEquals("Estancia Real del Tenant", receipt.get("establishment_name"));
        assertNotEquals("01.234.0.01234/00", receipt.get("renspa"));
        assertTrue(((String) receipt.get("document_type")).contains("REMITO INTERNO"));
    }

    @Test
    @DisplayName("Debe bloquear con HTTP 422 si una caravana individual seleccionada tiene carencia activa")
    void testCreateDispatch_BlocksWithHttp422WhenIndividualAnimalInWithdrawal() {
        String batchId = "batch-mixto";
        LocalDate futureEnd = LocalDate.now().plusDays(12);

        jdbcClient.sql("INSERT INTO livestock_batches (id, name, head_count) VALUES (?, 'Lote Mixto', 10)").param(batchId).update();
        jdbcClient.sql("INSERT INTO supplies (id, name, supply_type, unit_of_measure, withdrawal_days) VALUES ('sup-ind', 'Oxitetraciclina LA', 'veterinario', 'ml', 28)").update();
        jdbcClient.sql("INSERT INTO individual_animals (id, tag_number, batch_id, weight_kg, status) VALUES ('an-1', 'AR-001', ?, 440.0, 'activo')").param(batchId).update();
        jdbcClient.sql("INSERT INTO individual_animals (id, tag_number, batch_id, weight_kg, status) VALUES ('an-2', 'AR-002', ?, 450.0, 'activo')").param(batchId).update();
        jdbcClient.sql("""
            INSERT INTO animal_events (id, animal_id, event_type, event_date, supply_id, dose, withdrawal_end_date)
            VALUES ('ev-1', 'an-1', 'tratamiento', ?, 'sup-ind', 10.0, ?)
        """).params(LocalDate.now().toString(), futureEnd.toString()).update();

        DispatchCreate blockedDto = new DispatchCreate(
                "frigorifico", "Frigorífico Swift", "Rosario", "Transp. Sur",
                "Carlos Chofer", "28123456", "AB123CD", batchId, 2, 445.0,
                "Capataz", "Intento con caravana en carencia", true, null, List.of("an-1", "an-2")
        );

        ResponseStatusException ex = assertThrows(ResponseStatusException.class, () -> dispatchService.createDispatch(blockedDto));
        assertEquals(HttpStatus.UNPROCESSABLE_ENTITY, ex.getStatusCode());
        assertTrue(ex.getReason() != null && ex.getReason().contains("AR-001"));
    }

    @Test
    @DisplayName("Debe despachar caravanas limpias seleccionadas, marcarlas como vendidas, descontar stock y listarlas en el remito")
    void testCreateDispatch_WithCleanAnimalIdsUpdatesStatusAndLinksReceipt() {
        String batchId = "batch-selectivo";
        LocalDate futureEnd = LocalDate.now().plusDays(12);

        jdbcClient.sql("INSERT INTO livestock_batches (id, name, head_count) VALUES (?, 'Lote Selectivo', 10)").param(batchId).update();
        jdbcClient.sql("INSERT INTO supplies (id, name, supply_type, unit_of_measure, withdrawal_days) VALUES ('sup-ind', 'Oxitetraciclina LA', 'veterinario', 'ml', 28)").update();
        jdbcClient.sql("INSERT INTO individual_animals (id, tag_number, batch_id, weight_kg, status) VALUES ('an-1', 'AR-101', ?, 440.0, 'activo')").param(batchId).update();
        jdbcClient.sql("INSERT INTO individual_animals (id, tag_number, batch_id, weight_kg, status) VALUES ('an-2', 'AR-102', ?, 460.0, 'activo')").param(batchId).update();
        jdbcClient.sql("""
            INSERT INTO animal_events (id, animal_id, event_type, event_date, supply_id, dose, withdrawal_end_date)
            VALUES ('ev-1', 'an-1', 'tratamiento', ?, 'sup-ind', 10.0, ?)
        """).params(LocalDate.now().toString(), futureEnd.toString()).update();

        // Despachar SOLO la caravana limpia AR-102
        DispatchCreate cleanDto = new DispatchCreate(
                "frigorifico", "Frigorífico Rioplatense", "Campana", "Transp. Norte",
                "Luis Chofer", "31123456", "AD999ZZ", batchId, 1, 0.0,
                "Capataz", "Carga selectiva limpia", true, "DTE-555", List.of("an-2")
        );

        Map<String, Object> created = dispatchService.createDispatch(cleanDto);
        assertEquals("success", created.get("status"));
        assertEquals(1, ((Number) created.get("head_count")).intValue());

        // Verificar estados de animales y stock del lote
        String status1 = jdbcClient.sql("SELECT status FROM individual_animals WHERE id = 'an-1'").query(String.class).single();
        String status2 = jdbcClient.sql("SELECT status FROM individual_animals WHERE id = 'an-2'").query(String.class).single();
        Integer remainingHeads = jdbcClient.sql("SELECT head_count FROM livestock_batches WHERE id = ?").param(batchId).query(Integer.class).single();

        assertEquals("activo", status1);
        assertEquals("vendido", status2);
        assertEquals(9, remainingHeads);

        // Verificar que el remito incluye la caravana embarcada
        Map<String, Object> receipt = dispatchService.getDispatchById((String) created.get("id"));
        @SuppressWarnings("unchecked")
        List<Map<String, Object>> animals = (List<Map<String, Object>>) receipt.get("animals");
        assertNotNull(animals);
        assertEquals(1, animals.size());
        assertEquals("AR-102", animals.get(0).get("tag_number"));
    }
}
