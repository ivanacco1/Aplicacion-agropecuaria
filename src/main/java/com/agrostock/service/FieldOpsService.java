package com.agrostock.service;

import com.agrostock.dto.InfrastructureAssetCreate;
import com.agrostock.dto.RainfallRecordCreate;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

import java.time.LocalDate;
import java.util.*;

@Service
public class FieldOpsService {

    private static final Set<String> VALID_CONDITIONS = Set.of("operativo", "requiere_atencion", "fuera_de_servicio");

    private final JdbcClient jdbcClient;

    public FieldOpsService(JdbcClient jdbcClient) {
        this.jdbcClient = jdbcClient;
    }

    // ==================== PLUVIOMETRÍA ====================

    public Map<String, Object> getRainfallSummary() {
        List<Map<String, Object>> records;
        try {
            records = jdbcClient.sql("""
                SELECT rr.*, p.name as paddock_name, e.name as establishment_name
                FROM rainfall_records rr
                LEFT JOIN paddocks p ON rr.paddock_id = p.id
                LEFT JOIN establishments e ON rr.establishment_id = e.id
                ORDER BY rr.record_date DESC, rr.created_at DESC
            """).query().listOfRows();
        } catch (Exception e) {
            records = List.of();
        }

        LocalDate today = LocalDate.now();
        String last30Str = today.minusDays(30).toString();
        String currentMonthPrefix = today.toString().substring(0, 7);
        String currentYearPrefix = today.toString().substring(0, 4);

        double last30Mm = 0.0;
        double currentMonthMm = 0.0;
        double currentYearMm = 0.0;
        Map<String, Double> monthlyMap = new TreeMap<>();

        for (Map<String, Object> r : records) {
            double mm = r.get("millimeters") != null ? ((Number) r.get("millimeters")).doubleValue() : 0.0;
            String recDate = r.get("record_date") != null ? String.valueOf(r.get("record_date")) : "";
            if (recDate.compareTo(last30Str) >= 0) {
                last30Mm += mm;
            }
            if (recDate.startsWith(currentMonthPrefix)) {
                currentMonthMm += mm;
            }
            if (recDate.startsWith(currentYearPrefix)) {
                currentYearMm += mm;
            }
            if (recDate.length() >= 7) {
                monthlyMap.merge(recDate.substring(0, 7), mm, Double::sum);
            }
        }

        List<Map<String, Object>> monthlyTotals = new ArrayList<>();
        for (Map.Entry<String, Double> e : monthlyMap.entrySet()) {
            monthlyTotals.add(Map.of(
                    "month", e.getKey(),
                    "millimeters", Math.round(e.getValue() * 10.0) / 10.0
            ));
        }

        Map<String, Object> result = new LinkedHashMap<>();
        result.put("last_30d_mm", Math.round(last30Mm * 10.0) / 10.0);
        result.put("current_month_mm", Math.round(currentMonthMm * 10.0) / 10.0);
        result.put("current_year_mm", Math.round(currentYearMm * 10.0) / 10.0);
        result.put("monthly_totals", monthlyTotals);
        result.put("records", records);
        return result;
    }

