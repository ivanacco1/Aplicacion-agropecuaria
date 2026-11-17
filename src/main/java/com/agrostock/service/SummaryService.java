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

        // 4. Potreros individuales con métricas de pastoreo rotativo (Funcionalidad 5)
        List<Map<String, Object>> rawPaddocks = jdbcClient.sql("""
            SELECT 
                p.id, p.name, p.hectares, p.status, p.created_at,
                COALESCE(SUM(lb.head_count), 0) as total_heads
            FROM paddocks p
            LEFT JOIN livestock_batches lb ON p.id = lb.paddock_id
            GROUP BY p.id
            ORDER BY p.name ASC
        """).query().listOfRows();

        List<Map<String, Object>> paddocks = new ArrayList<>();
        int occupiedCount = 0;
        int overgrazingAlerts = 0;
        int recoveredCount = 0;
        int restingCount = 0;

        for (Map<String, Object> r : rawPaddocks) {
            Map<String, Object> p = new HashMap<>(r);
            String paddockId = (String) r.get("id");
            double ha = ((Number) r.get("hectares")).doubleValue();
            long heads = ((Number) r.get("total_heads")).longValue();
            double rate = ha > 0 ? Math.round((heads / ha) * 100.0) / 100.0 : 0.0;
            p.put("stocking_rate", rate);

            if (heads > 0) {
                occupiedCount++;
                // Fecha de último ingreso al potrero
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
                // Fecha de última salida del potrero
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

        // Resumen general de pastoreo rotativo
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

        Map<String, Object> result = new LinkedHashMap<>();
        result.put("total_heads", totalHeads);
        result.put("total_paddocks", totalPaddocks);
        result.put("total_hectares", totalHectares);
        result.put("stocking_rate", stockingRate);
        result.put("categories", categories);
        result.put("paddocks", paddocks);
        result.put("rotation_summary", rotationSummary);
        result.put("critical_supplies", criticalSupplies);
        result.put("active_withdrawals", activeWithdrawals);

        return result;
    }
}
