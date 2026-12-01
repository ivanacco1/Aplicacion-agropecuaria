package com.agrostock.service;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;

import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.*;

@Service
public class SummaryService {

    private final JdbcClient jdbcClient;

    public SummaryService(JdbcClient jdbcClient) {
        this.jdbcClient = jdbcClient;
    }

    public Map<String, Object> calculateSummary() {
        LocalDate today = LocalDate.now();

        // 1. Total cabezas
        Integer totalHeads = jdbcClient.sql("SELECT COALESCE(SUM(head_count), 0) FROM livestock_batches")
                .query(Integer.class)
                .single();

        // 2. Potreros y hectáreas
        Map<String, Object> paddockStats = jdbcClient.sql("SELECT COUNT(*) as total_paddocks, COALESCE(SUM(hectares), 0.0) as total_hectares FROM paddocks")
                .query()
                .singleRow();
        
        long totalPaddocks = ((Number) paddockStats.get("total_paddocks")).longValue();
        double totalHectares = ((Number) paddockStats.get("total_hectares")).doubleValue();
        double stockingRate = totalHectares > 0 ? Math.round((totalHeads / totalHectares) * 100.0) / 100.0 : 0.0;

        // 3. Distribución por Categoría
        List<Map<String, Object>> categories = jdbcClient.sql("""
            SELECT lc.name, COALESCE(SUM(lb.head_count), 0) as heads
            FROM livestock_categories lc
            LEFT JOIN livestock_batches lb ON lc.id = lb.category_id
            GROUP BY lc.id, lc.name
            HAVING heads > 0
            ORDER BY heads DESC
        """).query().listOfRows();

        // 4. Potreros individuales con métricas de pastoreo rotativo, Carga EV/ha y datos de Croquis
        List<Map<String, Object>> rawPaddocks;
        try {
            rawPaddocks = jdbcClient.sql("""
                SELECT 
                    p.id, p.name, p.hectares, p.status, p.created_at,
                    p.forage_type, p.estimated_biomass_kg_dm_ha, p.geometry_geojson,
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
        } catch (Exception ex) {
            rawPaddocks = jdbcClient.sql("""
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
        }

        List<Map<String, Object>> paddocks = new ArrayList<>();
        int occupiedCount = 0;
        int overgrazingAlerts = 0;
        int recoveredCount = 0;
        int restingCount = 0;
        double ranchTotalWeight = 0.0;

        // Metadatos de diseño para el Croquis / Mapa Visual de Campo
        Map<String, Map<String, Object>> paddockLayouts = Map.of(
            "Potrero El Bajo", Map.of("grid_col", "1 / span 2", "grid_row", "1 / span 2", "forage_type", "Bajo Dulce Natural y Raigrás", "water_source", "Aguada y Bebedero Central"),
            "Lote Norte", Map.of("grid_col", "3 / span 2", "grid_row", "1 / span 2", "forage_type", "Pastura Consociada (Festuca / Trébol)", "water_source", "Molino Norte"),
            "Potrero El Molino", Map.of("grid_col", "1 / span 2", "grid_row", "3", "forage_type", "Agropiro y Lotus", "water_source", "Molino Histórico con Tanque Australiano"),
            "Potrero El Trébol", Map.of("grid_col", "3", "grid_row", "3", "forage_type", "Alfalfa Pura de Corte y Pastoreo", "water_source", "Bebedero Automatizado"),
            "Potrero Las Lagunas", Map.of("grid_col", "4", "grid_row", "3", "forage_type", "Pasto Natural de Cañada y Junco", "water_source", "Laguna Natural"),
            "Corral de Encierre & Feedlot", Map.of("grid_col", "1 / span 4", "grid_row", "4", "forage_type", "Comederos de Hormigón y Sombra", "water_source", "Red de Agua Presurizada")
        );

        List<Map<String, Object>> batchEvRows;
        try {
            batchEvRows = jdbcClient.sql("""
                SELECT lb.id, lb.paddock_id, lb.category_id, lb.name as batch_name, lb.head_count,
                       COALESCE(lb.physiological_state, 'general') as physiological_state,
                       COALESCE(lb.average_weight_kg, 0.0) as batch_weight_kg,
                       CASE WHEN lb.average_weight_kg > 0 THEN lb.average_weight_kg
                            WHEN lc.average_weight_kg > 0 THEN lc.average_weight_kg
                            ELSE 380.0 END as eff_weight,
                       COALESCE(lc.name, 'Sin categoría') as category_name
                FROM livestock_batches lb
                LEFT JOIN livestock_categories lc ON lb.category_id = lc.id
                WHERE lb.head_count > 0
                ORDER BY lb.head_count DESC, lb.name ASC
            """).query().listOfRows();
        } catch (Exception ex) {
            batchEvRows = jdbcClient.sql("""
                SELECT lb.id, lb.paddock_id, lb.category_id, lb.name as batch_name, lb.head_count,
                       'general' as physiological_state,
                       COALESCE(lb.average_weight_kg, 0.0) as batch_weight_kg,
                       CASE WHEN lb.average_weight_kg > 0 THEN lb.average_weight_kg
                            WHEN lc.average_weight_kg > 0 THEN lc.average_weight_kg
                            ELSE 380.0 END as eff_weight,
                       COALESCE(lc.name, 'Sin categoría') as category_name
                FROM livestock_batches lb
                LEFT JOIN livestock_categories lc ON lb.category_id = lc.id
                WHERE lb.head_count > 0
                ORDER BY lb.head_count DESC, lb.name ASC
            """).query().listOfRows();
        }

        Map<String, Double> evByPaddock = new HashMap<>();
        Map<String, List<Map<String, Object>>> batchesByPaddock = new HashMap<>();
        Map<String, Map<String, Long>> categoryCountsByPaddock = new LinkedHashMap<>();
        double ranchTotalEvSum = 0.0;
        for (Map<String, Object> b : batchEvRows) {
            String pid = java.util.Objects.toString(b.get("paddock_id"), null);
            long bHeads = ((Number) b.get("head_count")).longValue();
            double bWeight = ((Number) b.get("eff_weight")).doubleValue();
            String catName = java.util.Objects.toString(b.get("category_name"), "Sin categoría");
            double evHead = IntelligenceService.calculatePhysiologicalEvPerHead(
                    catName,
                    (String) b.get("physiological_state"),
                    bWeight
            );
            double batchEv = bHeads * evHead;
            ranchTotalEvSum += batchEv;
            if (pid != null) {
                evByPaddock.merge(pid, batchEv, Double::sum);
                Map<String, Object> batchItem = new LinkedHashMap<>();
                batchItem.put("id", java.util.Objects.toString(b.get("id"), null));
                batchItem.put("name", b.get("batch_name"));
                batchItem.put("category_id", java.util.Objects.toString(b.get("category_id"), null));
                batchItem.put("category_name", catName);
                batchItem.put("head_count", bHeads);
                batchItem.put("average_weight_kg", b.get("batch_weight_kg"));
                batchItem.put("physiological_state", b.get("physiological_state"));
                batchItem.put("ev", Math.round(batchEv * 100.0) / 100.0);
                batchesByPaddock.computeIfAbsent(pid, k -> new ArrayList<>()).add(batchItem);
                categoryCountsByPaddock
                        .computeIfAbsent(pid, k -> new LinkedHashMap<>())
                        .merge(catName, bHeads, Long::sum);
            }
        }

        for (Map<String, Object> r : rawPaddocks) {
            Map<String, Object> p = new HashMap<>(r);
            String paddockId = java.util.Objects.toString(r.get("id"), null);
            String paddockName = (String) r.get("name");
            double ha = ((Number) r.get("hectares")).doubleValue();
            long heads = ((Number) r.get("total_heads")).longValue();
            double totalWeight = ((Number) r.get("total_weight_kg")).doubleValue();
            ranchTotalWeight += totalWeight;

            double totalEv = Math.round(evByPaddock.getOrDefault(paddockId, totalWeight / 400.0) * 100.0) / 100.0;
            double stockingEvHa = ha > 0 ? Math.round((totalEv / ha) * 100.0) / 100.0 : 0.0;
            double stockingHeadsHa = ha > 0 ? Math.round((heads / ha) * 100.0) / 100.0 : 0.0;

            p.put("total_weight_kg", totalWeight);
            p.put("total_ev", totalEv);
            p.put("stocking_ev_ha", stockingEvHa);
            p.put("stocking_heads_ha", stockingHeadsHa);
            p.put("stocking_rate", stockingEvHa);

            // Carga y Semáforo Técnico Ganadero
            if (heads == 0) {
                p.put("stocking_level", "descanso");
                p.put("stocking_badge", "🌱 0.00 EV/ha (Descanso)");
                p.put("stocking_desc", "Potrero sin hacienda en descanso forrajero.");
            } else if (stockingEvHa < 0.40) {
                p.put("stocking_level", "baja_carga");
                p.put("stocking_badge", "🟡 " + String.format(Locale.US, "%.2f", stockingEvHa) + " EV/ha (Baja Carga)");
                p.put("stocking_desc", "Carga holgada / Subutilizado. Admite más cabezas.");
            } else if (stockingEvHa <= 1.25) {
                p.put("stocking_level", "optimo");
                p.put("stocking_badge", "🟢 " + String.format(Locale.US, "%.2f", stockingEvHa) + " EV/ha (Carga Óptima)");
                p.put("stocking_desc", "Presión de pastoreo equilibrada y sustentable.");
            } else {
                p.put("stocking_level", "sobrepastoreo");
                p.put("stocking_badge", "🔴 " + String.format(Locale.US, "%.2f", stockingEvHa) + " EV/ha (¡Alta Carga!)");
                p.put("stocking_desc", "¡Alerta sobrepastoreo crítico! Rotar hacienda para cuidar pastura.");
            }

            // Lotes activos y desglose por categoría en este potrero
            List<Map<String, Object>> paddockBatches = batchesByPaddock.getOrDefault(paddockId, List.of());
            Map<String, Long> catMap = categoryCountsByPaddock.getOrDefault(paddockId, Map.of());
            List<Map<String, Object>> categoriesBreakdown = catMap.entrySet().stream()
                    .map(e -> {
                        Map<String, Object> entry = new LinkedHashMap<>();
                        entry.put("category_name", e.getKey());
                        entry.put("heads", e.getValue());
                        return entry;
                    })
                    .toList();

            p.put("batches", paddockBatches);
            p.put("categories_breakdown", categoriesBreakdown);

            if (!paddockBatches.isEmpty()) {
                Map<String, Object> primaryBatch = paddockBatches.get(0);
                p.put("batch_name", paddockBatches.size() == 1 ? primaryBatch.get("name") : "Varios lotes (" + paddockBatches.size() + ")");
                p.put("category_name", categoriesBreakdown.size() == 1 ? primaryBatch.get("category_name") : "Mixto");
                p.put("batch_id", primaryBatch.get("id"));
            } else {
                p.put("batch_name", null);
                p.put("category_name", null);
                p.put("batch_id", null);
            }

            // Datos de Croquis
            Map<String, Object> layout = paddockLayouts.getOrDefault(paddockName, Map.of(
                "grid_col", "span 2", "grid_row", "auto", "forage_type", "Pastura de Campo", "water_source", "Bebedero"
            ));
            p.putAll(layout);

            if (heads > 0) {
                occupiedCount++;
                Optional<String> lastEntryDateOpt = jdbcClient.sql("""
                    SELECT MAX(movement_date) FROM livestock_movements WHERE destination_paddock_id = ?
                """).param(paddockId).query(String.class).optional();

                LocalDate entryDate = lastEntryDateOpt.filter(s -> !s.isBlank())
                        .map(LocalDate::parse)
                        .orElseGet(() -> {
                            String createdAt = (String) r.get("created_at");
                            if (createdAt != null && createdAt.length() >= 10) {
                                return LocalDate.parse(createdAt.substring(0, 10));
                            }
                            return today.minusDays(5);
                        });

                long days = Math.max(0, ChronoUnit.DAYS.between(entryDate, today));
                p.put("rotation_days", days);
                p.put("is_occupied", true);

                if (days <= 7) {
                    p.put("rotation_level", "optimo");
                    p.put("rotation_badge", "🟢 " + days + " días de pastoreo");
                    p.put("rotation_desc", "Pastura en estado óptimo. Forraje fresco.");
                } else if (days <= 14) {
                    p.put("rotation_level", "atencion");
                    p.put("rotation_badge", "🟡 " + days + " días de pastoreo");
                    p.put("rotation_desc", "Consumo medio. Planificar rotación próxima.");
                } else {
                    overgrazingAlerts++;
                    p.put("rotation_level", "sobrepastoreo");
                    p.put("rotation_badge", "🔴 " + days + " días (¡Alerta rotar!)");
                    p.put("rotation_desc", "¡Alerta sobrepastoreo crítico! Rotar para cuidar pastura.");
                }
            } else {
                Optional<String> lastExitDateOpt = jdbcClient.sql("""
                    SELECT MAX(movement_date) FROM livestock_movements WHERE origin_paddock_id = ?
                """).param(paddockId).query(String.class).optional();

                LocalDate exitDate = lastExitDateOpt.filter(s -> !s.isBlank())
                        .map(LocalDate::parse)
                        .orElseGet(() -> today.minusDays(30));

                long days = Math.max(0, ChronoUnit.DAYS.between(exitDate, today));
                p.put("rotation_days", days);
                p.put("is_occupied", false);

                if (days < 25) {
                    restingCount++;
                    p.put("rotation_level", "descanso");
                    p.put("rotation_badge", "🌱 " + days + " días de descanso");
                    p.put("rotation_desc", "Rebrote vegetativo de pastura en progreso.");
                } else {
                    recoveredCount++;
                    p.put("rotation_level", "recuperado");
                    p.put("rotation_badge", "🌿 " + days + " días (Listo para entrar)");
                    p.put("rotation_desc", "Potrero recuperado y listo para recibir hacienda.");
                }
            }

            paddocks.add(p);
        }

        Map<String, Object> rotationSummary = new LinkedHashMap<>();
        rotationSummary.put("occupied_count", occupiedCount);
        rotationSummary.put("overgrazing_alerts", overgrazingAlerts);
        rotationSummary.put("recovered_count", recoveredCount);
        rotationSummary.put("resting_count", restingCount);

        // 5. Insumos con stock bajo
        List<Map<String, Object>> criticalSupplies = jdbcClient.sql("""
            SELECT 
                s.id, s.name, s.unit_of_measure as unit, s.min_stock_alert as min_alert, s.supply_type as type,
                COALESCE(SUM(ss.current_quantity), 0.0) as current_stock
            FROM supplies s
            LEFT JOIN supply_stocks ss ON s.id = ss.supply_id
            GROUP BY s.id
            HAVING current_stock <= s.min_stock_alert
            ORDER BY current_stock ASC
        """).query().listOfRows();

        // 6. Alertas sanitarias de carencia activa
        String todayStr = today.toString();
        List<Map<String, Object>> rawWithdrawals = jdbcClient.sql("""
            SELECT 
                he.id, he.application_date, he.withdrawal_end_date, he.heads_treated,
                lb.name as batch_name, p.name as paddock_name, s.name as medicine_name
            FROM health_events he
            JOIN livestock_batches lb ON he.batch_id = lb.id
            JOIN paddocks p ON lb.paddock_id = p.id
            JOIN supplies s ON he.supply_id = s.id
            WHERE he.withdrawal_end_date >= ?
            ORDER BY he.withdrawal_end_date ASC
        """).param(todayStr).query().listOfRows();

        List<Map<String, Object>> activeWithdrawals = new ArrayList<>();
        for (Map<String, Object> rw : rawWithdrawals) {
            Map<String, Object> w = new HashMap<>(rw);
            String endDateStr = (String) rw.get("withdrawal_end_date");
            LocalDate endDate = LocalDate.parse(endDateStr);
            long daysLeft = ChronoUnit.DAYS.between(today, endDate) + 1;
            w.put("days_left", Math.max(0, daysLeft));
            activeWithdrawals.add(w);
        }

        // 7. Calendario de Campo y Semáforo de Tareas Semanales (Funcionalidad 2)
        List<Map<String, Object>> calendarTasks = buildCalendarTasks(today, paddocks);

        // 8. Ganancia Diaria de Peso (GDP) promedio del rodeo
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

        double totalGdp = 0.0;
        int countWithGdp = 0;
        for (List<Map<String, Object>> wList : weighingsByAnimal.values()) {
            if (wList.size() >= 2) {
                Map<String, Object> prev = wList.get(wList.size() - 2);
                Map<String, Object> last = wList.get(wList.size() - 1);
                try {
                    LocalDate d1 = LocalDate.parse((String) prev.get("event_date"));
                    LocalDate d2 = LocalDate.parse((String) last.get("event_date"));
                    long days = ChronoUnit.DAYS.between(d1, d2);
                    if (days > 0) {
                        double diff = ((Number) last.get("weight_kg")).doubleValue() - ((Number) prev.get("weight_kg")).doubleValue();
                        totalGdp += (diff / days);
                        countWithGdp++;
                    }
                } catch (Exception ignored) {}
            }
        }

        Double herdAvgGdp = countWithGdp > 0 ? Math.round((totalGdp / countWithGdp) * 100.0) / 100.0 : null;
        String herdGdpText = herdAvgGdp != null ? (herdAvgGdp > 0 ? "+" : "") + String.format(Locale.US, "%.2f", herdAvgGdp) + " kg/día" : "Sin datos";

        double ranchTotalEv = Math.round((ranchTotalEvSum > 0 ? ranchTotalEvSum : (ranchTotalWeight / 400.0)) * 100.0) / 100.0;
        double ranchAvgEvHa = totalHectares > 0 ? Math.round((ranchTotalEv / totalHectares) * 100.0) / 100.0 : 0.0;
        String ranchStockingBadge = (ranchAvgEvHa > 1.25 ? "🔴 " : (ranchAvgEvHa >= 0.40 ? "🟢 " : "🟡 ")) + String.format(Locale.US, "%.2f", ranchAvgEvHa) + " EV/ha";

        Map<String, Object> result = new LinkedHashMap<>();
        result.put("total_heads", totalHeads);
        result.put("total_paddocks", totalPaddocks);
        result.put("total_hectares", totalHectares);
        result.put("stocking_rate", ranchAvgEvHa);
        result.put("ranch_total_ev", ranchTotalEv);
        result.put("ranch_avg_ev_ha", ranchAvgEvHa);
        result.put("ranch_stocking_badge", ranchStockingBadge);
        result.put("categories", categories);
        result.put("paddocks", paddocks);
        result.put("rotation_summary", rotationSummary);
        result.put("critical_supplies", criticalSupplies);
        result.put("active_withdrawals", activeWithdrawals);
        result.put("calendar_tasks", calendarTasks);
        result.put("herd_avg_gdp", herdAvgGdp);
        result.put("herd_gdp_text", herdGdpText);

        // 9. Alertas de Calendario Sanitario Preventivo
        List<Map<String, Object>> sanitaryAlerts = new ArrayList<>();
        int overdueCampaignsCount = 0;
        int upcomingCampaignsCount = 0;
        try {
            List<Map<String, Object>> pendingCampaigns = jdbcClient.sql("""
                SELECT sc.id, sc.name, sc.campaign_type, sc.scheduled_date,
                       lb.name as batch_name, lc.name as category_name, s.name as supply_name
                FROM sanitary_campaigns sc
                LEFT JOIN livestock_batches lb ON sc.target_batch_id = lb.id
                LEFT JOIN livestock_categories lc ON sc.target_category_id = lc.id
                LEFT JOIN supplies s ON sc.supply_id = s.id
                WHERE sc.status IN ('pendiente', 'vencida')
                ORDER BY sc.scheduled_date ASC
            """).query().listOfRows();

            for (Map<String, Object> c : pendingCampaigns) {
                String schedStr = (String) c.get("scheduled_date");
                if (schedStr == null || schedStr.isBlank()) continue;
                try {
                    long days = ChronoUnit.DAYS.between(today, LocalDate.parse(schedStr));
                    if (days < 0) {
                        overdueCampaignsCount++;
                        Map<String, Object> alert = new HashMap<>(c);
                        alert.put("computed_status", "vencida");
                        alert.put("days_until_due", days);
                        sanitaryAlerts.add(alert);
                    } else if (days <= 15) {
                        upcomingCampaignsCount++;
                        Map<String, Object> alert = new HashMap<>(c);
                        alert.put("computed_status", "proxima");
                        alert.put("days_until_due", days);
                        sanitaryAlerts.add(alert);
                    }
                } catch (Exception ignored) {}
            }
        } catch (Exception ignored) {
            // Compatibilidad con esquemas de prueba sin tabla sanitary_campaigns
        }

        result.put("overdue_campaigns_count", overdueCampaignsCount);
        result.put("upcoming_campaigns_count", upcomingCampaignsCount);
        result.put("sanitary_alerts", sanitaryAlerts);

        return result;
    }

    private List<Map<String, Object>> buildCalendarTasks(LocalDate today, List<Map<String, Object>> paddocks) {
        List<Map<String, Object>> tasks = new ArrayList<>();

        // A. Partos Próximos (≤ 45 días)
        List<Map<String, Object>> pregnantCows = jdbcClient.sql("""
            SELECT a.id, a.tag_number, a.name, a.expected_calving_date, a.breed,
                   COALESCE(p.name, pb.name) as paddock_name
            FROM individual_animals a
            LEFT JOIN livestock_batches lb ON a.batch_id = lb.id
            LEFT JOIN paddocks p ON a.paddock_id = p.id
            LEFT JOIN paddocks pb ON lb.paddock_id = pb.id
            WHERE a.reproductive_status = 'prenada' AND a.expected_calving_date IS NOT NULL
            ORDER BY a.expected_calving_date ASC
        """).query().listOfRows();

        for (Map<String, Object> cow : pregnantCows) {
            String calvingDateStr = (String) cow.get("expected_calving_date");
            try {
                LocalDate cDate = LocalDate.parse(calvingDateStr);
                long days = ChronoUnit.DAYS.between(today, cDate);
                if (days <= 60) {
                    Map<String, Object> task = new LinkedHashMap<>();
                    task.put("id", UUID.randomUUID().toString());
                    task.put("category", "parto");
                    task.put("urgency", days <= 7 ? "urgente" : (days <= 20 ? "atencion" : "programado"));
                    task.put("title", "Parto Próximo: Vaca " + cow.get("tag_number") + (cow.get("name") != null ? " (" + cow.get("name") + ")" : ""));
                    task.put("subtitle", (days > 0 ? "Faltan " + days + " días para parir" : (days == 0 ? "¡Parto previsto HOY!" : "Cumplido hace " + (-days) + "d")) + " • " + cow.get("paddock_name"));
                    task.put("date_label", calvingDateStr);
                    task.put("days_left", days);
                    task.put("target_tab", "caravanas");
                    task.put("action_label", "Ver Ficha Vaca");
                    task.put("target_id", cow.get("id"));
                    tasks.add(task);
                }
            } catch (Exception ignored) {}
        }

        // B. Alertas de Sobrepastoreo (> 14 días)
        for (Map<String, Object> pad : paddocks) {
            if ("sobrepastoreo".equals(pad.get("rotation_level"))) {
                Map<String, Object> task = new LinkedHashMap<>();
                task.put("id", UUID.randomUUID().toString());
                task.put("category", "pastoreo");
                task.put("urgency", "urgente");
                task.put("title", "Rotar Hacienda: " + pad.get("name"));
                task.put("subtitle", "Lleva " + pad.get("rotation_days") + " días continuos de carga (" + pad.get("total_heads") + " cab). Rotar para cuidar pastizal.");
                task.put("date_label", "Inmediato");
                task.put("days_left", 0);
                task.put("target_tab", "croquis");
                task.put("action_label", "Rotar Ahora");
                task.put("target_id", pad.get("id"));
                tasks.add(task);
            } else if ("recuperado".equals(pad.get("rotation_level"))) {
                Map<String, Object> task = new LinkedHashMap<>();
                task.put("id", UUID.randomUUID().toString());
                task.put("category", "potrero_listo");
                task.put("urgency", "al_dia");
                task.put("title", "Potrero Listo: " + pad.get("name"));
                task.put("subtitle", "Completó " + pad.get("rotation_days") + " días de descanso. Pastura recuperada y lista para recibir hacienda.");
                task.put("date_label", "Disponible");
                task.put("days_left", 0);
                task.put("target_tab", "croquis");
                task.put("action_label", "Mudar Aquí");
                task.put("target_id", pad.get("id"));
                tasks.add(task);
            }
        }

        // C. Salidas de Carencia Farmacológica (próximos 25 días)
        List<Map<String, Object>> withdrawals = jdbcClient.sql("""
            SELECT he.id, he.withdrawal_end_date, s.name as medicine_name, lb.name as batch_name
            FROM health_events he
            JOIN supplies s ON he.supply_id = s.id
            JOIN livestock_batches lb ON he.batch_id = lb.id
            WHERE he.withdrawal_end_date >= ?
            ORDER BY he.withdrawal_end_date ASC
            LIMIT 5
        """).param(today.toString()).query().listOfRows();

        for (Map<String, Object> w : withdrawals) {
            String endDateStr = (String) w.get("withdrawal_end_date");
            try {
                LocalDate eDate = LocalDate.parse(endDateStr);
                long days = ChronoUnit.DAYS.between(today, eDate);
                Map<String, Object> task = new LinkedHashMap<>();
                task.put("id", UUID.randomUUID().toString());
                task.put("category", "carencia");
                task.put("urgency", days <= 3 ? "urgente" : "programado");
                task.put("title", "Liberación de Carencia: " + w.get("batch_name"));
                task.put("subtitle", "Cumple tiempo de espera de " + w.get("medicine_name") + " en " + days + " días. Quedará apto para faena.");
                task.put("date_label", endDateStr);
                task.put("days_left", days);
                task.put("target_tab", "tratamientos");
                task.put("action_label", "Libro Sanitario");
                task.put("target_id", w.get("id"));
                tasks.add(task);
            } catch (Exception ignored) {}
        }

        // D. Animales Listos o Próximos a Peso de Faena (Proyección de Crecimiento)
        List<Map<String, Object>> slaughterCandidates = jdbcClient.sql("""
            SELECT a.id, a.tag_number, a.name, a.weight_kg, COALESCE(a.target_weight_kg, 420.0) as target_weight_kg,
                   a.slaughter_target_date, COALESCE(p.name, pb.name) as paddock_name
            FROM individual_animals a
            LEFT JOIN livestock_batches lb ON a.batch_id = lb.id
            LEFT JOIN paddocks p ON a.paddock_id = p.id
            LEFT JOIN paddocks pb ON lb.paddock_id = pb.id
            WHERE a.status = 'activo' AND a.weight_kg > 0 AND (a.weight_kg >= COALESCE(a.target_weight_kg, 420.0) * 0.88 OR a.slaughter_target_date IS NOT NULL)
            ORDER BY a.weight_kg DESC
            LIMIT 6
        """).query().listOfRows();

        for (Map<String, Object> sa : slaughterCandidates) {
            double w = ((Number) sa.get("weight_kg")).doubleValue();
            double tw = ((Number) sa.get("target_weight_kg")).doubleValue();
            boolean isReady = w >= tw;
            String sDateStr = (String) sa.get("slaughter_target_date");
            long days = 0;
            if (sDateStr != null && !sDateStr.isBlank()) {
                try {
                    LocalDate sDate = LocalDate.parse(sDateStr);
                    days = Math.max(0, ChronoUnit.DAYS.between(today, sDate));
                } catch (Exception ignored) {}
            } else if (!isReady) {
                days = (long) Math.ceil((tw - w) / 0.70); // Estimado a 700g/d
            }

            Map<String, Object> task = new LinkedHashMap<>();
            task.put("id", UUID.randomUUID().toString());
            task.put("category", "faena");
            task.put("urgency", isReady || days <= 7 ? "urgente" : "programado");
            task.put("title", (isReady ? "🎉 Listo para Faena: Caravana " : "🎯 Próximo a Faena: Caravana ") + sa.get("tag_number") + (sa.get("name") != null ? " (" + sa.get("name") + ")" : ""));
            task.put("subtitle", (isReady ? ("¡Objetivo superado! " + (int)w + " kg alcanzados (Objetivo: " + (int)tw + " kg)") : ("Faltan " + (int)(tw - w) + " kg (" + (int)w + "/" + (int)tw + " kg • ~" + days + " días)")) + " • " + sa.get("paddock_name"));
            task.put("date_label", isReady ? "¡Listo Cargar!" : (sDateStr != null ? sDateStr : ("~" + days + "d")));
            task.put("days_left", days);
            task.put("target_tab", isReady ? "guias" : "caravanas");
            task.put("action_label", isReady ? "Emitir Guía" : "Ver Ficha");
            task.put("target_id", sa.get("id"));
            tasks.add(task);
        }

        // E. Campañas Sanitarias Preventivas (Vencidas o Próximas ≤ 15 días)
        try {
            List<Map<String, Object>> campaigns = jdbcClient.sql("""
                SELECT sc.id, sc.name, sc.campaign_type, sc.scheduled_date,
                       COALESCE(lb.name, lc.name, 'Todo el rodeo') as target_name
                FROM sanitary_campaigns sc
                LEFT JOIN livestock_batches lb ON sc.target_batch_id = lb.id
                LEFT JOIN livestock_categories lc ON sc.target_category_id = lc.id
                WHERE sc.status IN ('pendiente', 'vencida')
                ORDER BY sc.scheduled_date ASC
                LIMIT 6
            """).query().listOfRows();

            for (Map<String, Object> c : campaigns) {
                String schedStr = (String) c.get("scheduled_date");
                if (schedStr == null || schedStr.isBlank()) continue;
                try {
                    long days = ChronoUnit.DAYS.between(today, LocalDate.parse(schedStr));
                    if (days <= 15) {
                        Map<String, Object> task = new LinkedHashMap<>();
                        task.put("id", UUID.randomUUID().toString());
                        task.put("category", "sanidad_programada");
                        task.put("urgency", days < 0 ? "urgente" : (days <= 5 ? "atencion" : "programado"));
                        task.put("title", (days < 0 ? "⚠️ Campaña Vencida: " : "📅 Campaña Sanitaria: ") + c.get("name"));
                        task.put("subtitle", (days < 0 ? "Vencida hace " + (-days) + "d" : (days == 0 ? "¡Vence HOY!" : "En " + days + " días")) + " • " + c.get("target_name"));
                        task.put("date_label", schedStr);
                        task.put("days_left", days);
                        task.put("target_tab", "plan_sanitario");
                        task.put("action_label", "Plan Sanitario");
                        task.put("target_id", c.get("id"));
                        tasks.add(task);
                    }
                } catch (Exception ignored) {}
            }
        } catch (Exception ignored) {}

        // Ordenar: urgentes primero
        tasks.sort((t1, t2) -> {
            int u1 = "urgente".equals(t1.get("urgency")) ? 0 : ("atencion".equals(t1.get("urgency")) ? 1 : 2);
            int u2 = "urgente".equals(t2.get("urgency")) ? 0 : ("atencion".equals(t2.get("urgency")) ? 1 : 2);
            return Integer.compare(u1, u2);
        });

        return tasks;
    }
}
