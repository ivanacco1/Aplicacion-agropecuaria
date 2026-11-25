package com.agrostock.service;

import com.agrostock.dto.AnimalCreate;
import com.agrostock.dto.AnimalTreatmentCreate;
import com.agrostock.dto.AnimalWeighing;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.jdbc.datasource.SingleConnectionDataSource;
import org.springframework.web.server.ResponseStatusException;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class AnimalServiceTest {

    private SingleConnectionDataSource dataSource;
    private JdbcClient jdbcClient;
    private AnimalService animalService;

    @BeforeEach
    void setUp() {
        dataSource = new SingleConnectionDataSource("jdbc:sqlite::memory:", true);
        jdbcClient = JdbcClient.create(dataSource);

        // Crear esquema para animales individuales y eventos
        jdbcClient.sql("""
            CREATE TABLE individual_animals (
                id TEXT PRIMARY KEY,
                tag_number TEXT UNIQUE NOT NULL,
                batch_id TEXT,
                category_id TEXT,
                paddock_id TEXT,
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
            )
        """).update();

        jdbcClient.sql("""
            CREATE TABLE animal_events (
                id TEXT PRIMARY KEY,
                animal_id TEXT NOT NULL,
                event_type TEXT NOT NULL,
                event_date TEXT DEFAULT (date('now', 'localtime')),
                weight_kg REAL,
                supply_id TEXT,
                dose REAL,
                withdrawal_end_date TEXT,
                warehouse_id TEXT,
                operator_name TEXT,
                description TEXT,
                created_at TEXT DEFAULT (datetime('now', 'localtime'))
            )
        """).update();

        jdbcClient.sql("CREATE TABLE livestock_batches (id TEXT PRIMARY KEY, name TEXT, paddock_id TEXT)").update();
        jdbcClient.sql("CREATE TABLE livestock_categories (id TEXT PRIMARY KEY, name TEXT)").update();
        jdbcClient.sql("CREATE TABLE paddocks (id TEXT PRIMARY KEY, name TEXT)").update();
        jdbcClient.sql("CREATE TABLE warehouses (id TEXT PRIMARY KEY, name TEXT)").update();
        jdbcClient.sql("CREATE TABLE supplies (id TEXT PRIMARY KEY, name TEXT, unit_of_measure TEXT DEFAULT 'ml', withdrawal_days INTEGER DEFAULT 0)").update();
        jdbcClient.sql("CREATE TABLE supply_stocks (id TEXT PRIMARY KEY, warehouse_id TEXT, supply_id TEXT, current_quantity REAL)").update();
        jdbcClient.sql("CREATE TABLE supply_movements (id TEXT PRIMARY KEY, warehouse_id TEXT, supply_id TEXT, movement_type TEXT, quantity REAL, notes TEXT)").update();
        jdbcClient.sql("CREATE TABLE health_events (id TEXT PRIMARY KEY, batch_id TEXT, supply_id TEXT, application_date TEXT, withdrawal_end_date TEXT)").update();

        animalService = new AnimalService(jdbcClient);
    }

    @AfterEach
    void tearDown() {
        if (dataSource != null) {
            dataSource.destroy();
        }
    }

    @Test
    @DisplayName("Debe registrar un animal nuevo con su caravana y pesaje inicial")
    void testCreateAnimal_Success() {
        AnimalCreate dto = new AnimalCreate(
                "AR-1001", null, null, null, "Torito Bravo", "Angus", "macho",
                "2025-01-15", 340.0, "982000123456789", "Excelente conformación",
                "normal", null, null, null, 450.0
        );

        Map<String, Object> result = animalService.createAnimal(dto);

        assertNotNull(result);
        assertEquals("success", result.get("status"));
        assertEquals("AR-1001", result.get("tag_number"));

        // Verificar persistencia
        Map<String, Object> animal = animalService.getAnimalById((String) result.get("id"));
        assertEquals("AR-1001", animal.get("tag_number"));
        assertEquals(340.0, ((Number) animal.get("weight_kg")).doubleValue());
    }

    @Test
    @DisplayName("Debe fallar al intentar registrar una caravana duplicada")
    void testCreateAnimal_DuplicateTagFails() {
        AnimalCreate dto = new AnimalCreate(
                "DUPLICADO-01", null, null, null, "Vaca 1", "Hereford", "hembra",
                "2024-05-10", 380.0, null, null, "normal", null, null, null, 420.0
        );
        animalService.createAnimal(dto);

        // Intento de duplicación
        AnimalCreate duplicateDto = new AnimalCreate(
                "duplicado-01", null, null, null, "Vaca 2", "Hereford", "hembra",
                "2024-05-10", 390.0, null, null, "normal", null, null, null, 420.0
        );

        assertThrows(ResponseStatusException.class, () -> animalService.createAnimal(duplicateDto));
    }

    @Test
    @DisplayName("Debe registrar pesaje en manga y actualizar el peso actual del animal")
    void testRecordWeighing() {
        AnimalCreate dto = new AnimalCreate(
                "PESAJE-99", null, null, null, "Novillo", "Brangus", "macho",
                "2024-06-01", 300.0, null, null, "normal", null, null, null, 420.0
        );
        Map<String, Object> created = animalService.createAnimal(dto);
        String animalId = (String) created.get("id");

        // Registrar nueva pesada
        AnimalWeighing weighing = new AnimalWeighing(325.5, "Pesaje de control", "Juan Capataz");
        Map<String, Object> weighResult = animalService.recordWeighing(animalId, weighing);

        assertNotNull(weighResult);
        assertEquals("success", weighResult.get("status"));
        assertEquals(325.5, ((Number) weighResult.get("new_weight")).doubleValue());

        // Verificar que el animal se actualizó
        Map<String, Object> updatedAnimal = animalService.getAnimalById(animalId);
        assertEquals(325.5, ((Number) updatedAnimal.get("weight_kg")).doubleValue());
    }

    @Test
    @DisplayName("Debe registrar tratamiento individual, calcular carencia y descontar stock del depósito")
    void testRecordTreatment_CalculatesWithdrawalAndDeductsStock() {
        AnimalCreate dto = new AnimalCreate(
                "IND-777", null, null, null, "Novillo Tratado", "Angus", "macho",
                "2024-06-01", 390.0, null, null, "normal", null, null, null, 450.0
        );
        Map<String, Object> created = animalService.createAnimal(dto);
        String animalId = (String) created.get("id");

        jdbcClient.sql("INSERT INTO warehouses (id, name) VALUES ('wh-1', 'Farmacia Central')").update();
        jdbcClient.sql("INSERT INTO supplies (id, name, unit_of_measure, withdrawal_days) VALUES ('sup-ox', 'Oxitetraciclina LA', 'ml', 28)").update();
        jdbcClient.sql("INSERT INTO supply_stocks (id, warehouse_id, supply_id, current_quantity) VALUES ('stk-1', 'wh-1', 'sup-ox', 100.0)").update();

        AnimalTreatmentCreate treatment = new AnimalTreatmentCreate(
                "sup-ox", 10.0, "tratamiento", null, "wh-1", "Dra. Martínez", "Queratoconjuntivitis"
        );

        Map<String, Object> res = animalService.recordTreatment(animalId, treatment);
        assertEquals("success", res.get("status"));
        assertEquals(true, res.get("stock_deducted"));
        assertEquals(28, ((Number) res.get("withdrawal_days")).intValue());
        assertNotNull(res.get("withdrawal_end_date"));

        Double remainingStock = jdbcClient.sql("SELECT current_quantity FROM supply_stocks WHERE id = 'stk-1'").query(Double.class).single();
        assertEquals(90.0, remainingStock, 0.01);

        Map<String, Object> animal = animalService.getAnimalById(animalId);
        assertEquals(true, animal.get("is_under_withdrawal"));
        assertEquals("individual", animal.get("withdrawal_source"));
        assertEquals("Oxitetraciclina LA", animal.get("withdrawal_medicine"));
    }

    @Test
    @DisplayName("Debe paginar animales correctamente respetando filtros y total")
    void testGetAnimalsPaged() {
        animalService.createAnimal(new AnimalCreate(
                "AR-001", null, null, null, "Uno", "Angus", "macho",
                "2024-01-01", 300.0, null, null, "normal", null, null, null, 420.0
        ));
        animalService.createAnimal(new AnimalCreate(
                "AR-002", null, null, null, "Dos", "Angus", "hembra",
                "2024-01-02", 280.0, null, null, "normal", null, null, null, 420.0
        ));
        animalService.createAnimal(new AnimalCreate(
                "AR-003", null, null, null, "Tres", "Hereford", "macho",
                "2024-01-03", 310.0, null, null, "normal", null, null, null, 420.0
        ));

        Map<String, Object> page0 = animalService.getAnimalsPaged(null, null, null, 0, 2);
        assertEquals(3L, ((Number) page0.get("total")).longValue());
        assertEquals(2, ((Number) page0.get("totalPages")).intValue());
        assertEquals(0, ((Number) page0.get("page")).intValue());
        assertEquals(2, ((java.util.List<?>) page0.get("items")).size());

        Map<String, Object> page1 = animalService.getAnimalsPaged(null, null, null, 1, 2);
        assertEquals(1, ((java.util.List<?>) page1.get("items")).size());

        Map<String, Object> filtered = animalService.getAnimalsPaged("Hereford", null, null, 0, 10);
        assertEquals(1L, ((Number) filtered.get("total")).longValue());
        assertEquals(1, ((java.util.List<?>) filtered.get("items")).size());
    }
}
