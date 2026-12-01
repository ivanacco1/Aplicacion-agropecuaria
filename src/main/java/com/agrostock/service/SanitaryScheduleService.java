package com.agrostock.service;

import com.agrostock.dto.HealthEventCreate;
import com.agrostock.dto.SanitaryCampaignCompleteRequest;
import com.agrostock.dto.SanitaryCampaignCreate;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.*;

@Service
public class SanitaryScheduleService {

    private final JdbcClient jdbcClient;
    private final HealthService healthService;

    public SanitaryScheduleService(JdbcClient jdbcClient, HealthService healthService) {
        this.jdbcClient = jdbcClient;
        this.healthService = healthService;
    }

    public List<Map<String, Object>> getAllCampaigns(String statusFilter) {
        List<Map<String, Object>> rows = jdbcClient.sql("""
            SELECT 
                sc.*,
                lb.name as batch_name,
                lb.head_count as batch_head_count,
                lc.name as category_name,
                s.name as supply_name,
                s.unit_of_measure,
                s.withdrawal_days
            FROM sanitary_campaigns sc
            LEFT JOIN livestock_batches lb ON sc.target_batch_id = lb.id
            LEFT JOIN livestock_categories lc ON sc.target_category_id = lc.id
            LEFT JOIN supplies s ON sc.supply_id = s.id
            ORDER BY 
                CASE WHEN sc.status = 'completada' THEN 1 WHEN sc.status = 'cancelada' THEN 2 ELSE 0 END ASC,
                sc.scheduled_date ASC
        """).query().listOfRows();

        LocalDate today = LocalDate.now();
        List<Map<String, Object>> result = new ArrayList<>();

        for (Map<String, Object> r : rows) {
            Map<String, Object> item = new HashMap<>(r);
            String rawStatus = String.valueOf(r.getOrDefault("status", "pendiente")).toLowerCase();
            String schedStr = (String) r.get("scheduled_date");

            long daysUntil = 0;
            String computedStatus = rawStatus;
            boolean isOverdue = false;
            boolean isUpcoming = false;

            if (schedStr != null && !schedStr.isBlank()) {
                try {
                    LocalDate schedDate = LocalDate.parse(schedStr);
                    daysUntil = ChronoUnit.DAYS.between(today, schedDate);
                    if ("pendiente".equals(rawStatus) || "vencida".equals(rawStatus)) {
                        if (daysUntil < 0) {
                            computedStatus = "vencida";
                            isOverdue = true;
                        } else if (daysUntil <= 15) {
                            computedStatus = "proxima";
                            isUpcoming = true;
                        } else {
                            computedStatus = "pendiente";
                        }
                    }
                } catch (Exception ignored) {}
            }

            item.put("computed_status", computedStatus);
            item.put("days_until_due", daysUntil);
            item.put("is_overdue", isOverdue);
            item.put("is_upcoming", isUpcoming);

            if (statusFilter != null && !statusFilter.isBlank() && !"all".equalsIgnoreCase(statusFilter)) {
                if (!statusFilter.equalsIgnoreCase(computedStatus) && !statusFilter.equalsIgnoreCase(rawStatus)) {
                    continue;
                }
            }

            result.add(item);
        }

        return result;
    }

    public Map<String, Object> getAlertsSummary() {
        List<Map<String, Object>> all = getAllCampaigns(null);
        List<Map<String, Object>> alerts = new ArrayList<>();
        int overdueCount = 0;
        int upcomingCount = 0;

        for (Map<String, Object> c : all) {
            if (Boolean.TRUE.equals(c.get("is_overdue"))) {
                overdueCount++;
                alerts.add(c);
            } else if (Boolean.TRUE.equals(c.get("is_upcoming"))) {
                upcomingCount++;
                alerts.add(c);
            }
        }

        Map<String, Object> summary = new LinkedHashMap<>();
        summary.put("overdue_count", overdueCount);
        summary.put("upcoming_count", upcomingCount);
        summary.put("total_alerts", overdueCount + upcomingCount);
        summary.put("alerts", alerts);
        return summary;
    }

