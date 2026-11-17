package com.agrostock.service;

import com.agrostock.dto.DispatchCreate;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.*;

@Service
public class DispatchService {

    private final JdbcClient jdbcClient;

    public DispatchService(JdbcClient jdbcClient) {
        this.jdbcClient = jdbcClient;
    }

    public Map<String, Object> checkBatchWithdrawal(String batchId) {
        LocalDate today = LocalDate.now();

        Optional<Map<String, Object>> active = jdbcClient.sql("""
            SELECT 
                he.application_date, he.withdrawal_end_date,
                s.name as medicine_name, s.withdrawal_days,
                lb.name as batch_name
            FROM health_events he
            JOIN supplies s ON he.supply_id = s.id
            JOIN livestock_batches lb ON he.batch_id = lb.id
            WHERE he.batch_id = ? AND he.withdrawal_end_date >= ?
            ORDER BY he.withdrawal_end_date DESC
            LIMIT 1
        """).params(batchId, today.toString()).query().listOfRows().stream().findFirst();

        Map<String, Object> result = new HashMap<>();
        if (active.isPresent()) {
            Map<String, Object> r = active.get();
            String endDateStr = (String) r.get("withdrawal_end_date");
            LocalDate endDate = LocalDate.parse(endDateStr);
            long daysLeft = Math.max(0, ChronoUnit.DAYS.between(today, endDate) + 1);

            result.put("has_active_withdrawal", true);
            result.put("days_left", daysLeft);
            result.put("withdrawal_end_date", endDateStr);
            result.put("medicine_name", r.get("medicine_name"));
            result.put("application_date", r.get("application_date"));
            result.put("warning_message", String.format(
                "¡ALERTA SANITARIA! Este lote recibió '%s' el %s. Período de carencia obligatorio hasta el %s (faltan %d días). NO APTO PARA FAENA INMEDIATA.",
                r.get("medicine_name"), r.get("application_date"), endDateStr, daysLeft
            ));
        } else {
            result.put("has_active_withdrawal", false);
            result.put("days_left", 0);
            result.put("withdrawal_end_date", null);
            result.put("medicine_name", null);
            result.put("warning_message", "Hacienda apta para traslado y faena. Sin períodos de carencia vigentes.");
        }

        return result;
    }

