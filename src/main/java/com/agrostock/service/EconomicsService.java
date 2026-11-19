package com.agrostock.service;

import com.agrostock.dto.MarketPriceUpdate;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

import java.util.*;

@Service
public class EconomicsService {

    private final JdbcClient jdbcClient;

    public EconomicsService(JdbcClient jdbcClient) {
        this.jdbcClient = jdbcClient;
    }

    /**
     * Resumen Económico General y Valuación del Rodeo en Pie
     */
    public Map<String, Object> getEconomicsSummary() {
        // 1. Obtener precios de mercado por categoría
        Map<String, Double> marketPriceMap = getMarketPricesMap();

        // 2. Obtener lotes de hacienda
        List<Map<String, Object>> batches = jdbcClient.sql("""
            SELECT 
                lb.id, lb.name as batch_name, lb.head_count, lb.average_weight_kg,
                lc.name as category_name, p.name as paddock_name
            FROM livestock_batches lb
            JOIN livestock_categories lc ON lb.category_id = lc.id
            JOIN paddocks p ON lb.paddock_id = p.id
            WHERE lb.head_count > 0
            ORDER BY lb.name ASC
        """).query().listOfRows();

        double totalValuation = 0.0;
        double totalWeightKg = 0.0;
        long totalHeads = 0;
        List<Map<String, Object>> batchValuations = new ArrayList<>();

        for (Map<String, Object> b : batches) {
            Map<String, Object> bv = new HashMap<>(b);
            long count = ((Number) b.get("head_count")).longValue();
            double avgWeight = ((Number) b.get("average_weight_kg")).doubleValue();
            String catName = (String) b.get("category_name");

            double pricePerKg = marketPriceMap.getOrDefault(catName, 2100.0);
            double batchWeight = count * avgWeight;
            double batchValue = batchWeight * pricePerKg;

            totalHeads += count;
            totalWeightKg += batchWeight;
            totalValuation += batchValue;

            bv.put("price_per_kg", pricePerKg);
            bv.put("batch_weight_kg", Math.round(batchWeight * 10.0) / 10.0);
            bv.put("batch_valuation", Math.round(batchValue));
            bv.put("value_per_head", count > 0 ? Math.round(batchValue / count) : 0);

            batchValuations.add(bv);
        }

        // 3. Obtener superficie total para valor por hectárea
        Double totalHectares = jdbcClient.sql("SELECT COALESCE(SUM(hectares), 1.0) FROM paddocks")
                .query(Double.class).single();
        if (totalHectares == null || totalHectares <= 0) totalHectares = 1.0;

        double weightedAvgPriceKg = totalWeightKg > 0 ? Math.round((totalValuation / totalWeightKg) * 100.0) / 100.0 : 0.0;
        double avgValuePerHead = totalHeads > 0 ? Math.round(totalValuation / totalHeads) : 0.0;
        double valuationPerHa = Math.round(totalValuation / totalHectares);

        // 4. Costos Sanitarios reales acumulados en health_events
        Double totalHealthCosts = jdbcClient.sql("""
            SELECT COALESCE(SUM(he.heads_treated * COALESCE(s.unit_cost, 0.0)), 0.0)
            FROM health_events he
            JOIN supplies s ON he.supply_id = s.id
        """).query(Double.class).single();
        if (totalHealthCosts == null) totalHealthCosts = 0.0;

        // 5. Costo Operativo y Forrajero estimado (Base $180 / cab / día para un ciclo promedio de 90 días)
        double estimatedDailyCostPerHead = 180.0;
        double cycleDays = 90.0;
        double estimatedOperationalCost = totalHeads * estimatedDailyCostPerHead * cycleDays;

        // Costo de compra inicial estimado (~60% del valor actual de mercado)
        double estimatedInitialAssetCost = totalValuation * 0.60;
        double totalEstimatedCost = estimatedInitialAssetCost + totalHealthCosts + estimatedOperationalCost;

        // Margen Bruto Proyectado
        double grossMargin = Math.max(0.0, totalValuation - totalEstimatedCost);
        double grossMarginPct = totalValuation > 0 ? Math.round((grossMargin / totalValuation) * 1000.0) / 10.0 : 0.0;
        double marginPerHead = totalHeads > 0 ? Math.round(grossMargin / totalHeads) : 0.0;
        double marginPerHectare = Math.round(grossMargin / totalHectares);

        // Costo del Kilo Producido (KPI Clave Ganadero)
        // Kilos ganados estimados = 40% del peso actual
        double estimatedKilosProduced = totalWeightKg * 0.40;
        double costPerKgProduced = estimatedKilosProduced > 0 
                ? Math.round(((totalHealthCosts + estimatedOperationalCost) / estimatedKilosProduced) * 100.0) / 100.0 
                : 0.0;

        Map<String, Object> summary = new LinkedHashMap<>();
        summary.put("total_livestock_valuation", Math.round(totalValuation));
        summary.put("total_heads", totalHeads);
        summary.put("total_weight_kg", Math.round(totalWeightKg));
        summary.put("weighted_avg_price_per_kg", weightedAvgPriceKg);
        summary.put("avg_value_per_head", avgValuePerHead);
        summary.put("valuation_per_hectare", valuationPerHa);
        summary.put("total_hectares", totalHectares);

        // Métricas de Margen y Costos
        summary.put("accumulated_health_cost", Math.round(totalHealthCosts));
        summary.put("estimated_operational_cost", Math.round(estimatedOperationalCost));
        summary.put("projected_gross_margin", Math.round(grossMargin));
        summary.put("projected_gross_margin_pct", grossMarginPct);
        summary.put("margin_per_head", marginPerHead);
        summary.put("margin_per_hectare", marginPerHectare);
        summary.put("cost_per_kg_produced", costPerKgProduced);

        summary.put("batch_valuations", batchValuations);

        return summary;
    }

