package com.agrostock.service;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;

import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.*;

@Service
public class IntelligenceService {

    private final JdbcClient jdbcClient;

    public IntelligenceService(JdbcClient jdbcClient) {
        this.jdbcClient = jdbcClient;
    }

    /**
     * 1. Simulador & Proyector de Salida a Faena / Venta con Detección de Anomalías
     */
    public Map<String, Object> getSlaughterProjections() {
        LocalDate today = LocalDate.now();

        // 1. Obtener animales activos
        List<Map<String, Object>> animals = jdbcClient.sql("""
            SELECT 
                a.id, a.tag_number, a.name, a.breed, a.gender, a.weight_kg,
                COALESCE(a.target_weight_kg, 420.0) as target_weight_kg,
                a.slaughter_target_date,
                lb.id as batch_id, lb.name as batch_name,
                lc.id as category_id, lc.name as category_name,
                p.id as paddock_id, p.name as paddock_name
            FROM individual_animals a
            LEFT JOIN livestock_batches lb ON a.batch_id = lb.id
            LEFT JOIN livestock_categories lc ON a.category_id = lc.id
            LEFT JOIN paddocks p ON COALESCE(a.paddock_id, lb.paddock_id) = p.id
            WHERE a.status = 'activo'
            ORDER BY a.weight_kg DESC
        """).query().listOfRows();

        // 2. Historial de pesajes por animal para calcular GDP real
        List<Map<String, Object>> weighingsList = jdbcClient.sql("""
            SELECT animal_id, event_date, weight_kg
            FROM animal_events
            WHERE event_type = 'pesaje' AND weight_kg > 0
            ORDER BY animal_id, event_date ASC, created_at ASC
        """).query().listOfRows();

        Map<String, List<Map<String, Object>>> weighingsByAnimal = new HashMap<>();
        for (Map<String, Object> w : weighingsList) {
            weighingsByAnimal.computeIfAbsent((String) w.get("animal_id"), k -> new ArrayList<>()).add(w);
        }

        List<Map<String, Object>> projections = new ArrayList<>();
        List<Map<String, Object>> anomalies = new ArrayList<>();

        int readyCount = 0;
        int fatteningCount = 0;
        int anomalyCount = 0;
        double totalKgRemaining = 0.0;
        double totalHerdDailyIntakeKg = 0.0;
        long totalProjectedDaysSum = 0;
        int countWithDays = 0;

        for (Map<String, Object> r : animals) {
            Map<String, Object> item = new HashMap<>(r);
            String animalId = (String) r.get("id");
            double currentWeight = ((Number) r.get("weight_kg")).doubleValue();
            double targetWeight = ((Number) r.get("target_weight_kg")).doubleValue();
            double kgRemaining = Math.max(0.0, targetWeight - currentWeight);
            totalKgRemaining += kgRemaining;

            // Consumo diario estimado de Materia Seca (MS): ~2.8% del peso vivo bovino
            double dailyIntakeKgDm = Math.round(currentWeight * 0.028 * 10.0) / 10.0;
            totalHerdDailyIntakeKg += dailyIntakeKgDm;
            item.put("daily_intake_kg_dm", dailyIntakeKgDm);

            // Calcular GDP
            List<Map<String, Object>> animalWeighings = weighingsByAnimal.getOrDefault(animalId, Collections.emptyList());
            Double gdp = null;
            if (animalWeighings.size() >= 2) {
                Map<String, Object> last = animalWeighings.get(animalWeighings.size() - 1);
                Map<String, Object> prev = animalWeighings.get(animalWeighings.size() - 2);
                try {
                    LocalDate dLast = LocalDate.parse((String) last.get("event_date"));
                    LocalDate dPrev = LocalDate.parse((String) prev.get("event_date"));
                    long days = ChronoUnit.DAYS.between(dPrev, dLast);
                    if (days > 0) {
                        double diff = ((Number) last.get("weight_kg")).doubleValue() - ((Number) prev.get("weight_kg")).doubleValue();
                        gdp = Math.round((diff / days) * 100.0) / 100.0;
                    }
                } catch (Exception ignored) {}
            }

            item.put("gdp_kg_day", gdp);

            // Proyección aritmética estrictamente basada en pesajes reales (sin fallback mágico 0.65 kg/d)
            Long daysToSlaughter = null;
            String projectedDateStr = null;
            Long totalForageNeeded = null;
            if (currentWeight >= targetWeight) {
                daysToSlaughter = 0L;
                projectedDateStr = today.toString();
                totalForageNeeded = 0L;
            } else if (gdp != null && gdp > 0.05) {
                daysToSlaughter = (long) Math.ceil(kgRemaining / gdp);
                projectedDateStr = today.plusDays(daysToSlaughter).toString();
                totalForageNeeded = Math.round(daysToSlaughter * dailyIntakeKgDm);
            }
            item.put("days_to_slaughter", daysToSlaughter);
            item.put("projected_slaughter_date", projectedDateStr);
            item.put("total_forage_needed_kg_dm", totalForageNeeded);

            // Clasificación determinística de estado
            if (currentWeight >= targetWeight) {
                readyCount++;
                item.put("status_code", "listo_para_faena");
                item.put("status_badge", "🎯 Peso Objetivo Alcanzado");
                item.put("status_color", "emerald");
                item.put("recommendation", "Peso objetivo alcanzado (" + currentWeight + " kg). Apto para evaluar venta/faena.");
            } else if (gdp == null) {
                item.put("status_code", "INSUFFICIENT_DATA");
                item.put("status_badge", "📏 Faltan Pesajes (≥2 req.)");
                item.put("status_color", "slate");
                item.put("recommendation", "Registrar al menos 2 pesajes reales para calcular GDP y proyección aritmética.");
            } else if (gdp < 0) {
                anomalyCount++;
                item.put("status_code", "alerta_perdida_peso");
                item.put("status_badge", "🚨 Pérdida de Peso (" + gdp + " kg/d)");
                item.put("status_color", "rose");
                item.put("recommendation", "¡Urgente revisión clínica veterinaria! Desparasitación o revisión de dentición requerida.");

                anomalies.add(Map.of(
                    "animal_id", animalId,
                    "tag_number", r.get("tag_number"),
                    "name", r.get("name") != null ? r.get("name") : "Sin nombre",
                    "type", "Pérdida de Peso",
                    "severity", "alta",
                    "detail", "Perdió " + Math.abs(gdp) + " kg/día respecto al pesaje previo. Peso actual: " + currentWeight + " kg.",
                    "action_required", "Aislar en corral de observación y realizar revisión veterinaria."
                ));
            } else if (gdp < 0.20) {
                anomalyCount++;
                item.put("status_code", "estancado");
                item.put("status_badge", "⚠️ Ganancia Mínima (" + gdp + " kg/d)");
                item.put("status_color", "amber");
                item.put("recommendation", "Ganancia insuficiente según pesajes reales. Evaluar oferta forrajera o suplementación.");

                anomalies.add(Map.of(
                    "animal_id", animalId,
                    "tag_number", r.get("tag_number"),
                    "name", r.get("name") != null ? r.get("name") : "Sin nombre",
                    "type", "Estancamiento Forrajero",
                    "severity", "media",
                    "detail", "Ganancia real de " + gdp + " kg/día (por debajo del umbral de 0.20 kg/d).",
                    "action_required", "Revisar carga del potrero y disponibilidad forrajera."
                ));
            } else {
                fatteningCount++;
                if (daysToSlaughter != null) {
                    totalProjectedDaysSum += daysToSlaughter;
                    countWithDays++;
                }
                item.put("status_code", "en_engorde");
                item.put("status_badge", "🌱 En Engorde (" + (daysToSlaughter != null ? daysToSlaughter + "d estim." : "en curso") + ")");
                item.put("status_color", "sky");
                item.put("recommendation", "Ganancia real sostenida (" + gdp + " kg/d). Proyección aritmética simple sujeta a variación forrajera.");
            }

            projections.add(item);
        }

        long avgDaysToFinish = countWithDays > 0 ? (totalProjectedDaysSum / countWithDays) : 0;

        Map<String, Object> summary = new LinkedHashMap<>();
        summary.put("total_evaluated_animals", animals.size());
        summary.put("total_ready_for_slaughter", readyCount);
        summary.put("total_in_fattening", fatteningCount);
        summary.put("total_anomalies", anomalyCount);
        summary.put("average_days_to_finish", avgDaysToFinish);
        summary.put("total_kg_remaining_to_target", Math.round(totalKgRemaining));
        summary.put("herd_daily_intake_tons_dm", Math.round((totalHerdDailyIntakeKg / 1000.0) * 100.0) / 100.0);
        summary.put("projections", projections);
        summary.put("anomalies", anomalies);

        return summary;
    }

