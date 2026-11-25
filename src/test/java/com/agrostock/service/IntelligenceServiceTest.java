package com.agrostock.service;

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
class IntelligenceServiceTest {

    private SingleConnectionDataSource dataSource;
    private JdbcClient jdbcClient;
    private IntelligenceService intelligenceService;

    @BeforeEach
    void setUp() {
        dataSource = new SingleConnectionDataSource("jdbc:sqlite::memory:", true);
        jdbcClient = JdbcClient.create(dataSource);

        // Crear tablas necesarias
        jdbcClient.sql("CREATE TABLE paddocks (id TEXT PRIMARY KEY, name TEXT NOT NULL, hectares REAL NOT NULL, status TEXT, created_at TEXT)").update();
        jdbcClient.sql("CREATE TABLE livestock_categories (id TEXT PRIMARY KEY, name TEXT NOT NULL, target_gender TEXT, average_weight_kg REAL)").update();
        jdbcClient.sql("CREATE TABLE livestock_batches (id TEXT PRIMARY KEY, paddock_id TEXT, category_id TEXT, name TEXT NOT NULL, head_count INTEGER NOT NULL, average_weight_kg REAL)").update();
        jdbcClient.sql("CREATE TABLE individual_animals (id TEXT PRIMARY KEY, tag_number TEXT UNIQUE, batch_id TEXT, category_id TEXT, paddock_id TEXT, name TEXT, breed TEXT, gender TEXT, weight_kg REAL, target_weight_kg REAL, slaughter_target_date TEXT, status TEXT DEFAULT 'activo')").update();
        jdbcClient.sql("CREATE TABLE animal_events (id TEXT PRIMARY KEY, animal_id TEXT, event_type TEXT, event_date TEXT, weight_kg REAL, supply_id TEXT, operator_name TEXT, description TEXT, created_at TEXT)").update();
        jdbcClient.sql("CREATE TABLE livestock_movements (id TEXT PRIMARY KEY, batch_id TEXT, movement_type TEXT, quantity INTEGER, origin_paddock_id TEXT, destination_paddock_id TEXT, movement_date TEXT)").update();
        jdbcClient.sql("CREATE TABLE supplies (id TEXT PRIMARY KEY, name TEXT, supply_type TEXT, unit_of_measure TEXT, min_stock_alert REAL, withdrawal_days INTEGER, unit_cost REAL DEFAULT 0.0)").update();
        jdbcClient.sql("CREATE TABLE health_events (id TEXT PRIMARY KEY, batch_id TEXT, supply_id TEXT, application_date TEXT, withdrawal_end_date TEXT, heads_treated INTEGER)").update();

        intelligenceService = new IntelligenceService(jdbcClient);
    }

    @AfterEach
    void tearDown() {
        if (dataSource != null) dataSource.destroy();
    }

    @Test
    @DisplayName("Debe calcular proyecciones de salida a faena y consumo diario de materia seca")
    void testSlaughterProjections() {
        // Registrar animal con 390 kg y objetivo 420 kg
        jdbcClient.sql("""
            INSERT INTO individual_animals (id, tag_number, weight_kg, target_weight_kg, status)
            VALUES ('anim-1', 'TAG-999', 390.0, 420.0, 'activo')
        """).update();

        // 2 pesajes para calcular GDP: día -20 pesó 375 kg, hoy pesa 390 kg (15 kg en 20 días = 0.75 kg/d)
        LocalDate today = LocalDate.now();
        jdbcClient.sql("""
            INSERT INTO animal_events (id, animal_id, event_type, event_date, weight_kg)
            VALUES ('ev-1', 'anim-1', 'pesaje', ?, 375.0)
        """).params(today.minusDays(20).toString()).update();

        jdbcClient.sql("""
            INSERT INTO animal_events (id, animal_id, event_type, event_date, weight_kg)
            VALUES ('ev-2', 'anim-1', 'pesaje', ?, 390.0)
        """).params(today.toString()).update();

        Map<String, Object> result = intelligenceService.getSlaughterProjections();

        assertNotNull(result);
        assertEquals(1, ((Number) result.get("total_evaluated_animals")).intValue());
        assertEquals(1, ((Number) result.get("total_in_fattening")).intValue());
        assertEquals(30.0, ((Number) result.get("total_kg_remaining_to_target")).doubleValue());

        List<Map<String, Object>> projs = (List<Map<String, Object>>) result.get("projections");
        assertEquals(1, projs.size());
        Map<String, Object> p1 = projs.get(0);
        assertEquals(0.75, ((Number) p1.get("gdp_kg_day")).doubleValue());
        // Faltan 30 kg / 0.75 kg/d = 40 días
        assertEquals(40L, ((Number) p1.get("days_to_slaughter")).longValue());
        assertTrue(((Number) p1.get("daily_intake_kg_dm")).doubleValue() > 10.0);
    }