    /**
     * Listado de Precios de Mercado por Categoría
     */
    public List<Map<String, Object>> getMarketPrices() {
        return jdbcClient.sql("""
            SELECT category_name, price_per_kg, updated_at
            FROM market_prices
            ORDER BY price_per_kg DESC
        """).query().listOfRows();
    }

    /**
     * Actualizar o Registrar Precio de Mercado para una Categoría
     */
    public Map<String, Object> updateMarketPrice(String categoryName, MarketPriceUpdate dto) {
        if (dto.price_per_kg() == null || dto.price_per_kg() <= 0) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "El precio por kilo debe ser un valor positivo");
        }

        jdbcClient.sql("""
            INSERT INTO market_prices (category_name, price_per_kg, updated_at)
            VALUES (?, ?, datetime('now', 'localtime'))
            ON CONFLICT(category_name) DO UPDATE SET
                price_per_kg = excluded.price_per_kg,
                updated_at = datetime('now', 'localtime')
        """).params(categoryName.trim(), dto.price_per_kg()).update();

        return Map.of("status", "success", "category_name", categoryName, "price_per_kg", dto.price_per_kg());
    }

    /**
     * Detalle Económico por Lote Individual
     */
    public List<Map<String, Object>> getBatchEconomics() {
        Map<String, Double> marketPriceMap = getMarketPricesMap();

        List<Map<String, Object>> batches = jdbcClient.sql("""
            SELECT 
                lb.id, lb.name as batch_name, lb.head_count, lb.average_weight_kg,
                lc.name as category_name, p.name as paddock_name
            FROM livestock_batches lb
            JOIN livestock_categories lc ON lb.category_id = lc.id
            JOIN paddocks p ON lb.paddock_id = p.id
            ORDER BY lb.name ASC
        """).query().listOfRows();

        List<Map<String, Object>> result = new ArrayList<>();

        for (Map<String, Object> b : batches) {
            Map<String, Object> item = new HashMap<>(b);
            String batchId = (String) b.get("id");
            long heads = ((Number) b.get("head_count")).longValue();
            double avgWeight = ((Number) b.get("average_weight_kg")).doubleValue();
            String cat = (String) b.get("category_name");

            double pricePerKg = marketPriceMap.getOrDefault(cat, 2100.0);
            double totalWeight = heads * avgWeight;
            double valuation = totalWeight * pricePerKg;

            // Costo sanitario específico del lote
            Double healthCost = jdbcClient.sql("""
                SELECT COALESCE(SUM(he.heads_treated * COALESCE(s.unit_cost, 0.0)), 0.0)
                FROM health_events he
                JOIN supplies s ON he.supply_id = s.id
                WHERE he.batch_id = ?
            """).param(batchId).query(Double.class).single();
            if (healthCost == null) healthCost = 0.0;

            double operationalCost = heads * 180.0 * 90.0;
            double initialAssetCost = valuation * 0.60;
            double netMargin = Math.max(0.0, valuation - (initialAssetCost + healthCost + operationalCost));

            item.put("price_per_kg", pricePerKg);
            item.put("total_weight_kg", Math.round(totalWeight));
            item.put("valuation", Math.round(valuation));
            item.put("health_expenses", Math.round(healthCost));
            item.put("estimated_margin", Math.round(netMargin));
            item.put("margin_per_head", heads > 0 ? Math.round(netMargin / heads) : 0);

            result.add(item);
        }

        return result;
    }

    private Map<String, Double> getMarketPricesMap() {
        List<Map<String, Object>> rows = jdbcClient.sql("SELECT category_name, price_per_kg FROM market_prices")
                .query().listOfRows();
        Map<String, Double> map = new HashMap<>();
        for (Map<String, Object> r : rows) {
            map.put((String) r.get("category_name"), ((Number) r.get("price_per_kg")).doubleValue());
        }
        return map;
    }
}
