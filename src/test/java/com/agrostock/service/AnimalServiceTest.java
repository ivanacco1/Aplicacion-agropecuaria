package com.agrostock.service;

import com.agrostock.dto.AnimalCreate;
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
                operator_name TEXT,
                description TEXT,
                created_at TEXT DEFAULT (datetime('now', 'localtime'))
            )
        """).update();

        jdbcClient.sql("CREATE TABLE livestock_batches (id TEXT PRIMARY KEY, name TEXT, paddock_id TEXT)").update();
        jdbcClient.sql("CREATE TABLE livestock_categories (id TEXT PRIMARY KEY, name TEXT)").update();
        jdbcClient.sql("CREATE TABLE paddocks (id TEXT PRIMARY KEY, name TEXT)").update();
        jdbcClient.sql("CREATE TABLE supplies (id TEXT PRIMARY KEY, name TEXT)").update();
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
}
