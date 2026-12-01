package com.agrostock.service;

import com.agrostock.dto.BatchCreate;
import com.agrostock.dto.BatchMovementRequest;
import com.agrostock.dto.BatchUpdate;
import com.agrostock.dto.CollectiveWeighingRequest;
import com.agrostock.dto.PaddockCreate;
import com.agrostock.dto.QuickCounterUpdate;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.jdbc.datasource.SingleConnectionDataSource;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class LivestockServiceTest {

    private SingleConnectionDataSource dataSource;
    private JdbcClient jdbcClient;
    private LivestockService livestockService;

    @BeforeEach
    void setUp() {
        dataSource = new SingleConnectionDataSource("jdbc:sqlite::memory:", true);
        jdbcClient = JdbcClient.create(dataSource);

        // Crear esquema necesario
        jdbcClient.sql("""
            CREATE TABLE paddocks (
                id TEXT PRIMARY KEY,
                name TEXT NOT NULL,
                hectares REAL NOT NULL,
                status TEXT DEFAULT 'activo',
                created_at TEXT DEFAULT (datetime('now', 'localtime'))
            )
        """).update();

        jdbcClient.sql("""
            CREATE TABLE livestock_categories (
                id TEXT PRIMARY KEY,
                name TEXT NOT NULL,
                target_gender TEXT,
                average_weight_kg REAL DEFAULT 380.0
            )
        """).update();

        jdbcClient.sql("""
            CREATE TABLE livestock_batches (
                id TEXT PRIMARY KEY,
                paddock_id TEXT NOT NULL,
                category_id TEXT NOT NULL,
                name TEXT NOT NULL,
                head_count INTEGER NOT NULL,
                average_weight_kg REAL DEFAULT 0.0,
                updated_at TEXT DEFAULT (datetime('now', 'localtime'))
            )
        """).update();

        jdbcClient.sql("""
            CREATE TABLE livestock_movements (
                id TEXT PRIMARY KEY,
                batch_id TEXT,
                movement_type TEXT NOT NULL,
                quantity INTEGER NOT NULL,
                origin_paddock_id TEXT,
                destination_paddock_id TEXT,
                cause_reason TEXT,
                notes TEXT,
                movement_date TEXT DEFAULT (datetime('now', 'localtime')),
                created_at TEXT DEFAULT (datetime('now', 'localtime'))
            )
        """).update();

        jdbcClient.sql("CREATE TABLE warehouses (id TEXT PRIMARY KEY, name TEXT, location TEXT, warehouse_type TEXT)").update();
        jdbcClient.sql("CREATE TABLE dispatch_notes (id TEXT PRIMARY KEY, batch_id TEXT)").update();
        jdbcClient.sql("CREATE TABLE individual_animals (id TEXT PRIMARY KEY, batch_id TEXT)").update();
        jdbcClient.sql("CREATE TABLE health_events (id TEXT PRIMARY KEY, batch_id TEXT)").update();

        // Datos iniciales
        jdbcClient.sql("INSERT INTO paddocks (id, name, hectares) VALUES ('p-1', 'Potrero 1', 50.0)").update();
        jdbcClient.sql("INSERT INTO paddocks (id, name, hectares) VALUES ('p-2', 'Potrero 2', 40.0)").update();
        jdbcClient.sql("INSERT INTO livestock_categories (id, name, target_gender) VALUES ('cat-1', 'Novillitos', 'macho')").update();

        livestockService = new LivestockService(jdbcClient);
    }

    @AfterEach
    void tearDown() {
        if (dataSource != null) {
            dataSource.destroy();
        }
    }

    @Test
    @DisplayName("Debe crear un nuevo lote y registrar el movimiento de auditoría")
    void testCreateBatch() {
        BatchCreate dto = new BatchCreate("Lote Invernada 1", "p-1", "cat-1", 35, 320.5);
        Map<String, Object> result = livestockService.createBatch(dto);

        assertNotNull(result);
        assertEquals("success", result.get("status"));
        String newId = (String) result.get("id");
        assertNotNull(newId);

        List<Map<String, Object>> batches = livestockService.getAllBatches();
        assertEquals(1, batches.size());
        assertEquals("Lote Invernada 1", batches.get(0).get("name"));
        assertEquals(35, ((Number) batches.get(0).get("head_count")).intValue());

        List<Map<String, Object>> history = livestockService.getHistoryMovements(10);
        assertEquals(1, history.size());
        assertEquals("ingreso_compra", history.get(0).get("movement_type"));
    }

    @Test
    @DisplayName("Debe actualizar información del lote exitosamente")
    void testUpdateBatch() {
        BatchCreate createDto = new BatchCreate("Lote Inicial", "p-1", "cat-1", 20, 300.0);
        Map<String, Object> created = livestockService.createBatch(createDto);
        String batchId = (String) created.get("id");

        BatchUpdate updateDto = new BatchUpdate("Lote Actualizado", "p-2", "cat-1", 25, 330.0);
        Map<String, Object> updated = livestockService.updateBatch(batchId, updateDto);

        assertEquals("success", updated.get("status"));

        List<Map<String, Object>> batches = livestockService.getAllBatches();
        assertEquals(1, batches.size());
        assertEquals("Lote Actualizado", batches.get(0).get("name"));
        assertEquals("p-2", batches.get(0).get("paddock_id"));
        assertEquals(25, ((Number) batches.get(0).get("head_count")).intValue());
    }

    @Test
    @DisplayName("Debe ajustar conteo desde Modo Manga Táctil correctamente")
    void testQuickCounter_Success() {
        BatchCreate createDto = new BatchCreate("Lote Manga", "p-1", "cat-1", 50, 350.0);
        Map<String, Object> created = livestockService.createBatch(createDto);
        String batchId = (String) created.get("id");

        // Sumar 3 animales contados en la manga
        QuickCounterUpdate qPlus = new QuickCounterUpdate(batchId, 3, "ingreso_nacimiento", null, "3 terneros al pie");
        Map<String, Object> resPlus = livestockService.updateQuickCounter(qPlus);

        assertEquals(53, ((Number) resPlus.get("new_count")).intValue());

        // Restar 1 animal
        QuickCounterUpdate qMinus = new QuickCounterUpdate(batchId, -1, "muerte", "enfermedad", "Baja por timpanismo");
        Map<String, Object> resMinus = livestockService.updateQuickCounter(qMinus);

        assertEquals(52, ((Number) resMinus.get("new_count")).intValue());
    }

    @Test
    @DisplayName("Modo Manga Táctil debe rechazar conteos negativos con 400 Bad Request")
    void testQuickCounter_PreventNegativeCount() {
        BatchCreate createDto = new BatchCreate("Lote Pequeño", "p-1", "cat-1", 2, 350.0);
        Map<String, Object> created = livestockService.createBatch(createDto);
        String batchId = (String) created.get("id");

        QuickCounterUpdate q = new QuickCounterUpdate(batchId, -5, "muerte", null, null);

        assertThrows(ResponseStatusException.class, () -> livestockService.updateQuickCounter(q));
    }

    @Test
    @DisplayName("Debe procesar movimientos de pastoreo rotativo entre potreros")
    void testProcessMovement_Rotation() {
        BatchCreate createDto = new BatchCreate("Lote Movimiento", "p-1", "cat-1", 40, 310.0);
        Map<String, Object> created = livestockService.createBatch(createDto);
        String batchId = (String) created.get("id");

        // Mover lote completo a Potrero 2
        BatchMovementRequest moveReq = new BatchMovementRequest(
                batchId,
                "traslado_potrero",
                40,
                "p-2",
                null,
                null,
                "Rotación por descanso de pastura"
        );

        Map<String, Object> result = livestockService.processMovement(moveReq);
        assertEquals("success", result.get("status"));

        List<Map<String, Object>> batches = livestockService.getAllBatches();
        assertEquals("p-2", batches.get(0).get("paddock_id"));
    }

    @Test
    @DisplayName("Debe procesar bajas de hacienda por venta o muerte")
    void testProcessMovement_Egress() {
        BatchCreate createDto = new BatchCreate("Lote Salida", "p-1", "cat-1", 30, 420.0);
        Map<String, Object> created = livestockService.createBatch(createDto);
        String batchId = (String) created.get("id");

        // Venta de 10 animales
        BatchMovementRequest saleReq = new BatchMovementRequest(
                batchId,
                "venta",
                10,
                null,
                null,
                "Despacho a frigorífico",
                "Guía 001"
        );

        Map<String, Object> result = livestockService.processMovement(saleReq);
        assertEquals("success", result.get("status"));

        List<Map<String, Object>> batches = livestockService.getAllBatches();
        assertEquals(20, ((Number) batches.get(0).get("head_count")).intValue());
    }

    @Test
    @DisplayName("Debe eliminar lote desvinculando registros asociados")
    void testDeleteBatch() {
        BatchCreate createDto = new BatchCreate("Lote a Eliminar", "p-1", "cat-1", 10, 300.0);
        Map<String, Object> created = livestockService.createBatch(createDto);
        String batchId = (String) created.get("id");

        Map<String, Object> deleteResult = livestockService.deleteBatch(batchId);
        assertEquals("success", deleteResult.get("status"));

        List<Map<String, Object>> batches = livestockService.getAllBatches();
        assertTrue(batches.isEmpty());
    }

    @Test
    @DisplayName("Debe crear un potrero exitosamente")
    void testCreatePaddock() {
        PaddockCreate pDto = new PaddockCreate("Potrero Alfalfa", 75.5);
        Map<String, Object> result = livestockService.createPaddock(pDto);

        assertNotNull(result);
        assertEquals("success", result.get("status"));

        List<Map<String, Object>> paddocks = livestockService.getAllPaddocks();
        assertEquals(3, paddocks.size());
    }

    @Test
    @DisplayName("Debe registrar pesada colectiva de lote y recalcular peso promedio automáticamente")
    void testRecordCollectiveWeighing() {
        BatchCreate createDto = new BatchCreate("Lote Novillos Balanza", "p-1", "cat-1", 40, 320.0);
        Map<String, Object> created = livestockService.createBatch(createDto);
        String batchId = (String) created.get("id");

        CollectiveWeighingRequest req = new CollectiveWeighingRequest(15400.0, 40, "Pesada en báscula de tropa");
        Map<String, Object> res = livestockService.recordCollectiveWeighing(batchId, req);

        assertEquals("success", res.get("status"));
        assertEquals(385.0, ((Number) res.get("new_avg_weight_kg")).doubleValue());
        assertEquals(320.0, ((Number) res.get("previous_avg_weight_kg")).doubleValue());

        List<Map<String, Object>> batches = livestockService.getAllBatches();
        assertEquals(385.0, ((Number) batches.get(0).get("average_weight_kg")).doubleValue());

        List<Map<String, Object>> history = livestockService.getHistoryMovements(10);
        assertTrue(history.stream().anyMatch(h -> "pesaje_colectivo".equals(h.get("movement_type"))));
    }

    @Test
    @DisplayName("Debe mantener categorías distintas al mover Toros a un potrero con Vacas")
    void testProcessMovement_PreservesDistinctCategoriesInSamePaddock() {
        jdbcClient.sql("INSERT INTO livestock_categories (id, name, target_gender) VALUES ('cat-toro', 'Toros', 'macho')").update();
        jdbcClient.sql("INSERT INTO livestock_categories (id, name, target_gender) VALUES ('cat-vaca', 'Vacas', 'hembra')").update();

        Map<String, Object> vacas = livestockService.createBatch(new BatchCreate("Rodeo Vacas", "p-2", "cat-vaca", 50, 420.0));
        Map<String, Object> toros = livestockService.createBatch(new BatchCreate("Rodeo Toros", "p-1", "cat-toro", 10, 620.0));
        String torosId = (String) toros.get("id");
        String vacasId = (String) vacas.get("id");

        Map<String, Object> res = livestockService.processMovement(
                new BatchMovementRequest(torosId, "traslado_potrero", 10, "p-2", null, null, "Servicio"));
        assertEquals("success", res.get("status"));

        List<Map<String, Object>> inP2 = livestockService.getAllBatches().stream()
                .filter(b -> "p-2".equals(b.get("paddock_id")))
                .toList();
        assertEquals(2, inP2.size());

        Map<String, Object> movedToros = inP2.stream().filter(b -> torosId.equals(b.get("id"))).findFirst().orElseThrow();
        Map<String, Object> existingVacas = inP2.stream().filter(b -> vacasId.equals(b.get("id"))).findFirst().orElseThrow();

        assertEquals("cat-toro", movedToros.get("category_id"));
        assertEquals(10, ((Number) movedToros.get("head_count")).intValue());
        assertEquals("cat-vaca", existingVacas.get("category_id"));
        assertEquals(50, ((Number) existingVacas.get("head_count")).intValue());
    }

    @Test
    @DisplayName("Debe preservar categoría y peso promedio en traslados parciales")
    void testProcessMovement_PartialTransferPreservesWeightAndCategory() {
        jdbcClient.sql("INSERT INTO livestock_categories (id, name, target_gender) VALUES ('cat-toro', 'Toros', 'macho')").update();
        Map<String, Object> toros = livestockService.createBatch(new BatchCreate("Toros Plantel", "p-1", "cat-toro", 20, 580.0));
        String torosId = (String) toros.get("id");

        livestockService.processMovement(
                new BatchMovementRequest(torosId, "traslado_potrero", 5, "p-2", null, null, "Aparte"));

        List<Map<String, Object>> inP2 = livestockService.getAllBatches().stream()
                .filter(b -> "p-2".equals(b.get("paddock_id")))
                .toList();
        assertEquals(1, inP2.size());
        assertEquals("cat-toro", inP2.get(0).get("category_id"));
        assertEquals(5, ((Number) inP2.get(0).get("head_count")).intValue());
        assertEquals(580.0, ((Number) inP2.get(0).get("average_weight_kg")).doubleValue());
    }

    @Test
    @DisplayName("Debe rechazar movimiento sin batch_id")
    void testProcessMovement_RejectsMissingBatchId() {
        assertThrows(ResponseStatusException.class, () ->
                livestockService.processMovement(new BatchMovementRequest(null, "traslado_potrero", 5, "p-2", null, null, null))
        );
    }
}