    @Test
    @DisplayName("Debe detectar anomalía clínica cuando un animal sufre pérdida de peso")
    void testSlaughterProjections_DetectWeightLossAnomaly() {
        jdbcClient.sql("""
            INSERT INTO individual_animals (id, tag_number, weight_kg, target_weight_kg, status)
            VALUES ('anim-sick', 'TAG-SICK', 320.0, 420.0, 'activo')
        """).update();

        LocalDate today = LocalDate.now();
        // Pesaje previo 335 kg, hoy 320 kg (perdió 15 kg en 15 días = -1.0 kg/d)
        jdbcClient.sql("INSERT INTO animal_events (id, animal_id, event_type, event_date, weight_kg) VALUES ('ev-prev', 'anim-sick', 'pesaje', ?, 335.0)")
                .param(today.minusDays(15).toString()).update();
        jdbcClient.sql("INSERT INTO animal_events (id, animal_id, event_type, event_date, weight_kg) VALUES ('ev-now', 'anim-sick', 'pesaje', ?, 320.0)")
                .param(today.toString()).update();

        Map<String, Object> result = intelligenceService.getSlaughterProjections();

        assertEquals(1, ((Number) result.get("total_anomalies")).intValue());
        List<Map<String, Object>> anomalies = (List<Map<String, Object>>) result.get("anomalies");
        assertEquals(1, anomalies.size());
        assertEquals("TAG-SICK", anomalies.get(0).get("tag_number"));
        assertEquals("Pérdida de Peso", anomalies.get(0).get("type"));
    }

    @Test
    @DisplayName("Debe sugerir rotación agronómica desde potrero sobrepastoreado a potrero descansado")
    void testPastureRotationAdvice() {
        // Potrero 1: Ocupado hace 18 días (sobrepastoreo crítico)
        jdbcClient.sql("INSERT INTO paddocks (id, name, hectares, status) VALUES ('p1', 'Potrero Ocupado', 100.0, 'en_uso')").update();
        jdbcClient.sql("INSERT INTO livestock_categories (id, name, target_gender, average_weight_kg) VALUES ('c1', 'Novillo', 'macho', 400.0)").update();
        jdbcClient.sql("INSERT INTO livestock_batches (id, paddock_id, category_id, name, head_count, average_weight_kg) VALUES ('b1', 'p1', 'c1', 'Tropa 1', 100, 400.0)").update();

        LocalDate today = LocalDate.now();
        jdbcClient.sql("INSERT INTO livestock_movements (id, batch_id, movement_type, quantity, destination_paddock_id, movement_date) VALUES ('m1', 'b1', 'ingreso', 100, 'p1', ?)")
                .param(today.minusDays(18).toString()).update();

        // Potrero 2: En descanso hace 35 días (score de rebrote excelente)
        jdbcClient.sql("INSERT INTO paddocks (id, name, hectares, status) VALUES ('p2', 'Potrero Descansado', 120.0, 'en_descanso')").update();
        jdbcClient.sql("INSERT INTO livestock_movements (id, batch_id, movement_type, quantity, origin_paddock_id, movement_date) VALUES ('m2', 'b1', 'salida', 100, 'p2', ?)")
                .param(today.minusDays(35).toString()).update();

        Map<String, Object> result = intelligenceService.getPastureRotationAdvice();

        assertNotNull(result);
        List<Map<String, Object>> recs = (List<Map<String, Object>>) result.get("rotation_recommendations");
        assertFalse(recs.isEmpty());

        Map<String, Object> firstRec = recs.get(0);
        assertEquals("alta", firstRec.get("priority"));
        assertEquals("Potrero Ocupado", firstRec.get("origin_paddock"));
        assertEquals("Potrero Descansado", firstRec.get("destination_paddock"));
        assertEquals(95, ((Number) firstRec.get("destination_score")).intValue());
    }

