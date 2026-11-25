package com.agrostock.service;

import com.agrostock.dto.AnimalCreate;
import com.agrostock.dto.BatchReclassifyRequest;
import com.agrostock.dto.BreedingSeasonCreate;
import com.agrostock.dto.PregnancyCheckCreate;
import com.agrostock.dto.WeaningRequest;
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

import static org.junit.jupiter.api.Assertions.*;

class ReproductionServiceTest {

    private SingleConnectionDataSource dataSource;
    private JdbcClient jdbcClient;
    private ReproductionService reproductionService;
    private LivestockService livestockService;
    private AnimalService animalService;

    @BeforeEach
    void setUp() {
        dataSource = new SingleConnectionDataSource("jdbc:sqlite::memory:", true);
        jdbcClient = JdbcClient.create(dataSource);

        jdbcClient.sql("CREATE TABLE establishments (id TEXT PRIMARY KEY, name TEXT NOT NULL)").update();
        jdbcClient.sql("CREATE TABLE paddocks (id TEXT PRIMARY KEY, establishment_id TEXT, name TEXT NOT NULL, hectares REAL NOT NULL, status TEXT DEFAULT 'en_uso', forage_type TEXT DEFAULT 'campo_natural', estimated_biomass_kg_dm_ha REAL DEFAULT 1800.0, min_residual_kg_dm_ha REAL DEFAULT 800.0, max_grazing_days INTEGER, min_rest_days INTEGER, last_forage_assessment_date TEXT)").update();
        jdbcClient.sql("CREATE TABLE livestock_categories (id TEXT PRIMARY KEY, name TEXT NOT NULL, target_gender TEXT, average_weight_kg REAL DEFAULT 380.0)").update();
        jdbcClient.sql("CREATE TABLE livestock_batches (id TEXT PRIMARY KEY, paddock_id TEXT NOT NULL, category_id TEXT NOT NULL, name TEXT NOT NULL, head_count INTEGER NOT NULL, average_weight_kg REAL DEFAULT 0.0, physiological_state TEXT DEFAULT 'general', updated_at TEXT DEFAULT (datetime('now', 'localtime')))").update();
        jdbcClient.sql("CREATE TABLE livestock_movements (id TEXT PRIMARY KEY, batch_id TEXT, movement_type TEXT NOT NULL, quantity INTEGER NOT NULL, origin_paddock_id TEXT, destination_paddock_id TEXT, cause_reason TEXT, notes TEXT, movement_date TEXT DEFAULT (date('now', 'localtime')), created_at TEXT DEFAULT (datetime('now', 'localtime')))").update();
        jdbcClient.sql("CREATE TABLE supplies (id TEXT PRIMARY KEY, name TEXT, unit_of_measure TEXT DEFAULT 'ml', withdrawal_days INTEGER DEFAULT 0)").update();
        jdbcClient.sql("CREATE TABLE health_events (id TEXT PRIMARY KEY, batch_id TEXT, supply_id TEXT, application_date TEXT, withdrawal_end_date TEXT)").update();
        jdbcClient.sql("""
            CREATE TABLE individual_animals (
                id TEXT PRIMARY KEY, tag_number TEXT UNIQUE NOT NULL, batch_id TEXT, category_id TEXT, paddock_id TEXT,
                name TEXT, breed TEXT NOT NULL, gender TEXT NOT NULL, birth_date TEXT, weight_kg REAL DEFAULT 0.0,
                status TEXT DEFAULT 'activo', rfid_chip TEXT, notes TEXT, reproductive_status TEXT DEFAULT 'normal',
                insemination_date TEXT, expected_calving_date TEXT, slaughter_target_date TEXT,
                target_weight_kg REAL DEFAULT 420.0, mother_id TEXT, father_id TEXT, pregnancy_stage TEXT,
                created_at TEXT DEFAULT (datetime('now', 'localtime')), updated_at TEXT DEFAULT (datetime('now', 'localtime'))
            )
        """).update();
        jdbcClient.sql("""
            CREATE TABLE animal_events (
                id TEXT PRIMARY KEY, animal_id TEXT NOT NULL, event_type TEXT NOT NULL,
                event_date TEXT DEFAULT (date('now', 'localtime')), weight_kg REAL, supply_id TEXT,
                dose REAL, withdrawal_end_date TEXT, warehouse_id TEXT, operator_name TEXT, description TEXT,
                created_at TEXT DEFAULT (datetime('now', 'localtime'))
            )
        """).update();
        jdbcClient.sql("""
            CREATE TABLE breeding_seasons (
                id TEXT PRIMARY KEY, name TEXT NOT NULL, female_batch_id TEXT NOT NULL,
                start_date TEXT NOT NULL, end_date TEXT, service_type TEXT DEFAULT 'servicio_natural',
                bull_count INTEGER DEFAULT 0, venereal_test_status TEXT DEFAULT 'pendiente',
                venereal_test_date TEXT, status TEXT DEFAULT 'activo', notes TEXT,
                created_at TEXT DEFAULT (datetime('now', 'localtime'))
            )
        """).update();
        jdbcClient.sql("CREATE TABLE breeding_season_bulls (id TEXT PRIMARY KEY, breeding_season_id TEXT NOT NULL, animal_id TEXT NOT NULL, tag_number TEXT NOT NULL)").update();
        jdbcClient.sql("""
            CREATE TABLE pregnancy_checks (
                id TEXT PRIMARY KEY, breeding_season_id TEXT, batch_id TEXT, animal_id TEXT,
                check_date TEXT NOT NULL, result TEXT NOT NULL, heads_checked INTEGER DEFAULT 1,
                operator_name TEXT, notes TEXT, created_at TEXT DEFAULT (datetime('now', 'localtime'))
            )
        """).update();

        reproductionService = new ReproductionService(jdbcClient);
        livestockService = new LivestockService(jdbcClient);
        animalService = new AnimalService(jdbcClient);
    }

