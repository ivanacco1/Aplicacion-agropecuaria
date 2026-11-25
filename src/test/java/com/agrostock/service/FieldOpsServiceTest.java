package com.agrostock.service;

import com.agrostock.dto.InfrastructureAssetCreate;
import com.agrostock.dto.PaddockGeometryUpdate;
import com.agrostock.dto.RainfallRecordCreate;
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

@SuppressWarnings("unchecked")
class FieldOpsServiceTest {

    private SingleConnectionDataSource dataSource;
    private JdbcClient jdbcClient;
    private FieldOpsService fieldOpsService;
    private IntelligenceService intelligenceService;
    private LivestockService livestockService;

    @BeforeEach
    void setUp() {
        dataSource = new SingleConnectionDataSource("jdbc:sqlite::memory:", true);
        jdbcClient = JdbcClient.create(dataSource);

        jdbcClient.sql("CREATE TABLE establishments (id TEXT PRIMARY KEY, name TEXT)").update();
        jdbcClient.sql("""
            CREATE TABLE paddocks (
                id TEXT PRIMARY KEY, establishment_id TEXT, name TEXT NOT NULL, hectares REAL NOT NULL,
                status TEXT DEFAULT 'en_uso', forage_type TEXT DEFAULT 'campo_natural',
                estimated_biomass_kg_dm_ha REAL DEFAULT 1800.0, min_residual_kg_dm_ha REAL DEFAULT 800.0,
                max_grazing_days INTEGER, min_rest_days INTEGER, last_forage_assessment_date TEXT,
                geometry_geojson TEXT, created_at TEXT DEFAULT (datetime('now', 'localtime'))
            )
        """).update();
        jdbcClient.sql("CREATE TABLE livestock_categories (id TEXT PRIMARY KEY, name TEXT, target_gender TEXT, average_weight_kg REAL DEFAULT 380.0)").update();
        jdbcClient.sql("CREATE TABLE livestock_batches (id TEXT PRIMARY KEY, paddock_id TEXT, category_id TEXT, name TEXT, head_count INTEGER, average_weight_kg REAL, physiological_state TEXT DEFAULT 'general')").update();
        jdbcClient.sql("CREATE TABLE livestock_movements (id TEXT PRIMARY KEY, batch_id TEXT, movement_type TEXT, quantity INTEGER, origin_paddock_id TEXT, destination_paddock_id TEXT, movement_date TEXT)").update();
        jdbcClient.sql("CREATE TABLE individual_animals (id TEXT PRIMARY KEY, tag_number TEXT UNIQUE, batch_id TEXT, category_id TEXT, paddock_id TEXT, weight_kg REAL, target_weight_kg REAL, slaughter_target_date TEXT, status TEXT DEFAULT 'activo')").update();
        jdbcClient.sql("CREATE TABLE animal_events (id TEXT PRIMARY KEY, animal_id TEXT, event_type TEXT, event_date TEXT, weight_kg REAL, created_at TEXT)").update();
        jdbcClient.sql("""
            CREATE TABLE rainfall_records (
                id TEXT PRIMARY KEY, establishment_id TEXT, paddock_id TEXT, record_date TEXT NOT NULL,
                millimeters REAL NOT NULL, operator_name TEXT, notes TEXT,
                created_at TEXT DEFAULT (datetime('now', 'localtime'))
            )
        """).update();
        jdbcClient.sql("""
            CREATE TABLE paddock_infrastructure (
                id TEXT PRIMARY KEY, paddock_id TEXT NOT NULL, asset_type TEXT NOT NULL, name TEXT NOT NULL,
                condition_status TEXT NOT NULL DEFAULT 'operativo', last_inspection_date TEXT,
                reported_by TEXT, notes TEXT, updated_at TEXT DEFAULT (datetime('now', 'localtime'))
            )
        """).update();

        fieldOpsService = new FieldOpsService(jdbcClient);
        intelligenceService = new IntelligenceService(jdbcClient);
        livestockService = new LivestockService(jdbcClient);
    }

    @AfterEach
    void tearDown() {
        if (dataSource != null) {
            dataSource.destroy();
        }
    }