    @Test
    @DisplayName("Debe devolver INSUFFICIENT_DATA cuando un animal tiene menos de 2 pesajes reales")
    void testSlaughterProjections_InsufficientDataWithoutTwoWeighings() {
        jdbcClient.sql("""
            INSERT INTO individual_animals (id, tag_number, weight_kg, target_weight_kg, status)
            VALUES ('anim-nodata', 'TAG-NODATA', 310.0, 420.0, 'activo')
        """).update();

        Map<String, Object> result = intelligenceService.getSlaughterProjections();
        List<Map<String, Object>> projs = (List<Map<String, Object>>) result.get("projections");
        assertEquals(1, projs.size());
        Map<String, Object> p = projs.get(0);

        assertEquals("INSUFFICIENT_DATA", p.get("status_code"));
        assertNull(p.get("gdp_kg_day"));
        assertNull(p.get("days_to_slaughter"));
        assertNull(p.get("projected_slaughter_date"));
    }

    @Test
    @DisplayName("auditDispatchTroup no debe sugerir sustitutos provenientes de lotes con carencia activa")
    void testAuditDispatchTroup_ExcludesSubstitutesWithActiveWithdrawal() {
        LocalDate today = LocalDate.now();
        jdbcClient.sql("INSERT INTO paddocks (id, name, hectares, status) VALUES ('p1', 'Potrero 1', 50.0, 'en_uso')").update();
        jdbcClient.sql("INSERT INTO paddocks (id, name, hectares, status) VALUES ('p2', 'Potrero 2', 50.0, 'en_uso')").update();
        jdbcClient.sql("INSERT INTO paddocks (id, name, hectares, status) VALUES ('p3', 'Potrero 3', 50.0, 'en_uso')").update();
        jdbcClient.sql("INSERT INTO livestock_categories (id, name) VALUES ('c1', 'Novillo')").update();
        jdbcClient.sql("INSERT INTO supplies (id, name, withdrawal_days) VALUES ('s1', 'Ivermectina', 35)").update();

        // Lote bloqueado (b1), Lote sustituto TAMBIÉN en carencia (b2), Lote sustituto LIMPIO (b3)
        jdbcClient.sql("INSERT INTO livestock_batches (id, paddock_id, category_id, name, head_count) VALUES ('b1', 'p1', 'c1', 'Lote Bloqueado', 10)").update();
        jdbcClient.sql("INSERT INTO livestock_batches (id, paddock_id, category_id, name, head_count) VALUES ('b2', 'p2', 'c1', 'Lote Tambien Medicado', 10)").update();
        jdbcClient.sql("INSERT INTO livestock_batches (id, paddock_id, category_id, name, head_count) VALUES ('b3', 'p3', 'c1', 'Lote Limpio', 10)").update();

        jdbcClient.sql("INSERT INTO health_events (id, batch_id, supply_id, application_date, withdrawal_end_date, heads_treated) VALUES ('h1', 'b1', 's1', ?, ?, 10)")
                .params(today.minusDays(5).toString(), today.plusDays(20).toString()).update();
        jdbcClient.sql("INSERT INTO health_events (id, batch_id, supply_id, application_date, withdrawal_end_date, heads_treated) VALUES ('h2', 'b2', 's1', ?, ?, 10)")
                .params(today.minusDays(2).toString(), today.plusDays(25).toString()).update();

        jdbcClient.sql("INSERT INTO individual_animals (id, tag_number, batch_id, category_id, weight_kg, status) VALUES ('a1', 'TAG-1', 'b1', 'c1', 420.0, 'activo')").update();
        jdbcClient.sql("INSERT INTO individual_animals (id, tag_number, batch_id, category_id, weight_kg, status) VALUES ('a2', 'TAG-SICK-SUB', 'b2', 'c1', 430.0, 'activo')").update();
        jdbcClient.sql("INSERT INTO individual_animals (id, tag_number, batch_id, category_id, weight_kg, status) VALUES ('a3', 'TAG-CLEAN-SUB', 'b3', 'c1', 435.0, 'activo')").update();

        Map<String, Object> audit = intelligenceService.auditDispatchTroup("b1");
        assertEquals(true, audit.get("has_active_withdrawal"));
        List<Map<String, Object>> substitutes = (List<Map<String, Object>>) audit.get("suggested_clean_substitutes");
        assertEquals(1, substitutes.size());
        assertEquals("TAG-CLEAN-SUB", substitutes.get(0).get("tag_number"));
    }

