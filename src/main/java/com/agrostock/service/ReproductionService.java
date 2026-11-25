package com.agrostock.service;

import com.agrostock.dto.BreedingSeasonCreate;
import com.agrostock.dto.PregnancyCheckCreate;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.time.LocalDate;
import java.util.*;

@Service
public class ReproductionService {

    private static final Set<String> VALID_RESULTS = Set.of("cabeza", "cuerpo", "cola", "vacia");

    private final JdbcClient jdbcClient;

    public ReproductionService(JdbcClient jdbcClient) {
        this.jdbcClient = jdbcClient;
    }

    public List<Map<String, Object>> getAllSeasons() {
        List<Map<String, Object>> seasons = jdbcClient.sql("""
            SELECT bs.*,
                   lb.name as female_batch_name,
                   lb.head_count as female_head_count,
                   p.name as paddock_name
            FROM breeding_seasons bs
            LEFT JOIN livestock_batches lb ON bs.female_batch_id = lb.id
            LEFT JOIN paddocks p ON lb.paddock_id = p.id
            ORDER BY bs.start_date DESC, bs.created_at DESC
        """).query().listOfRows();

        List<Map<String, Object>> result = new ArrayList<>();
        for (Map<String, Object> s : seasons) {
            Map<String, Object> row = new HashMap<>(s);
            String seasonId = (String) s.get("id");
            List<Map<String, Object>> bulls = jdbcClient.sql("""
                SELECT bsb.animal_id, bsb.tag_number, a.name, a.breed
                FROM breeding_season_bulls bsb
                LEFT JOIN individual_animals a ON bsb.animal_id = a.id
                WHERE bsb.breeding_season_id = ?
                ORDER BY bsb.tag_number ASC
            """).param(seasonId).query().listOfRows();
            row.put("bulls", bulls);
            result.add(row);
        }
        return result;
    }