    @Test
    @DisplayName("Debe registrar lluvias, acumular totales e impactar el factor hídrico de rotación forrajera")
    void testRainfallAndForageIntegration() {
        LocalDate today = LocalDate.now();
        jdbcClient.sql("INSERT INTO paddocks (id, name, hectares, forage_type) VALUES ('p1', 'Potrero Seco', 100.0, 'campo_natural')").update();
        jdbcClient.sql("INSERT INTO livestock_categories (id, name) VALUES ('c1', 'Novillo')").update();
        jdbcClient.sql("INSERT INTO livestock_batches (id, paddock_id, category_id, name, head_count, average_weight_kg) VALUES ('b1', 'p1', 'c1', 'Tropa 1', 10, 400.0)").update();
        jdbcClient.sql("INSERT INTO livestock_movements (id, batch_id, movement_type, quantity, origin_paddock_id, movement_date) VALUES ('m1', 'b1', 'salida', 10, 'p1', ?)")
                .param(today.minusDays(25).toString()).update();

        // Lluvia escasa en últimos 30 días (10 mm < 20 mm umbral sequía)
        fieldOpsService.createRainfall(new RainfallRecordCreate(null, "p1", today.minusDays(10).toString(), 10.0, "Capataz", "Llovizna"));
        // Lluvia anterior fuera de ventana de 30 días
        fieldOpsService.createRainfall(new RainfallRecordCreate(null, "p1", today.minusDays(45).toString(), 50.0, "Capataz", "Lluvia previa"));

        Map<String, Object> rainSummary = fieldOpsService.getRainfallSummary();
        assertEquals(10.0, ((Number) rainSummary.get("last_30d_mm")).doubleValue(), 0.1);
        assertEquals(2, ((List<?>) rainSummary.get("records")).size());

        Map<String, Object> rotation = intelligenceService.getPastureRotationAdvice();
        assertEquals(10.0, ((Number) rotation.get("rainfall_last_30d_mm")).doubleValue(), 0.1);
        assertEquals(0.75, ((Number) rotation.get("rainfall_growth_factor")).doubleValue(), 0.01);
    }

    @Test
    @DisplayName("Debe registrar infraestructura por potrero, permitir cambio de estado y guardar geometría GeoJSON")
    void testInfrastructureAndPaddockGeometry() {
        jdbcClient.sql("INSERT INTO paddocks (id, name, hectares) VALUES ('p1', 'Potrero El Molino', 220.0)").update();

        Map<String, Object> asset = fieldOpsService.createInfrastructureAsset(new InfrastructureAssetCreate(
                "p1", "molino", "Molino Norte", "fuera_de_servicio", LocalDate.now().toString(), "Esteban Capataz", "Varilla cortada"
        ));
        String assetId = (String) asset.get("id");

        Map<String, Object> overview1 = fieldOpsService.getInfrastructureOverview(null);
        assertEquals(1L, ((Number) overview1.get("out_of_service_count")).longValue());
        assertEquals(0L, ((Number) overview1.get("operational_count")).longValue());

        fieldOpsService.updateInfrastructureAsset(assetId, Map.of("condition_status", "operativo", "reported_by", "Esteban Capataz"));
        Map<String, Object> overview2 = fieldOpsService.getInfrastructureOverview("p1");
        assertEquals(0L, ((Number) overview2.get("out_of_service_count")).longValue());
        assertEquals(1L, ((Number) overview2.get("operational_count")).longValue());

        String geojson = "{\"type\":\"Polygon\",\"coordinates\":[[[-60.88,-35.45],[-60.87,-35.45],[-60.87,-35.46],[-60.88,-35.46],[-60.88,-35.45]]]}";
        Map<String, Object> geoResp = livestockService.updatePaddockGeometry("p1", new PaddockGeometryUpdate(geojson));
        assertEquals(true, geoResp.get("has_geometry"));

        String storedGeo = jdbcClient.sql("SELECT geometry_geojson FROM paddocks WHERE id = 'p1'").query(String.class).single();
        assertEquals(geojson, storedGeo);
    }
}