    @Test
    @DisplayName("Debe calcular EV fisiológico diferenciando vaca lactando, vaca seca y ternero")
    void testCalculatePhysiologicalEvPerHead() {
        double evLactando = IntelligenceService.calculatePhysiologicalEvPerHead("Vaca de Cría", "vaca_lactando", 420.0);
        double evSeca = IntelligenceService.calculatePhysiologicalEvPerHead("Vaca de Cría", "vaca_seca", 420.0);
        double evTernero = IntelligenceService.calculatePhysiologicalEvPerHead("Ternero", "general", 180.0);

        assertTrue(evLactando >= 1.10, "Vaca lactando debe superar 1.10 EV, obtenido: " + evLactando);
        assertTrue(evSeca <= 0.80, "Vaca seca debe ser <= 0.80 EV, obtenido: " + evSeca);
        assertTrue(evLactando > evSeca);
        assertEquals(0.60, evTernero, 0.05);
    }

    @Test
    @DisplayName("Debe ajustar rotación dinámicamente según tipo de pastura y oferta forrajera (kg MS/ha)")
    void testDynamicRotationAdvice_ForageTypeAndBiomass() {
        jdbcClient.sql("ALTER TABLE paddocks ADD COLUMN forage_type TEXT DEFAULT 'campo_natural'").update();
        jdbcClient.sql("ALTER TABLE paddocks ADD COLUMN estimated_biomass_kg_dm_ha REAL DEFAULT 1800.0").update();
        jdbcClient.sql("ALTER TABLE paddocks ADD COLUMN min_residual_kg_dm_ha REAL DEFAULT 800.0").update();
        jdbcClient.sql("ALTER TABLE paddocks ADD COLUMN max_grazing_days INTEGER").update();
        jdbcClient.sql("ALTER TABLE paddocks ADD COLUMN min_rest_days INTEGER").update();
        jdbcClient.sql("ALTER TABLE livestock_batches ADD COLUMN physiological_state TEXT DEFAULT 'general'").update();

        // Potrero de Alfalfa con baja biomasa remanente y solo 8 días de pastoreo (< 14d fijos antiguos)
        jdbcClient.sql("""
            INSERT INTO paddocks (id, name, hectares, status, forage_type, estimated_biomass_kg_dm_ha, min_residual_kg_dm_ha)
            VALUES ('p-alf', 'Potrero Alfalfa', 50.0, 'en_uso', 'alfalfa', 1050.0, 950.0)
        """).update();
        jdbcClient.sql("INSERT INTO livestock_categories (id, name) VALUES ('c-vaca', 'Vaca de Cría')").update();
        jdbcClient.sql("""
            INSERT INTO livestock_batches (id, paddock_id, category_id, name, head_count, average_weight_kg, physiological_state)
            VALUES ('b-vacas', 'p-alf', 'c-vaca', 'Rodeo Cría Lactando', 45, 420.0, 'vaca_lactando')
        """).update();

        LocalDate today = LocalDate.now();
        jdbcClient.sql("INSERT INTO livestock_movements (id, batch_id, movement_type, quantity, destination_paddock_id, movement_date) VALUES ('m-alf', 'b-vacas', 'ingreso', 45, 'p-alf', ?)")
                .param(today.minusDays(8).toString()).update();

        // Potrero en descanso con 28 días sobre alfalfa
        jdbcClient.sql("""
            INSERT INTO paddocks (id, name, hectares, status, forage_type, estimated_biomass_kg_dm_ha, min_residual_kg_dm_ha)
            VALUES ('p-rest', 'Potrero Consociado', 60.0, 'en_descanso', 'pastura_consociada', 2500.0, 900.0)
        """).update();
        jdbcClient.sql("INSERT INTO livestock_movements (id, batch_id, movement_type, quantity, origin_paddock_id, movement_date) VALUES ('m-rest', 'b-vacas', 'salida', 45, 'p-rest', ?)")
                .param(today.minusDays(28).toString()).update();

        Map<String, Object> advice = intelligenceService.getPastureRotationAdvice();
        assertNotNull(advice.get("season"));
        List<Map<String, Object>> occupied = (List<Map<String, Object>>) advice.get("occupied_paddocks");
        assertEquals(1, occupied.size());
        Map<String, Object> alf = occupied.get(0);
        assertEquals("alfalfa", alf.get("forage_type"));
        assertEquals("CRÍTICA", alf.get("urgency"));
        assertTrue(((Number) alf.get("stocking_ev_ha")).doubleValue() > 1.0, "Debe reflejar carga EV fisiológica de vacas lactando");

        List<Map<String, Object>> recs = (List<Map<String, Object>>) advice.get("rotation_recommendations");
        assertFalse(recs.isEmpty());
        assertEquals("alta", recs.get(0).get("priority"));
    }
}