    public Map<String, Object> createCampaign(SanitaryCampaignCreate dto) {
        if (dto == null || dto.name() == null || dto.name().isBlank()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "El nombre de la campaña es obligatorio");
        }
        if (dto.scheduled_date() == null || dto.scheduled_date().isBlank()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "La fecha programada es obligatoria");
        }
        try {
            LocalDate.parse(dto.scheduled_date().trim());
        } catch (Exception e) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Fecha programada inválida (usar YYYY-MM-DD)");
        }

        String id = UUID.randomUUID().toString();
        String campaignType = (dto.campaign_type() != null && !dto.campaign_type().isBlank())
                ? dto.campaign_type().trim().toLowerCase()
                : "otro";
        double dose = (dto.dose_per_head() != null && dto.dose_per_head() > 0) ? dto.dose_per_head() : 2.0;
        int recurrence = (dto.recurrence_days() != null && dto.recurrence_days() > 0) ? dto.recurrence_days() : 0;

        jdbcClient.sql("""
            INSERT INTO sanitary_campaigns (
                id, name, campaign_type, target_batch_id, target_category_id,
                supply_id, dose_per_head, scheduled_date, recurrence_days, status, notes
            ) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, 'pendiente', ?)
        """).params(
                id,
                dto.name().trim(),
                campaignType,
                (dto.target_batch_id() != null && !dto.target_batch_id().isBlank()) ? dto.target_batch_id() : null,
                (dto.target_category_id() != null && !dto.target_category_id().isBlank()) ? dto.target_category_id() : null,
                (dto.supply_id() != null && !dto.supply_id().isBlank()) ? dto.supply_id() : null,
                dose,
                dto.scheduled_date().trim(),
                recurrence,
                dto.notes()
        ).update();

        return Map.of("id", id, "status", "success", "message", "Campaña sanitaria programada");
    }

    public Map<String, Object> updateCampaign(String id, SanitaryCampaignCreate dto) {
        Optional<Map<String, Object>> existing = jdbcClient.sql("SELECT id FROM sanitary_campaigns WHERE id = ?")
                .param(id).query().listOfRows().stream().findFirst();
        if (existing.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Campaña sanitaria no encontrada");
        }
        if (dto == null || dto.name() == null || dto.name().isBlank() || dto.scheduled_date() == null || dto.scheduled_date().isBlank()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Nombre y fecha programada son obligatorios");
        }
        try {
            LocalDate.parse(dto.scheduled_date().trim());
        } catch (Exception e) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Fecha programada inválida");
        }

        double dose = (dto.dose_per_head() != null && dto.dose_per_head() > 0) ? dto.dose_per_head() : 2.0;
        int recurrence = (dto.recurrence_days() != null && dto.recurrence_days() > 0) ? dto.recurrence_days() : 0;
        String campaignType = (dto.campaign_type() != null && !dto.campaign_type().isBlank())
                ? dto.campaign_type().trim().toLowerCase()
                : "otro";

        jdbcClient.sql("""
            UPDATE sanitary_campaigns
            SET name = ?, campaign_type = ?, target_batch_id = ?, target_category_id = ?,
                supply_id = ?, dose_per_head = ?, scheduled_date = ?, recurrence_days = ?, notes = ?
            WHERE id = ?
        """).params(
                dto.name().trim(),
                campaignType,
                (dto.target_batch_id() != null && !dto.target_batch_id().isBlank()) ? dto.target_batch_id() : null,
                (dto.target_category_id() != null && !dto.target_category_id().isBlank()) ? dto.target_category_id() : null,
                (dto.supply_id() != null && !dto.supply_id().isBlank()) ? dto.supply_id() : null,
                dose,
                dto.scheduled_date().trim(),
                recurrence,
                dto.notes(),
                id
        ).update();

        return Map.of("id", id, "status", "success", "message", "Campaña sanitaria actualizada");
    }

    public Map<String, Object> deleteCampaign(String id) {
        int deleted = jdbcClient.sql("DELETE FROM sanitary_campaigns WHERE id = ?").param(id).update();
        if (deleted == 0) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Campaña sanitaria no encontrada");
        }
        return Map.of("id", id, "status", "success", "message", "Campaña eliminada");
    }

    @Transactional
    public Map<String, Object> completeCampaign(String id, SanitaryCampaignCompleteRequest req) {
        Optional<Map<String, Object>> campOpt = jdbcClient.sql("SELECT * FROM sanitary_campaigns WHERE id = ?")
                .param(id).query().listOfRows().stream().findFirst();
        if (campOpt.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Campaña sanitaria no encontrada");
        }

        Map<String, Object> camp = campOpt.get();
        if ("completada".equalsIgnoreCase(String.valueOf(camp.get("status")))) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Esta campaña ya fue ejecutada");
        }

        String supplyId = java.util.Objects.toString(camp.get("supply_id"), null);
        String targetBatchId = java.util.Objects.toString(camp.get("target_batch_id"), null);
        String targetCategoryId = java.util.Objects.toString(camp.get("target_category_id"), null);
        double dosePerHead = (req != null && req.dose_per_head() != null && req.dose_per_head() > 0)
                ? req.dose_per_head()
                : (camp.get("dose_per_head") != null ? ((Number) camp.get("dose_per_head")).doubleValue() : 2.0);
        String warehouseId = req != null ? req.warehouse_id() : null;
        String operatorName = (req != null && req.operator_name() != null && !req.operator_name().isBlank())
                ? req.operator_name().trim()
                : "Veterinario / Plan Sanitario";
        String execNotes = (req != null && req.notes() != null && !req.notes().isBlank())
                ? req.notes().trim()
                : "Ejecución de campaña: " + camp.get("name");

        List<Map<String, Object>> targetBatches;
        if (targetBatchId != null && !targetBatchId.isBlank()) {
            targetBatches = jdbcClient.sql("SELECT id, name, head_count FROM livestock_batches WHERE id = ? AND head_count > 0")
                    .param(targetBatchId).query().listOfRows();
        } else if (targetCategoryId != null && !targetCategoryId.isBlank()) {
            targetBatches = jdbcClient.sql("SELECT id, name, head_count FROM livestock_batches WHERE category_id = ? AND head_count > 0")
                    .param(targetCategoryId).query().listOfRows();
        } else {
            targetBatches = jdbcClient.sql("SELECT id, name, head_count FROM livestock_batches WHERE head_count > 0")
                    .query().listOfRows();
        }

        List<String> generatedEventIds = new ArrayList<>();
        if (supplyId != null && !supplyId.isBlank()) {
            for (Map<String, Object> batch : targetBatches) {
                int heads = ((Number) batch.get("head_count")).intValue();
                if (heads <= 0) continue;
                Map<String, Object> ev = healthService.recordTreatment(new HealthEventCreate(
                        java.util.Objects.toString(batch.get("id"), null),
                        supplyId,
                        heads,
                        dosePerHead,
                        warehouseId,
                        operatorName,
                        execNotes
                ));
                if (ev.get("id") != null) {
                    generatedEventIds.add(String.valueOf(ev.get("id")));
                }
            }
        }

        LocalDate today = LocalDate.now();
        String firstEventId = generatedEventIds.isEmpty() ? null : generatedEventIds.get(0);

        jdbcClient.sql("""
            UPDATE sanitary_campaigns
            SET status = 'completada', completed_date = ?, generated_health_event_id = ?
            WHERE id = ?
        """).params(today.toString(), firstEventId, id).update();

        int recurrenceDays = camp.get("recurrence_days") != null ? ((Number) camp.get("recurrence_days")).intValue() : 0;
        String nextCampaignId = null;
        String nextScheduledDate = null;
        if (recurrenceDays > 0) {
            nextCampaignId = UUID.randomUUID().toString();
            nextScheduledDate = today.plusDays(recurrenceDays).toString();
            jdbcClient.sql("""
                INSERT INTO sanitary_campaigns (
                    id, name, campaign_type, target_batch_id, target_category_id,
                    supply_id, dose_per_head, scheduled_date, recurrence_days, status, notes
                ) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, 'pendiente', ?)
            """).params(
                    nextCampaignId,
                    camp.get("name"),
                    camp.get("campaign_type"),
                    targetBatchId,
                    targetCategoryId,
                    supplyId,
                    dosePerHead,
                    nextScheduledDate,
                    recurrenceDays,
                    camp.get("notes")
            ).update();
        }

        Map<String, Object> result = new LinkedHashMap<>();
        result.put("status", "success");
        result.put("completed_campaign_id", id);
        result.put("completed_date", today.toString());
        result.put("generated_health_events", generatedEventIds);
        result.put("batches_treated", generatedEventIds.size());
        result.put("next_campaign_id", nextCampaignId);
        result.put("next_scheduled_date", nextScheduledDate);
        return result;
    }
}