    /**
     * 2. Recomendador Inteligente de Pastoreo Rotativo (Decision Engine)
     */
    public Map<String, Object> getPastureRotationAdvice() {
        LocalDate today = LocalDate.now();

        // Consultar potreros ocupados y en descanso
        List<Map<String, Object>> rawPaddocks = jdbcClient.sql("""
            SELECT 
                p.id, p.name, p.hectares, p.status, p.created_at,
                COALESCE(SUM(lb.head_count), 0) as total_heads,
                COALESCE(SUM(lb.head_count * CASE 
                    WHEN lb.average_weight_kg > 0 THEN lb.average_weight_kg 
                    WHEN lc.average_weight_kg > 0 THEN lc.average_weight_kg 
                    ELSE 380.0 
                END), 0.0) as total_weight_kg
            FROM paddocks p
            LEFT JOIN livestock_batches lb ON p.id = lb.paddock_id
            LEFT JOIN livestock_categories lc ON lb.category_id = lc.id
            GROUP BY p.id
            ORDER BY p.name ASC
        """).query().listOfRows();

        List<Map<String, Object>> occupiedPaddocks = new ArrayList<>();
        List<Map<String, Object>> restingPaddocks = new ArrayList<>();

        for (Map<String, Object> r : rawPaddocks) {
            Map<String, Object> p = new HashMap<>(r);
            String paddockId = (String) r.get("id");
            long heads = ((Number) r.get("total_heads")).longValue();
            double ha = ((Number) r.get("hectares")).doubleValue();
            double totalWeight = ((Number) r.get("total_weight_kg")).doubleValue();

            double totalEv = Math.round((totalWeight / 400.0) * 100.0) / 100.0;
            double stockingEvHa = ha > 0 ? Math.round((totalEv / ha) * 100.0) / 100.0 : 0.0;
            p.put("stocking_ev_ha", stockingEvHa);

            if (heads > 0) {
                // Obtener lote
                Optional<Map<String, Object>> batchOpt = jdbcClient.sql("""
                    SELECT lb.id, lb.name as batch_name, lc.name as category_name, lb.head_count
                    FROM livestock_batches lb
                    JOIN livestock_categories lc ON lb.category_id = lc.id
                    WHERE lb.paddock_id = ?
                    LIMIT 1
                """).param(paddockId).query().listOfRows().stream().findFirst();

                batchOpt.ifPresent(p::putAll);

                // Días de pastoreo
                Optional<String> lastEntryDateOpt = jdbcClient.sql("""
                    SELECT MAX(movement_date) FROM livestock_movements WHERE destination_paddock_id = ?
                """).param(paddockId).query(String.class).optional();

                LocalDate entryDate = lastEntryDateOpt.filter(s -> !s.isBlank())
                        .map(LocalDate::parse)
                        .orElse(today.minusDays(10));

                long days = Math.max(0, ChronoUnit.DAYS.between(entryDate, today));
                p.put("grazing_days", days);

                // Nivel de urgencia de rotación
                if (days >= 14 || stockingEvHa > 1.25) {
                    p.put("urgency", "CRÍTICA");
                    p.put("urgency_badge", "🔴 Rotación Urgente");
                    p.put("urgency_reason", "Exceso de permanencia (" + days + " días) o carga elevada (" + stockingEvHa + " EV/ha). Riesgo inminente de sobrepastoreo.");
                } else if (days >= 8) {
                    p.put("urgency", "MEDIA");
                    p.put("urgency_badge", "🟡 Planificar Próxima");
                    p.put("urgency_reason", "Consumo forrajero medio alcanzado (" + days + " días). Preparar cambio de potrero en 48-72h.");
                } else {
                    p.put("urgency", "BAJA");
                    p.put("urgency_badge", "🟢 Estado Óptimo");
                    p.put("urgency_reason", "Pastura fresca con buen remanente (" + days + " días). No requiere movimiento.");
                }

                occupiedPaddocks.add(p);
            } else {
                // Días de descanso
                Optional<String> lastExitDateOpt = jdbcClient.sql("""
                    SELECT MAX(movement_date) FROM livestock_movements WHERE origin_paddock_id = ?
                """).param(paddockId).query(String.class).optional();

                LocalDate exitDate = lastExitDateOpt.filter(s -> !s.isBlank())
                        .map(LocalDate::parse)
                        .orElse(today.minusDays(30));

                long days = Math.max(0, ChronoUnit.DAYS.between(exitDate, today));
                p.put("rest_days", days);

                // Score agronómico de recuperación (0 a 100)
                int score;
                String readiness;
                if (days >= 30) {
                    score = 95;
                    readiness = "🌿 Excelente rebrote y disponibilidad de biomasa (Listo para entrar)";
                } else if (days >= 20) {
                    score = 75;
                    readiness = "🌱 Recuperación forrajera adecuada";
                } else {
                    score = 30;
                    readiness = "⏳ Rebrote temprano (Esperar más días para consolidar raíz)";
                }
                p.put("readiness_score", score);
                p.put("readiness_text", readiness);

                restingPaddocks.add(p);
            }
        }

        // Ordenar potreros en descanso por mejor score
        restingPaddocks.sort((a, b) -> Integer.compare(
                ((Number) b.get("readiness_score")).intValue(),
                ((Number) a.get("readiness_score")).intValue()
        ));

        // Generar recomendaciones de rotación emparejando potreros críticos con mejores disponibles
        List<Map<String, Object>> recommendations = new ArrayList<>();
        int restIdx = 0;

        for (Map<String, Object> occ : occupiedPaddocks) {
            String urgency = (String) occ.get("urgency");
            if ("CRÍTICA".equals(urgency) || "MEDIA".equals(urgency)) {
                Map<String, Object> bestDestination = restIdx < restingPaddocks.size() ? restingPaddocks.get(restIdx) : null;
                restIdx++;

                Map<String, Object> rec = new LinkedHashMap<>();
                rec.put("priority", "CRÍTICA".equals(urgency) ? "alta" : "media");
                rec.put("batch_name", occ.get("batch_name") != null ? occ.get("batch_name") : "Lote sin nombre");
                rec.put("head_count", occ.get("total_heads"));
                rec.put("origin_paddock", occ.get("name"));
                rec.put("origin_grazing_days", occ.get("grazing_days"));
                rec.put("origin_stocking_ev", occ.get("stocking_ev_ha"));

                if (bestDestination != null) {
                    rec.put("destination_paddock", bestDestination.get("name"));
                    rec.put("destination_rest_days", bestDestination.get("rest_days"));
                    rec.put("destination_score", bestDestination.get("readiness_score"));
                    rec.put("action_text", "Mover " + occ.get("total_heads") + " cabezas de '" + occ.get("name") + "' hacia '" + bestDestination.get("name") + "'");
                    rec.put("technical_justification", "El potrero de destino acumula " + bestDestination.get("rest_days") + " días de descanso forrajero con óptimo valor nutritivo. Esto evitará el pisoteo excesivo y permitirá el rebrote radicular en el potrero actual.");
                } else {
                    rec.put("destination_paddock", "No hay potreros con descanso suficiente");
                    rec.put("action_text", "Aliviar carga o transferir transitoriamente a Corral de Encierre con rollo/suplementación.");
                    rec.put("technical_justification", "Todos los potreros se encuentran ocupados o con descanso forrajero insuficiente.");
                }

                recommendations.add(rec);
            }
        }

        Map<String, Object> result = new LinkedHashMap<>();
        result.put("occupied_paddocks", occupiedPaddocks);
        result.put("resting_paddocks", restingPaddocks);
        result.put("rotation_recommendations", recommendations);
        result.put("urgent_actions_count", recommendations.stream().filter(r -> "alta".equals(r.get("priority"))).count());

        return result;
    }