    @Transactional
    public Map<String, Object> createSeason(BreedingSeasonCreate dto) {
        if (dto == null || dto.name() == null || dto.name().isBlank()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "El nombre del entore/servicio es obligatorio");
        }
        if (dto.female_batch_id() == null || dto.female_batch_id().isBlank()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Debe seleccionar un lote de vientres");
        }
        if (dto.start_date() == null || dto.start_date().isBlank()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "La fecha de inicio del servicio es obligatoria");
        }

        String venerealStatus = (dto.venereal_test_status() != null && !dto.venereal_test_status().isBlank())
                ? dto.venereal_test_status().trim().toLowerCase()
                : "pendiente";

        if ("positivo_bloqueado".equals(venerealStatus)) {
            throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY,
                    "BLOQUEO REPRODUCTIVO: No se puede iniciar entore con raspaje venéreo POSITIVO (Campylobacter/Tritrichomonas).");
        }

        Optional<Map<String, Object>> batchOpt = jdbcClient.sql("SELECT id, name FROM livestock_batches WHERE id = ?")
                .param(dto.female_batch_id()).query().listOfRows().stream().findFirst();
        if (batchOpt.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Lote de vientres no encontrado");
        }

        List<String> bullIds = dto.bull_animal_ids() == null ? List.of() : dto.bull_animal_ids().stream()
                .filter(id -> id != null && !id.isBlank()).distinct().toList();

        int bullCount = dto.bull_count() != null && dto.bull_count() > 0
                ? dto.bull_count()
                : bullIds.size();

        String serviceType = (dto.service_type() != null && !dto.service_type().isBlank())
                ? dto.service_type().trim().toLowerCase()
                : "servicio_natural";

        String seasonId = UUID.randomUUID().toString();
        jdbcClient.sql("""
            INSERT INTO breeding_seasons (
                id, name, female_batch_id, start_date, end_date, service_type,
                bull_count, venereal_test_status, venereal_test_date, status, notes
            ) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, 'activo', ?)
        """).params(
                seasonId,
                dto.name().trim(),
                dto.female_batch_id(),
                dto.start_date().trim(),
                dto.end_date(),
                serviceType,
                bullCount,
                venerealStatus,
                dto.venereal_test_date(),
                dto.notes()
        ).update();

        for (String bullId : bullIds) {
            Optional<Map<String, Object>> bullOpt = jdbcClient.sql("SELECT id, tag_number FROM individual_animals WHERE id = ? OR tag_number = ? LIMIT 1")
                    .params(bullId, bullId).query().listOfRows().stream().findFirst();
            if (bullOpt.isPresent()) {
                jdbcClient.sql("""
                    INSERT INTO breeding_season_bulls (id, breeding_season_id, animal_id, tag_number)
                    VALUES (?, ?, ?, ?)
                """).params(UUID.randomUUID().toString(), seasonId, bullOpt.get().get("id"), bullOpt.get().get("tag_number")).update();
            }
        }

        return Map.of(
                "id", seasonId,
                "status", "success",
                "venereal_test_status", venerealStatus,
                "bull_count", bullCount
        );
    }

    public Map<String, Object> updateVenerealStatus(String seasonId, Map<String, String> payload) {
        String newStatus = payload != null ? payload.get("venereal_test_status") : null;
        if (newStatus == null || newStatus.isBlank()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Debe indicar venereal_test_status");
        }
        String cleanStatus = newStatus.trim().toLowerCase();
        String testDate = payload.get("venereal_test_date");
        String seasonStatus = "positivo_bloqueado".equals(cleanStatus) ? "bloqueado" : "activo";

        int updated = jdbcClient.sql("""
            UPDATE breeding_seasons
            SET venereal_test_status = ?,
                venereal_test_date = COALESCE(?, venereal_test_date, date('now', 'localtime')),
                status = ?
            WHERE id = ?
        """).params(cleanStatus, testDate, seasonStatus, seasonId).update();

        if (updated == 0) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Entore/servicio no encontrado");
        }

        return Map.of("id", seasonId, "status", "success", "venereal_test_status", cleanStatus, "season_status", seasonStatus);
    }

    public List<Map<String, Object>> getAllPregnancyChecks() {
        return jdbcClient.sql("""
            SELECT pc.*,
                   bs.name as season_name,
                   lb.name as batch_name,
                   a.tag_number as animal_tag,
                   a.name as animal_name
            FROM pregnancy_checks pc
            LEFT JOIN breeding_seasons bs ON pc.breeding_season_id = bs.id
            LEFT JOIN livestock_batches lb ON pc.batch_id = lb.id
            LEFT JOIN individual_animals a ON pc.animal_id = a.id
            ORDER BY pc.check_date DESC, pc.created_at DESC
        """).query().listOfRows();
    }

    @Transactional
    public Map<String, Object> recordPregnancyCheck(PregnancyCheckCreate dto) {
        if (dto == null || dto.result() == null || dto.result().isBlank()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "El resultado del tacto/ecografía es obligatorio");
        }
        String resultClean = dto.result().trim().toLowerCase();
        if (!VALID_RESULTS.contains(resultClean)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "Resultado inválido. Usar: cabeza, cuerpo, cola o vacia");
        }

        String checkDate = (dto.check_date() != null && !dto.check_date().isBlank())
                ? dto.check_date().trim()
                : LocalDate.now().toString();

        String batchId = dto.batch_id();
        String animalId = null;
        if (dto.animal_id() != null && !dto.animal_id().isBlank()) {
            Optional<Map<String, Object>> aOpt = jdbcClient.sql("SELECT id, batch_id FROM individual_animals WHERE id = ? OR tag_number = ? LIMIT 1")
                    .params(dto.animal_id(), dto.animal_id()).query().listOfRows().stream().findFirst();
            if (aOpt.isEmpty()) {
                throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Animal no encontrado para el tacto");
            }
            animalId = (String) aOpt.get().get("id");
            if (batchId == null || batchId.isBlank()) {
                batchId = (String) aOpt.get().get("batch_id");
            }
        }

        int headsChecked = (animalId != null)
                ? 1
                : (dto.heads_checked() != null && dto.heads_checked() > 0 ? dto.heads_checked() : 1);

        String checkId = UUID.randomUUID().toString();
        jdbcClient.sql("""
            INSERT INTO pregnancy_checks (
                id, breeding_season_id, batch_id, animal_id, check_date, result, heads_checked, operator_name, notes
            ) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)
        """).params(
                checkId,
                (dto.breeding_season_id() != null && !dto.breeding_season_id().isBlank()) ? dto.breeding_season_id() : null,
                (batchId != null && !batchId.isBlank()) ? batchId : null,
                animalId,
                checkDate,
                resultClean,
                headsChecked,
                dto.operator_name() != null ? dto.operator_name() : "Veterinario",
                dto.notes()
        ).update();

        // Actualizar ficha individual si corresponde
        if (animalId != null) {
            String newRepro = "vacia".equals(resultClean) ? "vacia" : "prenada";
            try {
                jdbcClient.sql("""
                    UPDATE individual_animals
                    SET reproductive_status = ?, pregnancy_stage = ?, updated_at = datetime('now', 'localtime')
                    WHERE id = ?
                """).params(newRepro, resultClean, animalId).update();
            } catch (Exception ex) {
                jdbcClient.sql("""
                    UPDATE individual_animals
                    SET reproductive_status = ?, updated_at = datetime('now', 'localtime')
                    WHERE id = ?
                """).params(newRepro, animalId).update();
            }

            jdbcClient.sql("""
                INSERT INTO animal_events (id, animal_id, event_type, event_date, operator_name, description)
                VALUES (?, ?, 'tacto', ?, ?, ?)
            """).params(
                    UUID.randomUUID().toString(),
                    animalId,
                    checkDate,
                    dto.operator_name() != null ? dto.operator_name() : "Veterinario",
                    "Tacto/Ecografía: " + resultClean.toUpperCase() + (dto.notes() != null ? " — " + dto.notes() : "")
            ).update();
        }

        return Map.of(
                "id", checkId,
                "status", "success",
                "result", resultClean,
                "heads_checked", headsChecked
        );
    }

    public Map<String, Object> getMetrics() {
        List<Map<String, Object>> checks = jdbcClient.sql("""
            SELECT result, COALESCE(SUM(heads_checked), 0) as heads
            FROM pregnancy_checks
            GROUP BY result
        """).query().listOfRows();

        long cabeza = 0, cuerpo = 0, cola = 0, vacia = 0;
        for (Map<String, Object> row : checks) {
            String res = String.valueOf(row.get("result")).toLowerCase();
            long count = ((Number) row.get("heads")).longValue();
            switch (res) {
                case "cabeza" -> cabeza += count;
                case "cuerpo" -> cuerpo += count;
                case "cola" -> cola += count;
                case "vacia" -> vacia += count;
                default -> {}
            }
        }

        long pregnant = cabeza + cuerpo + cola;
        long totalChecked = pregnant + vacia;
        double pregnancyRate = totalChecked > 0
                ? Math.round((pregnant * 1000.0) / totalChecked) / 10.0
                : 0.0;

        long calvings = 0;
        long weaned = 0;
        try {
            Long c = jdbcClient.sql("SELECT COALESCE(SUM(quantity), 0) FROM livestock_movements WHERE movement_type = 'nacimiento' AND quantity > 0")
                    .query(Long.class).single();
            calvings = c != null ? c : 0L;
            Long w = jdbcClient.sql("SELECT COALESCE(SUM(quantity), 0) FROM livestock_movements WHERE movement_type = 'destete' AND quantity > 0")
                    .query(Long.class).single();
            weaned = w != null ? w : 0L;
        } catch (Exception ignored) {}

        long activeSeasons = jdbcClient.sql("SELECT COUNT(*) FROM breeding_seasons WHERE status = 'activo'")
                .query(Long.class).single();

        double calvingRate = pregnant > 0 ? Math.round((calvings * 1000.0) / pregnant) / 10.0 : 0.0;
        double weaningRate = pregnant > 0 ? Math.round((weaned * 1000.0) / pregnant) / 10.0 : 0.0;

        Map<String, Object> metrics = new LinkedHashMap<>();
        metrics.put("active_seasons_count", activeSeasons);
        metrics.put("total_checked_heads", totalChecked);
        metrics.put("pregnant_heads", pregnant);
        metrics.put("empty_heads", vacia);
        metrics.put("cabeza_heads", cabeza);
        metrics.put("cuerpo_heads", cuerpo);
        metrics.put("cola_heads", cola);
        metrics.put("pregnancy_rate_pct", pregnancyRate);
        metrics.put("calvings_count", calvings);
        metrics.put("weaned_count", weaned);
        metrics.put("calving_rate_pct", calvingRate);
        metrics.put("weaning_rate_pct", weaningRate);
        return metrics;
    }
}