    @AfterEach
    void tearDown() {
        if (dataSource != null) {
            dataSource.destroy();
        }
    }

    @Test
    @DisplayName("Debe bloquear entore con HTTP 422 si raspaje venéreo de toros es positivo")
    void testCreateSeason_BlocksPositiveVenerealTest() {
        jdbcClient.sql("INSERT INTO paddocks (id, name, hectares) VALUES ('p1', 'Potrero Cría', 100.0)").update();
        jdbcClient.sql("INSERT INTO livestock_categories (id, name, target_gender) VALUES ('c-vaca', 'Vaca de Cría', 'hembra')").update();
        jdbcClient.sql("INSERT INTO livestock_batches (id, paddock_id, category_id, name, head_count) VALUES ('b-v', 'p1', 'c-vaca', 'Vientres 1', 80)").update();

        BreedingSeasonCreate blocked = new BreedingSeasonCreate(
                "Entore Fallido", "b-v", LocalDate.now().toString(), null,
                "servicio_natural", 3, "positivo_bloqueado", LocalDate.now().toString(), null, "Campylobacter +"
        );

        ResponseStatusException ex = assertThrows(ResponseStatusException.class, () -> reproductionService.createSeason(blocked));
        assertEquals(HttpStatus.UNPROCESSABLE_ENTITY, ex.getStatusCode());
    }

    @Test
    @DisplayName("Debe registrar tactos cabeza/cuerpo/cola/vacia, actualizar animal y calcular % Preñez")
    void testPregnancyChecksAndMetrics() {
        jdbcClient.sql("INSERT INTO paddocks (id, name, hectares) VALUES ('p1', 'Potrero Cría', 100.0)").update();
        jdbcClient.sql("INSERT INTO livestock_categories (id, name, target_gender) VALUES ('c-vaca', 'Vaca de Cría', 'hembra')").update();
        jdbcClient.sql("INSERT INTO livestock_batches (id, paddock_id, category_id, name, head_count) VALUES ('b-v', 'p1', 'c-vaca', 'Vientres A', 100)").update();
        jdbcClient.sql("INSERT INTO individual_animals (id, tag_number, batch_id, category_id, breed, gender) VALUES ('cow-1', 'VAC-01', 'b-v', 'c-vaca', 'Angus', 'hembra')").update();

        Map<String, Object> season = reproductionService.createSeason(new BreedingSeasonCreate(
                "Entore Primavera", "b-v", "2026-10-01", null, "servicio_natural", 4, "negativo_apto", "2026-09-20", null, null
        ));
        String seasonId = (String) season.get("id");

        // Tacto individual cabeza (1 cab) + masivos cuerpo (44 cab) + cola (35 cab) + vacia (20 cab) => 80% preñez
        reproductionService.recordPregnancyCheck(new PregnancyCheckCreate(seasonId, "b-v", "cow-1", "2027-02-15", "cabeza", 1, "Dra. Martínez", null));
        reproductionService.recordPregnancyCheck(new PregnancyCheckCreate(seasonId, "b-v", null, "2027-02-15", "cuerpo", 44, "Dra. Martínez", null));
        reproductionService.recordPregnancyCheck(new PregnancyCheckCreate(seasonId, "b-v", null, "2027-02-15", "cola", 35, "Dra. Martínez", null));
        reproductionService.recordPregnancyCheck(new PregnancyCheckCreate(seasonId, "b-v", null, "2027-02-15", "vacia", 20, "Dra. Martínez", null));

        Map<String, Object> cow = animalService.getAnimalById("cow-1");
        assertEquals("prenada", cow.get("reproductive_status"));
        assertEquals("cabeza", cow.get("pregnancy_stage"));

        Map<String, Object> metrics = reproductionService.getMetrics();
        assertEquals(100L, ((Number) metrics.get("total_checked_heads")).longValue());
        assertEquals(80L, ((Number) metrics.get("pregnant_heads")).longValue());
        assertEquals(20L, ((Number) metrics.get("empty_heads")).longValue());
        assertEquals(80.0, ((Number) metrics.get("pregnancy_rate_pct")).doubleValue(), 0.1);
    }