    public Map<String, Object> createDispatch(DispatchCreate dto) {
        if (dto.destination_name() == null || dto.destination_name().isBlank()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "El destino es obligatorio");
        }
        if (dto.truck_plate() == null || dto.truck_plate().isBlank()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "La patente del camión es obligatoria");
        }
        if (dto.driver_name() == null || dto.driver_name().isBlank()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "El nombre del chofer es obligatorio");
        }
        if (dto.head_count() == null || dto.head_count() <= 0) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "La cantidad de cabezas debe ser mayor a 0");
        }

        String categoryId = null;
        String originPaddockId = null;
        String batchName = "Hacienda General";
        int currentBatchCount = 0;

        if (dto.batch_id() != null && !dto.batch_id().isBlank()) {
            Optional<Map<String, Object>> batchOpt = jdbcClient.sql("""
                SELECT category_id, paddock_id, head_count, name
                FROM livestock_batches WHERE id = ?
            """).param(dto.batch_id()).query().listOfRows().stream().findFirst();

            if (batchOpt.isPresent()) {
                categoryId = (String) batchOpt.get().get("category_id");
                originPaddockId = (String) batchOpt.get().get("paddock_id");
                batchName = (String) batchOpt.get().get("name");
                currentBatchCount = ((Number) batchOpt.get().get("head_count")).intValue();

                if (dto.head_count() > currentBatchCount) {
                    throw new ResponseStatusException(HttpStatus.BAD_REQUEST, 
                        "No se pueden despachar " + dto.head_count() + " cabezas porque el lote tiene solo " + currentBatchCount);
                }
            }
        }

        // Verificación de carencia sanitaria
        Map<String, Object> withdrawalCheck = dto.batch_id() != null ? checkBatchWithdrawal(dto.batch_id()) : Map.of("has_active_withdrawal", false);
        boolean hasWithdrawal = Boolean.TRUE.equals(withdrawalCheck.get("has_active_withdrawal"));
        String warningText = hasWithdrawal ? (String) withdrawalCheck.get("warning_message") : "Hacienda con carencia sanitaria cumplida. Apta para faena.";

        // Generar número de guía oficial
        int currentYear = LocalDate.now().getYear();
        Integer existingCount = jdbcClient.sql("SELECT COUNT(*) FROM dispatch_notes WHERE dispatch_number LIKE ?")
                .param("GUIA-" + currentYear + "-%")
                .query(Integer.class)
                .single();
        int seq = (existingCount != null ? existingCount : 0) + 1;
        String dispatchNumber = String.format("GUIA-%d-%04d", currentYear, seq);

        String dispatchId = UUID.randomUUID().toString();
        double avgWeight = dto.average_weight_kg() != null ? dto.average_weight_kg() : 0.0;
        double totalWeight = Math.round(dto.head_count() * avgWeight * 100.0) / 100.0;

        jdbcClient.sql("""
            INSERT INTO dispatch_notes (
                id, dispatch_number, destination_type, destination_name, destination_locality,
                transport_name, driver_name, driver_dni, truck_plate, batch_id,
                category_id, origin_paddock_id, head_count, average_weight_kg, total_weight_kg,
                has_active_withdrawal, withdrawal_warning_text, operator_name, notes
            ) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
        """).params(
                dispatchId,
                dispatchNumber,
                dto.destination_type() != null ? dto.destination_type() : "frigorifico",
                dto.destination_name().trim(),
                dto.destination_locality(),
                dto.transport_name(),
                dto.driver_name().trim(),
                dto.driver_dni(),
                dto.truck_plate().trim().toUpperCase(),
                dto.batch_id(),
                categoryId,
                originPaddockId,
                dto.head_count(),
                avgWeight,
                totalWeight,
                hasWithdrawal ? 1 : 0,
                warningText,
                dto.operator_name(),
                dto.notes()
        ).update();

        // Si se seleccionó descontar del stock físico
        if (Boolean.TRUE.equals(dto.deduct_from_stock()) && dto.batch_id() != null) {
            jdbcClient.sql("UPDATE livestock_batches SET head_count = head_count - ?, updated_at = datetime('now', 'localtime') WHERE id = ?")
                    .params(dto.head_count(), dto.batch_id())
                    .update();

            String movementType = "frigorifico".equalsIgnoreCase(dto.destination_type()) ? "venta" : "traslado_externo";
            jdbcClient.sql("""
                INSERT INTO livestock_movements (id, batch_id, movement_type, quantity, origin_paddock_id, cause_reason, notes)
                VALUES (?, ?, ?, ?, ?, 'Despacho de hacienda', ?)
            """).params(
                    UUID.randomUUID().toString(),
                    dto.batch_id(),
                    movementType,
                    -dto.head_count(),
                    originPaddockId,
                    "Carga en camión s/ Guía " + dispatchNumber + " con destino a " + dto.destination_name()
            ).update();
        }

        return Map.of(
            "id", dispatchId,
            "dispatch_number", dispatchNumber,
            "status", "success",
            "has_active_withdrawal", hasWithdrawal,
            "warning_message", warningText
        );
    }

    public List<Map<String, Object>> getAllDispatches() {
        return jdbcClient.sql("""
            SELECT 
                d.*,
                lb.name as batch_name,
                lc.name as category_name,
                p.name as origin_paddock_name
            FROM dispatch_notes d
            LEFT JOIN livestock_batches lb ON d.batch_id = lb.id
            LEFT JOIN livestock_categories lc ON d.category_id = lc.id
            LEFT JOIN paddocks p ON d.origin_paddock_id = p.id
            ORDER BY d.dispatch_date DESC, d.created_at DESC
        """).query().listOfRows();
    }

    public Map<String, Object> getDispatchById(String id) {
        Optional<Map<String, Object>> dispatchOpt = jdbcClient.sql("""
            SELECT 
                d.*,
                lb.name as batch_name,
                lc.name as category_name,
                p.name as origin_paddock_name
            FROM dispatch_notes d
            LEFT JOIN livestock_batches lb ON d.batch_id = lb.id
            LEFT JOIN livestock_categories lc ON d.category_id = lc.id
            LEFT JOIN paddocks p ON d.origin_paddock_id = p.id
            WHERE d.id = ? OR d.dispatch_number = ?
            LIMIT 1
        """).params(id, id).query().listOfRows().stream().findFirst();

        if (dispatchOpt.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Guía de despacho no encontrada");
        }

        Map<String, Object> result = new HashMap<>(dispatchOpt.get());

        // Datos oficiales del establecimiento para impresión
        result.put("establishment_name", "Estancia Santa María");
        result.put("establishment_location", "Ruta Nac. 5 Km 240, 9 de Julio, Buenos Aires");
        result.put("renspa", "01.234.0.01234/00");
        result.put("cuit", "30-71123456-9");

        return result;
    }
}
