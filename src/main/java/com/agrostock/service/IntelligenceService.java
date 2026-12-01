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
            weighingsByAnimal.computeIfAbsent(java.util.Objects.toString(w.get("animal_id"), null), k -> new ArrayList<>()).add(w);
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
            String animalId = java.util.Objects.toString(r.get("id"), null);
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
     * Calcula el Equivalente Vaca (EV) por cabeza considerando categoría y estado fisiológico (INTA / Cocimano)
     */
    public static double calculatePhysiologicalEvPerHead(String categoryName, String physiologicalState, double weightKg) {
        String state = physiologicalState != null ? physiologicalState.trim().toLowerCase() : "general";
        String cat = categoryName != null ? categoryName.trim().toLowerCase() : "";

        double baseEv;
        double refWeight;

        switch (state) {
            case "vaca_lactando" -> { baseEv = 1.15; refWeight = 420.0; }
            case "vaca_gestacion_avanzada" -> { baseEv = 0.90; refWeight = 430.0; }
            case "vaca_seca" -> { baseEv = 0.75; refWeight = 400.0; }
            case "recria" -> { baseEv = 0.78; refWeight = 300.0; }
            case "engorde" -> { baseEv = 0.95; refWeight = 380.0; }
            default -> {
                if (cat.contains("toro")) {
                    baseEv = 1.30; refWeight = 700.0;
                } else if (cat.contains("vaca")) {
                    baseEv = 1.00; refWeight = 400.0;
                } else if (cat.contains("novillito") || cat.contains("vaquillona")) {
                    baseEv = 0.80; refWeight = 320.0;
                } else if (cat.contains("novillo")) {
                    baseEv = 1.00; refWeight = 400.0;
                } else if (cat.contains("terner")) {
                    baseEv = 0.60; refWeight = 180.0;
                } else {
                    return weightKg > 0 ? Math.round((weightKg / 400.0) * 100.0) / 100.0 : 1.0;
                }
            }
        }

        if (weightKg <= 0) {
            return baseEv;
        }
        double weightFactor = Math.max(0.75, Math.min(1.35, 0.7 + 0.3 * (weightKg / refWeight)));
        return Math.round((baseEv * weightFactor) * 100.0) / 100.0;
    }

    public static String getSouthernHemisphereSeason(LocalDate date) {
        int m = date.getMonthValue();
        int d = date.getDayOfMonth();
        if ((m == 12 && d >= 21) || m == 1 || m == 2 || (m == 3 && d < 21)) return "verano";
        if ((m == 3 && d >= 21) || m == 4 || m == 5 || (m == 6 && d < 21)) return "otono";
        if ((m == 6 && d >= 21) || m == 7 || m == 8 || (m == 9 && d < 21)) return "invierno";
        return "primavera";
    }

    private Map<String, Object> resolveForageProfile(String forageType, String season, Integer overrideMaxGrazing, Integer overrideMinRest) {
        String type = (forageType != null && !forageType.isBlank()) ? forageType.trim().toLowerCase() : "campo_natural";
        int defaultMaxGrazing;
        int defaultMinRest;
        double dailyGrowthKgHa;
        String label;

        switch (type) {
            case "alfalfa" -> {
                label = "Alfalfa";
                boolean warm = "primavera".equals(season) || "verano".equals(season);
                defaultMaxGrazing = warm ? 7 : 10;
                defaultMinRest = warm ? 25 : 35;
                dailyGrowthKgHa = warm ? 55.0 : ("otono".equals(season) ? 28.0 : 10.0);
            }
            case "verdeo_invierno" -> {
                label = "Verdeo de Invierno";
                boolean active = "otono".equals(season) || "invierno".equals(season);
                defaultMaxGrazing = active ? 10 : 12;
                defaultMinRest = active ? 22 : 30;
                dailyGrowthKgHa = active ? 35.0 : 15.0;
            }
            case "verdeo_verano" -> {
                label = "Verdeo de Verano";
                boolean warm = "primavera".equals(season) || "verano".equals(season);
                defaultMaxGrazing = warm ? 9 : 14;
                defaultMinRest = warm ? 20 : 35;
                dailyGrowthKgHa = warm ? 60.0 : 12.0;
            }
            case "pastura_consociada" -> {
                label = "Pastura Consociada";
                boolean prime = "primavera".equals(season) || "otono".equals(season);
                defaultMaxGrazing = prime ? 10 : 12;
                defaultMinRest = prime ? 25 : 32;
                dailyGrowthKgHa = prime ? 42.0 : 20.0;
            }
            case "diferido" -> {
                label = "Diferido / Reserva";
                defaultMaxGrazing = 18;
                defaultMinRest = 45;
                dailyGrowthKgHa = 5.0;
            }
            default -> {
                type = "campo_natural";
                label = "Campo Natural";
                defaultMaxGrazing = 14;
                defaultMinRest = 30;
                dailyGrowthKgHa = "primavera".equals(season) || "verano".equals(season) ? 24.0 : 12.0;
            }
        }

        int maxGrazing = (overrideMaxGrazing != null && overrideMaxGrazing > 0) ? overrideMaxGrazing : defaultMaxGrazing;
        int minRest = (overrideMinRest != null && overrideMinRest > 0) ? overrideMinRest : defaultMinRest;

        Map<String, Object> profile = new HashMap<>();
        profile.put("forage_type", type);
        profile.put("forage_label", label);
        profile.put("effective_max_grazing_days", maxGrazing);
        profile.put("effective_min_rest_days", minRest);
        profile.put("daily_growth_kg_dm_ha", dailyGrowthKgHa);
        return profile;
    }

    /**
     * 2. Recomendador Inteligente de Pastoreo Rotativo (Decision Engine)
     */
    public Map<String, Object> getPastureRotationAdvice() {
        LocalDate today = LocalDate.now();
        String season = getSouthernHemisphereSeason(today);

        // Consultar lluvias recientes (si existe tabla rainfall_records de Fase 6) para ajustar tasa de rebrote
        double rainfallFactor = 1.0;
        double last30dRainMm = -1.0;
        try {
            Double mm = jdbcClient.sql("SELECT COALESCE(SUM(millimeters), 0.0) FROM rainfall_records WHERE record_date >= ?")
                    .param(today.minusDays(30).toString())
                    .query(Double.class)
                    .single();
            if (mm != null) {
                last30dRainMm = mm;
                if (mm < 20.0) rainfallFactor = 0.75;
                else if (mm > 100.0) rainfallFactor = 1.15;
            }
        } catch (Exception ignored) {
            // La tabla rainfall_records se incorpora en Fase 6
        }

        // Consultar potreros con atributos forrajeros (con fallback para esquemas mínimos)
        List<Map<String, Object>> rawPaddocks;
        try {
            rawPaddocks = jdbcClient.sql("""
                SELECT 
                    p.id, p.name, p.hectares, p.status, p.created_at,
                    COALESCE(p.forage_type, 'campo_natural') as forage_type,
                    COALESCE(p.estimated_biomass_kg_dm_ha, 1800.0) as estimated_biomass_kg_dm_ha,
                    COALESCE(p.min_residual_kg_dm_ha, 800.0) as min_residual_kg_dm_ha,
                    p.max_grazing_days,
                    p.min_rest_days
                FROM paddocks p
                ORDER BY p.name ASC
            """).query().listOfRows();
        } catch (Exception ex) {
            rawPaddocks = jdbcClient.sql("""
                SELECT p.id, p.name, p.hectares, p.status, p.created_at
                FROM paddocks p
                ORDER BY p.name ASC
            """).query().listOfRows();
        }

        // Consultar lotes activos con estado fisiológico
        List<Map<String, Object>> allBatches;
        try {
            allBatches = jdbcClient.sql("""
                SELECT lb.id, lb.paddock_id, lb.name as batch_name, lb.head_count,
                       COALESCE(lb.physiological_state, 'general') as physiological_state,
                       CASE WHEN lb.average_weight_kg > 0 THEN lb.average_weight_kg
                            WHEN lc.average_weight_kg > 0 THEN lc.average_weight_kg
                            ELSE 380.0 END as effective_weight_kg,
                       lc.name as category_name
                FROM livestock_batches lb
                LEFT JOIN livestock_categories lc ON lb.category_id = lc.id
                WHERE lb.head_count > 0
            """).query().listOfRows();
        } catch (Exception ex) {
            allBatches = jdbcClient.sql("""
                SELECT lb.id, lb.paddock_id, lb.name as batch_name, lb.head_count,
                       'general' as physiological_state,
                       CASE WHEN lb.average_weight_kg > 0 THEN lb.average_weight_kg
                            WHEN lc.average_weight_kg > 0 THEN lc.average_weight_kg
                            ELSE 380.0 END as effective_weight_kg,
                       lc.name as category_name
                FROM livestock_batches lb
                LEFT JOIN livestock_categories lc ON lb.category_id = lc.id
                WHERE lb.head_count > 0
            """).query().listOfRows();
        }

        Map<String, List<Map<String, Object>>> batchesByPaddock = new HashMap<>();
        for (Map<String, Object> b : allBatches) {
            String pid = java.util.Objects.toString(b.get("paddock_id"), null);
            if (pid != null) {
                batchesByPaddock.computeIfAbsent(pid, k -> new ArrayList<>()).add(b);
            }
        }

        List<Map<String, Object>> occupiedPaddocks = new ArrayList<>();
        List<Map<String, Object>> restingPaddocks = new ArrayList<>();

        for (Map<String, Object> r : rawPaddocks) {
            Map<String, Object> p = new HashMap<>(r);
            String paddockId = java.util.Objects.toString(r.get("id"), null);
            double ha = r.get("hectares") != null ? ((Number) r.get("hectares")).doubleValue() : 1.0;

            String forageType = r.get("forage_type") != null ? String.valueOf(r.get("forage_type")) : "campo_natural";
            double estimatedBiomass = r.get("estimated_biomass_kg_dm_ha") != null
                    ? ((Number) r.get("estimated_biomass_kg_dm_ha")).doubleValue() : 1800.0;
            double minResidual = r.get("min_residual_kg_dm_ha") != null
                    ? ((Number) r.get("min_residual_kg_dm_ha")).doubleValue() : 800.0;
            Integer overrideMaxGrazing = r.get("max_grazing_days") != null ? ((Number) r.get("max_grazing_days")).intValue() : null;
            Integer overrideMinRest = r.get("min_rest_days") != null ? ((Number) r.get("min_rest_days")).intValue() : null;

            Map<String, Object> profile = resolveForageProfile(forageType, season, overrideMaxGrazing, overrideMinRest);
            int maxGrazingDays = ((Number) profile.get("effective_max_grazing_days")).intValue();
            int minRestDays = ((Number) profile.get("effective_min_rest_days")).intValue();
            if (rainfallFactor < 1.0) {
                minRestDays = (int) Math.ceil(minRestDays / rainfallFactor);
            }
            String forageLabel = (String) profile.get("forage_label");

            List<Map<String, Object>> paddockBatches = batchesByPaddock.getOrDefault(paddockId, Collections.emptyList());
            long heads = 0;
            double totalWeight = 0.0;
            double totalPhysiologicalEv = 0.0;

            for (Map<String, Object> b : paddockBatches) {
                long bHeads = ((Number) b.get("head_count")).longValue();
                double bWeight = ((Number) b.get("effective_weight_kg")).doubleValue();
                String bCat = (String) b.get("category_name");
                String bPhys = (String) b.get("physiological_state");
                double evPerHead = calculatePhysiologicalEvPerHead(bCat, bPhys, bWeight);

                heads += bHeads;
                totalWeight += bHeads * bWeight;
                totalPhysiologicalEv += bHeads * evPerHead;
            }

            totalPhysiologicalEv = Math.round(totalPhysiologicalEv * 100.0) / 100.0;
            double stockingEvHa = ha > 0 ? Math.round((totalPhysiologicalEv / ha) * 100.0) / 100.0 : 0.0;

            p.put("total_heads", heads);
            p.put("total_weight_kg", Math.round(totalWeight * 10.0) / 10.0);
            p.put("total_ev", totalPhysiologicalEv);
            p.put("stocking_ev_ha", stockingEvHa);
            p.put("forage_type", profile.get("forage_type"));
            p.put("forage_label", forageLabel);
            p.put("season", season);
            p.put("estimated_biomass_kg_dm_ha", estimatedBiomass);
            p.put("min_residual_kg_dm_ha", minResidual);
            p.put("effective_max_grazing_days", maxGrazingDays);
            p.put("effective_min_rest_days", minRestDays);

            if (heads > 0) {
                Map<String, Object> primaryBatch = paddockBatches.get(0);
                p.put("batch_id", primaryBatch.get("id"));
                p.put("batch_name", primaryBatch.get("batch_name"));
                p.put("category_name", primaryBatch.get("category_name"));
                p.put("head_count", primaryBatch.get("head_count"));
                p.put("physiological_state", primaryBatch.get("physiological_state"));

                Optional<String> lastEntryDateOpt = jdbcClient.sql("""
                    SELECT MAX(movement_date) FROM livestock_movements WHERE destination_paddock_id = ?
                """).param(paddockId).query(String.class).optional();

                LocalDate entryDate = lastEntryDateOpt.filter(s -> !s.isBlank())
                        .map(s -> LocalDate.parse(s.substring(0, 10)))
                        .orElse(today.minusDays(10));

                long days = Math.max(0, ChronoUnit.DAYS.between(entryDate, today));
                p.put("grazing_days", days);

                // Balance forrajero real: 1 EV consume ~10.5 kg MS/día
                double dailyDemandHa = ha > 0 ? (totalPhysiologicalEv * 10.5) / ha : 0.0;
                double consumableForageHa = Math.max(0.0, estimatedBiomass - minResidual);
                Long daysOfForageLeft = dailyDemandHa > 0
                        ? Math.max(0L, Math.round(consumableForageHa / dailyDemandHa) - days)
                        : null;
                p.put("daily_forage_demand_kg_dm_ha", Math.round(dailyDemandHa * 10.0) / 10.0);
                p.put("days_of_forage_left", daysOfForageLeft);

                boolean biomassDepleted = daysOfForageLeft != null && daysOfForageLeft <= 2;
                boolean biomassLow = daysOfForageLeft != null && daysOfForageLeft <= 5;
                int warnDays = Math.max(4, maxGrazingDays - 4);

                if (days >= maxGrazingDays || stockingEvHa > 1.25 || biomassDepleted) {
                    p.put("urgency", "CRÍTICA");
                    p.put("urgency_badge", "🔴 Rotación Urgente");
                    p.put("urgency_reason", String.format(Locale.US,
                            "%s en %s: %d/%d días máx., carga %.2f EV/ha%s. Riesgo de comprometer el remanente mínimo (%.0f kg MS/ha).",
                            forageLabel, season, days, maxGrazingDays, stockingEvHa,
                            daysOfForageLeft != null ? (", ~" + daysOfForageLeft + "d de pasto restante") : "",
                            minResidual));
                } else if (days >= warnDays || biomassLow) {
                    p.put("urgency", "MEDIA");
                    p.put("urgency_badge", "🟡 Planificar Próxima");
                    p.put("urgency_reason", String.format(Locale.US,
                            "%s en %s: %d/%d días de ocupación%s. Planificar cambio de potrero.",
                            forageLabel, season, days, maxGrazingDays,
                            daysOfForageLeft != null ? (", ~" + daysOfForageLeft + "d de remanente útil") : ""));
                } else {
                    p.put("urgency", "BAJA");
                    p.put("urgency_badge", "🟢 Estado Óptimo");
                    p.put("urgency_reason", String.format(Locale.US,
                            "%s con buena disponibilidad (%d/%d días%s).",
                            forageLabel, days, maxGrazingDays,
                            daysOfForageLeft != null ? (", ~" + daysOfForageLeft + "d de forraje") : ""));
                }

                occupiedPaddocks.add(p);
            } else {
                Optional<String> lastExitDateOpt = jdbcClient.sql("""
                    SELECT MAX(movement_date) FROM livestock_movements WHERE origin_paddock_id = ?
                """).param(paddockId).query(String.class).optional();

                LocalDate exitDate = lastExitDateOpt.filter(s -> !s.isBlank())
                        .map(s -> LocalDate.parse(s.substring(0, 10)))
                        .orElse(today.minusDays(30));

                long days = Math.max(0, ChronoUnit.DAYS.between(exitDate, today));
                p.put("rest_days", days);

                int score;
                String readiness;
                if (days >= minRestDays) {
                    score = 95;
                    readiness = "🌿 Rebrote completo sobre " + forageLabel + " (" + days + "/" + minRestDays + "d en " + season + ")";
                } else if (days >= Math.round(minRestDays * 0.66)) {
                    score = 75;
                    readiness = "🌱 Recuperación forrajera intermedia (" + days + "/" + minRestDays + "d)";
                } else {
                    score = 30;
                    readiness = "⏳ Rebrote temprano en " + forageLabel + " (" + days + "/" + minRestDays + "d req.)";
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
                rec.put("origin_forage", occ.get("forage_label"));
                rec.put("origin_grazing_days", occ.get("grazing_days"));
                rec.put("origin_stocking_ev", occ.get("stocking_ev_ha"));
                rec.put("days_of_forage_left", occ.get("days_of_forage_left"));

                if (bestDestination != null) {
                    rec.put("destination_paddock", bestDestination.get("name"));
                    rec.put("destination_rest_days", bestDestination.get("rest_days"));
                    rec.put("destination_score", bestDestination.get("readiness_score"));
                    rec.put("action_text", "Mover " + occ.get("total_heads") + " cabezas de '" + occ.get("name") + "' hacia '" + bestDestination.get("name") + "'");
                    rec.put("technical_justification", "Origen (" + occ.get("forage_label") + ") alcanzó su umbral en " + season + ". Destino (" + bestDestination.get("forage_label") + ") acumula " + bestDestination.get("rest_days") + " días de descanso.");
                } else {
                    rec.put("destination_paddock", "No hay potreros con descanso suficiente");
                    rec.put("action_text", "Aliviar carga o transferir transitoriamente a Corral de Encierre con rollo/suplementación.");
                    rec.put("technical_justification", "Todos los potreros se encuentran ocupados o con descanso forrajero insuficiente.");
                }

                recommendations.add(rec);
            }
        }

        Map<String, Object> result = new LinkedHashMap<>();
        result.put("season", season);
        result.put("rainfall_last_30d_mm", last30dRainMm >= 0 ? last30dRainMm : null);
        result.put("rainfall_growth_factor", rainfallFactor);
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
