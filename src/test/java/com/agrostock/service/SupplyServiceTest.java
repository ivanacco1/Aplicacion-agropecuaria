package com.agrostock.service;

import com.agrostock.dto.SupplyMovementRequest;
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

class SupplyServiceTest {

    private SingleConnectionDataSource dataSource;
    private JdbcClient jdbcClient;
    private SupplyService supplyService;

    @BeforeEach
    void setUp() {
        dataSource = new SingleConnectionDataSource("jdbc:sqlite::memory:", true);
        jdbcClient = JdbcClient.create(dataSource);

        jdbcClient.sql("""
            CREATE TABLE warehouses (
                id TEXT PRIMARY KEY,
                name TEXT NOT NULL,
                location TEXT,
                warehouse_type TEXT
            )
        """).update();

        jdbcClient.sql("""
            CREATE TABLE supplies (
                id TEXT PRIMARY KEY,
                name TEXT NOT NULL,
                supply_type TEXT NOT NULL,
                unit_of_measure TEXT NOT NULL,
                min_stock_alert REAL DEFAULT 10.0,
                withdrawal_days INTEGER DEFAULT 0,
                unit_cost REAL DEFAULT 0.0
            )
        """).update();

        jdbcClient.sql("""
            CREATE TABLE supply_stocks (
                id TEXT PRIMARY KEY,
                warehouse_id TEXT NOT NULL,
                supply_id TEXT NOT NULL,
                batch_code TEXT,
                expiration_date TEXT,
                current_quantity REAL DEFAULT 0.0,
                updated_at TEXT DEFAULT (datetime('now', 'localtime'))
            )
        """).update();

        jdbcClient.sql("""
            CREATE TABLE supply_movements (
                id TEXT PRIMARY KEY,
                warehouse_id TEXT,
                supply_id TEXT,
                movement_type TEXT,
                quantity REAL,
                reference_invoice TEXT,
                notes TEXT,
                created_at TEXT DEFAULT (datetime('now', 'localtime'))
            )
        """).update();

        // Seed data
        jdbcClient.sql("INSERT INTO warehouses (id, name, warehouse_type) VALUES ('wh-1', 'Depósito Central', 'farmacia')").update();
        jdbcClient.sql("INSERT INTO supplies (id, name, supply_type, unit_of_measure, withdrawal_days) VALUES ('sup-1', 'Antibiótico Oxitetraciclina', 'medicamento', 'frascos', 28)").update();

        supplyService = new SupplyService(jdbcClient);
    }

    @AfterEach
    void tearDown() {
        if (dataSource != null) {
            dataSource.destroy();
        }
    }

    @Test
    @DisplayName("Debe registrar un ingreso de mercadería a stock exitosamente")
    void testRecordSupplyMovement_Entry() {
        SupplyMovementRequest req = new SupplyMovementRequest(
                "sup-1",
                "wh-1",
                "ingreso_compra",
                25.0,
                "LOTE-2026-X",
                "2027-12-31",
                "FC-0001-9988",
                "Compra mayorista laboratorio"
        );

        Map<String, Object> res = supplyService.recordSupplyMovement(req);
        assertEquals("success", res.get("status"));

        List<Map<String, Object>> supplies = supplyService.getAllSuppliesWithStock();
        assertEquals(1, supplies.size());
        assertEquals(25.0, ((Number) supplies.get(0).get("total_stock")).doubleValue());
    }

    @Test
    @DisplayName("Debe registrar egreso/consumo de stock descontando la cantidad")
    void testRecordSupplyMovement_Consumption() {
        // Primero ingresamos 50 unidades
        SupplyMovementRequest inReq = new SupplyMovementRequest(
                "sup-1", "wh-1", "ingreso_compra", 50.0, "LOTE-1", "2027-12-31", "FC-1", "Ingreso"
        );
        supplyService.recordSupplyMovement(inReq);

        // Luego consumimos 20 unidades
        SupplyMovementRequest outReq = new SupplyMovementRequest(
                "sup-1", "wh-1", "consumo_animal", 20.0, null, null, null, "Campaña preventiva"
        );
        Map<String, Object> outRes = supplyService.recordSupplyMovement(outReq);
        assertEquals("success", outRes.get("status"));

        List<Map<String, Object>> supplies = supplyService.getAllSuppliesWithStock();
        assertEquals(30.0, ((Number) supplies.get(0).get("total_stock")).doubleValue());
    }

    @Test
    @DisplayName("Debe fallar al intentar consumir más stock del disponible con 400 Bad Request")
    void testRecordSupplyMovement_InsufficientStock() {
        // Ingresamos 10 unidades
        SupplyMovementRequest inReq = new SupplyMovementRequest(
                "sup-1", "wh-1", "ingreso_compra", 10.0, "LOTE-1", "2027-12-31", "FC-1", "Ingreso"
        );
        supplyService.recordSupplyMovement(inReq);

        // Intentamos consumir 25 unidades
        SupplyMovementRequest outReq = new SupplyMovementRequest(
                "sup-1", "wh-1", "consumo_animal", 25.0, null, null, null, "Exceso"
        );

        assertThrows(ResponseStatusException.class, () -> supplyService.recordSupplyMovement(outReq));
    }
}