    /**
     * 3. Auditoría de Trazabilidad y Carencia para Armado de Tropas de Despacho
     */
    public Map<String, Object> auditDispatchTroup(String batchId) {
        LocalDate today = LocalDate.now();

        // 1. Verificar si el lote tiene carencia activa por evento sanitario
        Optional<Map<String, Object>> healthWithdrawal = jdbcClient.sql("""
            SELECT he.*, s.name as medicine_name, s.withdrawal_days
            FROM health_events he
            JOIN supplies s ON he.supply_id = s.id
            WHERE he.batch_id = ? AND he.withdrawal_end_date >= ?
            ORDER BY he.withdrawal_end_date DESC
            LIMIT 1
        """).params(batchId, today.toString()).query().listOfRows().stream().findFirst();

        boolean hasWithdrawal = healthWithdrawal.isPresent();
        List<Map<String, Object>> blockedAnimals = new ArrayList<>();
        List<Map<String, Object>> cleanSubstitutes = new ArrayList<>();

        if (hasWithdrawal) {
            Map<String, Object> hw = healthWithdrawal.get();
            String endDateStr = (String) hw.get("withdrawal_end_date");
            LocalDate endDate = LocalDate.parse(endDateStr);
            long daysLeft = ChronoUnit.DAYS.between(today, endDate) + 1;

            // Animales de este lote bloqueados
            List<Map<String, Object>> batchAnimals = jdbcClient.sql("""
                SELECT id, tag_number, name, weight_kg, breed
                FROM individual_animals
                WHERE batch_id = ? AND status = 'activo'
                LIMIT 50
            """).param(batchId).query().listOfRows();

            for (Map<String, Object> a : batchAnimals) {
                Map<String, Object> ba = new HashMap<>(a);
                ba.put("restriction_reason", "Carencia activa de '" + hw.get("medicine_name") + "'. Faltan " + daysLeft + " días (hasta " + endDateStr + ")");
                blockedAnimals.add(ba);
            }

            // Buscar animales sustitutos LIMPIOS de igual categoría excluyendo lotes con carencia activa
            Optional<String> categoryIdOpt = jdbcClient.sql("SELECT category_id FROM livestock_batches WHERE id = ?")
                    .param(batchId).query(String.class).optional();

            if (categoryIdOpt.isPresent()) {
                cleanSubstitutes = jdbcClient.sql("""
                    SELECT a.id, a.tag_number, a.name, a.weight_kg, lb.name as batch_name, p.name as paddock_name
                    FROM individual_animals a
                    JOIN livestock_batches lb ON a.batch_id = lb.id
                    JOIN paddocks p ON lb.paddock_id = p.id
                    WHERE a.category_id = ?
                      AND a.batch_id != ?
                      AND a.status = 'activo'
                      AND NOT EXISTS (
                          SELECT 1 FROM health_events he
                          WHERE he.batch_id = a.batch_id
                            AND he.withdrawal_end_date >= ?
                      )
                    LIMIT 20
                """).params(categoryIdOpt.get(), batchId, today.toString()).query().listOfRows();
            }
        }

        Map<String, Object> audit = new LinkedHashMap<>();
        audit.put("batch_id", batchId);
        audit.put("has_active_withdrawal", hasWithdrawal);
        audit.put("blocked_animals_count", blockedAnimals.size());
        audit.put("blocked_animals", blockedAnimals);
        audit.put("suggested_clean_substitutes", cleanSubstitutes);
        audit.put("is_ready_for_immediate_dispatch", !hasWithdrawal);

        return audit;
    }
}