    public Map<String, Object> createRainfall(RainfallRecordCreate dto) {
        if (dto == null || dto.millimeters() == null || dto.millimeters() < 0) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Los milímetros de lluvia deben ser mayor o igual a 0");
        }
        String recDate = (dto.record_date() != null && !dto.record_date().isBlank())
                ? dto.record_date().trim()
                : LocalDate.now().toString();
        try {
            LocalDate.parse(recDate);
        } catch (Exception e) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Fecha inválida (usar YYYY-MM-DD)");
        }

        String id = UUID.randomUUID().toString();
        jdbcClient.sql("""
            INSERT INTO rainfall_records (id, establishment_id, paddock_id, record_date, millimeters, operator_name, notes)
            VALUES (?, ?, ?, ?, ?, ?, ?)
        """).params(
                id,
                (dto.establishment_id() != null && !dto.establishment_id().isBlank()) ? dto.establishment_id() : null,
                (dto.paddock_id() != null && !dto.paddock_id().isBlank()) ? dto.paddock_id() : null,
                recDate,
                dto.millimeters(),
                dto.operator_name() != null ? dto.operator_name() : "Personal de Campo",
                dto.notes()
        ).update();

        return Map.of("id", id, "status", "success", "record_date", recDate, "millimeters", dto.millimeters());
    }

    public Map<String, Object> deleteRainfall(String id) {
        int rows = jdbcClient.sql("DELETE FROM rainfall_records WHERE id = ?").param(id).update();
        if (rows == 0) throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Registro de lluvia no encontrado");
        return Map.of("id", id, "status", "success");
    }

    // ==================== INFRAESTRUCTURA Y MANTENIMIENTO ====================

    public Map<String, Object> getInfrastructureOverview(String paddockId) {
        List<Map<String, Object>> assets;
        try {
            if (paddockId != null && !paddockId.isBlank()) {
                assets = jdbcClient.sql("""
                    SELECT pi.*, p.name as paddock_name
                    FROM paddock_infrastructure pi
                    JOIN paddocks p ON pi.paddock_id = p.id
                    WHERE pi.paddock_id = ?
                    ORDER BY CASE pi.condition_status
                        WHEN 'fuera_de_servicio' THEN 0
                        WHEN 'requiere_atencion' THEN 1
                        ELSE 2 END ASC,
                        p.name ASC, pi.name ASC
                """).param(paddockId).query().listOfRows();
            } else {
                assets = jdbcClient.sql("""
                    SELECT pi.*, p.name as paddock_name
                    FROM paddock_infrastructure pi
                    JOIN paddocks p ON pi.paddock_id = p.id
                    ORDER BY CASE pi.condition_status
                        WHEN 'fuera_de_servicio' THEN 0
                        WHEN 'requiere_atencion' THEN 1
                        ELSE 2 END ASC,
                        p.name ASC, pi.name ASC
                """).query().listOfRows();
            }
        } catch (Exception e) {
            assets = List.of();
        }

        long outOfService = assets.stream().filter(a -> "fuera_de_servicio".equalsIgnoreCase(String.valueOf(a.get("condition_status")))).count();
        long attention = assets.stream().filter(a -> "requiere_atencion".equalsIgnoreCase(String.valueOf(a.get("condition_status")))).count();
        long operational = assets.size() - outOfService - attention;

        Map<String, Object> result = new LinkedHashMap<>();
        result.put("total_assets", assets.size());
        result.put("operational_count", operational);
        result.put("attention_count", attention);
        result.put("out_of_service_count", outOfService);
        result.put("assets", assets);
        return result;
    }

    public Map<String, Object> createInfrastructureAsset(InfrastructureAssetCreate dto) {
        if (dto == null || dto.paddock_id() == null || dto.paddock_id().isBlank()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Debe indicar el potrero");
        }
        if (dto.name() == null || dto.name().isBlank()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "El nombre del activo o reparación es obligatorio");
        }
        String condition = (dto.condition_status() != null && !dto.condition_status().isBlank())
                ? dto.condition_status().trim().toLowerCase()
                : "operativo";
        if (!VALID_CONDITIONS.contains(condition)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Estado inválido. Usar: operativo, requiere_atencion, fuera_de_servicio");
        }

        String assetType = (dto.asset_type() != null && !dto.asset_type().isBlank())
                ? dto.asset_type().trim().toLowerCase()
                : "aguada";
        String inspDate = (dto.last_inspection_date() != null && !dto.last_inspection_date().isBlank())
                ? dto.last_inspection_date().trim()
                : LocalDate.now().toString();
        String id = UUID.randomUUID().toString();

        jdbcClient.sql("""
            INSERT INTO paddock_infrastructure (
                id, paddock_id, asset_type, name, condition_status, last_inspection_date, reported_by, notes
            ) VALUES (?, ?, ?, ?, ?, ?, ?, ?)
        """).params(
                id,
                dto.paddock_id(),
                assetType,
                dto.name().trim(),
                condition,
                inspDate,
                dto.reported_by() != null ? dto.reported_by() : "Capataz de Campo",
                dto.notes()
        ).update();

        return Map.of("id", id, "status", "success", "condition_status", condition);
    }

    public Map<String, Object> updateInfrastructureAsset(String id, Map<String, String> payload) {
        String condition = payload != null ? payload.get("condition_status") : null;
        if (condition == null || !VALID_CONDITIONS.contains(condition.trim().toLowerCase())) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Estado inválido. Usar: operativo, requiere_atencion, fuera_de_servicio");
        }
        String cleanCondition = condition.trim().toLowerCase();
        String notes = payload.get("notes");
        String reportedBy = payload.getOrDefault("reported_by", "Personal de Campo");

        int updated = jdbcClient.sql("""
            UPDATE paddock_infrastructure
            SET condition_status = ?,
                last_inspection_date = date('now', 'localtime'),
                reported_by = ?,
                notes = COALESCE(?, notes),
                updated_at = datetime('now', 'localtime')
            WHERE id = ?
        """).params(cleanCondition, reportedBy, notes, id).update();

        if (updated == 0) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Activo de infraestructura no encontrado");
        }
        return Map.of("id", id, "status", "success", "condition_status", cleanCondition);
    }

    public Map<String, Object> deleteInfrastructureAsset(String id) {
        int rows = jdbcClient.sql("DELETE FROM paddock_infrastructure WHERE id = ?").param(id).update();
        if (rows == 0) throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Activo no encontrado");
        return Map.of("id", id, "status", "success");
    }
}