    @Test
    @DisplayName("Debe ejecutar destete guiado, pase de categoría y genealogía madre/padre")
    void testWeaningReclassifyAndGenealogy() {
        jdbcClient.sql("INSERT INTO paddocks (id, name, hectares) VALUES ('p-madres', 'Potrero Madres', 120.0)").update();
        jdbcClient.sql("INSERT INTO paddocks (id, name, hectares) VALUES ('p-destete', 'Potrero Destete', 60.0)").update();
        jdbcClient.sql("INSERT INTO livestock_categories (id, name, target_gender) VALUES ('c-vaca', 'Vaca de Cría', 'hembra')").update();
        jdbcClient.sql("INSERT INTO livestock_categories (id, name, target_gender) VALUES ('c-ternero', 'Ternero', 'macho')").update();
        jdbcClient.sql("INSERT INTO livestock_categories (id, name, target_gender) VALUES ('c-novillito', 'Novillito', 'macho')").update();

        jdbcClient.sql("INSERT INTO livestock_batches (id, paddock_id, category_id, name, head_count, physiological_state) VALUES ('b-m', 'p-madres', 'c-vaca', 'Rodeo Madres', 60, 'vaca_lactando')").update();

        // Genealogía madre + padre -> cría
        Map<String, Object> madre = animalService.createAnimal(new AnimalCreate(
                "MADRE-1", "b-m", "c-vaca", "p-madres", "Vaca Madre", "Angus", "hembra",
                "2022-09-01", 440.0, null, null, "lactando", null, null, null, 450.0
        ));
        Map<String, Object> padre = animalService.createAnimal(new AnimalCreate(
                "TORO-1", null, null, "p-madres", "Toro Padre", "Angus", "macho",
                "2021-08-01", 760.0, null, null, "normal", null, null, null, 800.0
        ));
        Map<String, Object> cria = animalService.createAnimal(new AnimalCreate(
                "CRIA-1", "b-m", "c-ternero", "p-madres", "Ternero 1", "Angus", "macho",
                "2026-08-15", 170.0, null, null, "normal", null, null, null, 420.0,
                (String) madre.get("id"), (String) padre.get("id"), null
        ));

        Map<String, Object> loadedCria = animalService.getAnimalById((String) cria.get("id"));
        assertEquals("MADRE-1", loadedCria.get("mother_tag"));
        assertEquals("TORO-1", loadedCria.get("father_tag"));

        // 1. Destete guiado de 50 terneros
        Map<String, Object> weaned = livestockService.weanBatch("b-m", new WeaningRequest(
                50, "p-destete", "c-ternero", "Destete 2026", 170.0, List.of((String) cria.get("id")), "Destete otoño"
        ));
        String weanedBatchId = (String) weaned.get("weaned_batch_id");
        assertEquals(50, ((Number) weaned.get("calf_count")).intValue());

        String motherState = jdbcClient.sql("SELECT physiological_state FROM livestock_batches WHERE id = 'b-m'").query(String.class).single();
        assertEquals("vaca_seca", motherState);

        // 2. Pase de categoría de Destete 2026 (Ternero -> Novillito)
        Map<String, Object> reclassified = livestockService.reclassifyBatch(weanedBatchId, new BatchReclassifyRequest(
                "c-novillito", 50, "Novillitos Recría 2026", "recria", List.of((String) cria.get("id")), "Pase anual"
        ));
        assertEquals("Novillito", reclassified.get("target_category_name"));

        Map<String, Object> criaAfter = animalService.getAnimalById((String) cria.get("id"));
        assertEquals("c-novillito", criaAfter.get("category_id"));
        assertEquals(weanedBatchId, criaAfter.get("batch_id"));
    }
}
