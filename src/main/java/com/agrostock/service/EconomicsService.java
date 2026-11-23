package com.agrostock.service;

import com.agrostock.dto.BatchExpenseCreate;
import com.agrostock.dto.MarketPriceUpdate;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

import java.time.LocalDate;
import java.util.*;

@Service
public class EconomicsService {

    private final JdbcClient jdbcClient;

    public EconomicsService(JdbcClient jdbcClient) {
        this.jdbcClient = jdbcClient;
    }

    public static final double DEFAULT_SHRINKAGE_PCT = 6.0;

    /**
     * Resumen Económico General y Valuación del Rodeo en Pie (con desbaste por defecto 6%)
     */
    public Map<String, Object> getEconomicsSummary() {
        return getEconomicsSummary(DEFAULT_SHRINKAGE_PCT);
    }

    /**
     * Resumen Económico General y Valuación del Rodeo en Pie con desbaste comercial configurable (5-8% estándar INTA/Cañuelas)
     */
    public Map<String, Object> getEconomicsSummary(double shrinkagePct) {
        double safeShrinkage = Math.max(0.0, Math.min(20.0, shrinkagePct));
        double netFactor = 1.0 - (safeShrinkage / 100.0);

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
            double netBatchWeight = batchWeight * netFactor;
            double batchValue = batchWeight * pricePerKg;
            double netBatchValue = netBatchWeight * pricePerKg;

            totalHeads += count;
            totalWeightKg += batchWeight;
            totalValuation += batchValue;

            bv.put("price_per_kg", pricePerKg);
            bv.put("batch_weight_kg", Math.round(batchWeight * 10.0) / 10.0);
            bv.put("net_batch_weight_kg", Math.round(netBatchWeight * 10.0) / 10.0);
            bv.put("batch_valuation", Math.round(batchValue));
            bv.put("net_batch_valuation", Math.round(netBatchValue));
            bv.put("value_per_head", count > 0 ? Math.round(batchValue / count) : 0);

            batchValuations.add(bv);
        }

        double netCommercialWeightKg = totalWeightKg * netFactor;
        double netLivestockValuation = totalValuation * netFactor;

        // 3. Obtener superficie total para valor por hectárea
        Double totalHectares = jdbcClient.sql("SELECT COALESCE(SUM(hectares), 1.0) FROM paddocks")
                .query(Double.class).single();
        if (totalHectares == null || totalHectares <= 0) totalHectares = 1.0;

        double weightedAvgPriceKg = totalWeightKg > 0 ? Math.round((totalValuation / totalWeightKg) * 100.0) / 100.0 : 0.0;
        double avgValuePerHead = totalHeads > 0 ? Math.round(totalValuation / totalHeads) : 0.0;
        double netAvgValuePerHead = totalHeads > 0 ? Math.round(netLivestockValuation / totalHeads) : 0.0;
        double valuationPerHa = Math.round(totalValuation / totalHectares);

        // 4. Costos Sanitarios reales acumulados en health_events
        Double totalHealthCosts = jdbcClient.sql("""
            SELECT COALESCE(SUM(he.heads_treated * COALESCE(s.unit_cost, 0.0)), 0.0)
            FROM health_events he
            JOIN supplies s ON he.supply_id = s.id
        """).query(Double.class).single();
        if (totalHealthCosts == null) totalHealthCosts = 0.0;

        // 5. Gastos Directos Reales imputados en batch_expenses (sin constantes mágicas)
        double totalDirectExpenses = queryTotalDirectExpenses(null);
        double totalRealCosts = totalHealthCosts + totalDirectExpenses;

        // Resultado Neto Real sobre Valuación Bruta y Neta Desbastada
        double grossMargin = totalValuation - totalRealCosts;
        double netCommercialMargin = netLivestockValuation - totalRealCosts;
        double grossMarginPct = totalValuation > 0 ? Math.round((grossMargin / totalValuation) * 1000.0) / 10.0 : 0.0;
        double netMarginPct = netLivestockValuation > 0 ? Math.round((netCommercialMargin / netLivestockValuation) * 1000.0) / 10.0 : 0.0;
        double marginPerHead = totalHeads > 0 ? Math.round(grossMargin / totalHeads) : 0.0;
        double marginPerHectare = Math.round(grossMargin / totalHectares);

        // Costo Real Acumulado por Kilo en Pie ($/kg) basado únicamente en gastos registrados
        double costPerKgLive = totalWeightKg > 0
                ? Math.round((totalRealCosts / totalWeightKg) * 100.0) / 100.0
                : 0.0;

        Map<String, Object> summary = new LinkedHashMap<>();
        summary.put("shrinkage_pct", safeShrinkage);
        summary.put("total_livestock_valuation", Math.round(totalValuation));
        summary.put("gross_livestock_valuation", Math.round(totalValuation));
        summary.put("net_livestock_valuation", Math.round(netLivestockValuation));
        summary.put("total_heads", totalHeads);
        summary.put("total_weight_kg", Math.round(totalWeightKg));
        summary.put("gross_live_weight_kg", Math.round(totalWeightKg));
        summary.put("net_commercial_weight_kg", Math.round(netCommercialWeightKg));
        summary.put("weighted_avg_price_per_kg", weightedAvgPriceKg);
        summary.put("avg_value_per_head", avgValuePerHead);
        summary.put("net_avg_value_per_head", netAvgValuePerHead);
        summary.put("valuation_per_hectare", valuationPerHa);
        summary.put("total_hectares", totalHectares);

        // Métricas de Margen y Costos Reales (100% trazables)
        summary.put("accumulated_health_cost", Math.round(totalHealthCosts));
        summary.put("direct_expenses", Math.round(totalDirectExpenses));
        summary.put("total_real_costs", Math.round(totalRealCosts));
        summary.put("estimated_operational_cost", Math.round(totalDirectExpenses));
        summary.put("projected_gross_margin", Math.round(grossMargin));
        summary.put("net_commercial_margin", Math.round(netCommercialMargin));
        summary.put("projected_gross_margin_pct", grossMarginPct);
        summary.put("net_commercial_margin_pct", netMarginPct);
        summary.put("margin_per_head", marginPerHead);
        summary.put("margin_per_hectare", marginPerHectare);
        summary.put("cost_per_kg_produced", costPerKgLive);
        summary.put("cost_per_kg_live", costPerKgLive);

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
     * Detalle Económico por Lote Individual (con desbaste por defecto 6%)
     */
    public List<Map<String, Object>> getBatchEconomics() {
        return getBatchEconomics(DEFAULT_SHRINKAGE_PCT);
    }

    public List<Map<String, Object>> getBatchEconomics(double shrinkagePct) {
        double safeShrinkage = Math.max(0.0, Math.min(20.0, shrinkagePct));
        double netFactor = 1.0 - (safeShrinkage / 100.0);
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
            double netWeight = totalWeight * netFactor;
            double valuation = totalWeight * pricePerKg;
            double netValuation = netWeight * pricePerKg;

            // Costo sanitario específico del lote
            Double healthCost = jdbcClient.sql("""
                SELECT COALESCE(SUM(he.heads_treated * COALESCE(s.unit_cost, 0.0)), 0.0)
                FROM health_events he
                JOIN supplies s ON he.supply_id = s.id
                WHERE he.batch_id = ?
            """).param(batchId).query(Double.class).single();
            if (healthCost == null) healthCost = 0.0;

            // Gastos directos reales imputados al lote (alimento, rollos, compras, flete, etc.)
            double directExpenses = queryTotalDirectExpenses(batchId);
            double totalCosts = healthCost + directExpenses;
            double netMargin = netValuation - totalCosts;

            item.put("shrinkage_pct", safeShrinkage);
            item.put("price_per_kg", pricePerKg);
            item.put("total_weight_kg", Math.round(totalWeight));
            item.put("net_weight_kg", Math.round(netWeight));
            item.put("valuation", Math.round(valuation));
            item.put("net_valuation", Math.round(netValuation));
            item.put("health_expenses", Math.round(healthCost));
            item.put("direct_expenses", Math.round(directExpenses));
            item.put("total_costs", Math.round(totalCosts));
            item.put("estimated_margin", Math.round(netMargin));
            item.put("margin_per_head", heads > 0 ? Math.round(netMargin / heads) : 0);

            result.add(item);
        }

        return result;
    }

    /**
     * Libro de Gastos Directos Reales imputables a lotes
     */
    public List<Map<String, Object>> getBatchExpenses(String batchId) {
        try {
            if (batchId != null && !batchId.isBlank()) {
                return jdbcClient.sql("""
                    SELECT be.id, be.batch_id, lb.name as batch_name, be.expense_type,
                           be.description, be.amount, be.expense_date, be.created_at
                    FROM batch_expenses be
                    JOIN livestock_batches lb ON be.batch_id = lb.id
                    WHERE be.batch_id = ?
                    ORDER BY be.expense_date DESC, be.created_at DESC
                """).param(batchId).query().listOfRows();
            }
            return jdbcClient.sql("""
                SELECT be.id, be.batch_id, lb.name as batch_name, be.expense_type,
                       be.description, be.amount, be.expense_date, be.created_at
                FROM batch_expenses be
                JOIN livestock_batches lb ON be.batch_id = lb.id
                ORDER BY be.expense_date DESC, be.created_at DESC
                LIMIT 100
            """).query().listOfRows();
        } catch (Exception e) {
            return List.of();
        }
    }

    public Map<String, Object> createBatchExpense(BatchExpenseCreate dto) {
        if (dto == null || dto.batch_id() == null || dto.batch_id().isBlank()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Debe seleccionar un lote");
        }
        if (dto.amount() == null || dto.amount() <= 0) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "El monto del gasto debe ser mayor a 0");
        }
        if (dto.description() == null || dto.description().isBlank()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "La descripción del gasto es obligatoria");
        }

        Integer exists = jdbcClient.sql("SELECT COUNT(*) FROM livestock_batches WHERE id = ?")
                .param(dto.batch_id()).query(Integer.class).single();
        if (exists == null || exists == 0) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Lote no encontrado");
        }

        String id = UUID.randomUUID().toString();
        String expenseType = (dto.expense_type() != null && !dto.expense_type().isBlank()) ? dto.expense_type().trim() : "alimentacion";
        String expenseDate = (dto.expense_date() != null && !dto.expense_date().isBlank()) ? dto.expense_date().trim() : LocalDate.now().toString();

        jdbcClient.sql("""
            INSERT INTO batch_expenses (id, batch_id, expense_type, description, amount, expense_date)
            VALUES (?, ?, ?, ?, ?, ?)
        """).params(id, dto.batch_id(), expenseType, dto.description().trim(), dto.amount(), expenseDate).update();

        return Map.of(
            "id", id,
            "status", "success",
            "batch_id", dto.batch_id(),
            "expense_type", expenseType,
            "amount", dto.amount()
        );
    }

    public Map<String, Object> deleteBatchExpense(String id) {
        int rows = jdbcClient.sql("DELETE FROM batch_expenses WHERE id = ?").param(id).update();
        if (rows == 0) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Gasto no encontrado");
        }
        return Map.of("id", id, "status", "success");
    }

    private double queryTotalDirectExpenses(String batchId) {
        try {
            Double sum;
            if (batchId != null) {
                sum = jdbcClient.sql("SELECT COALESCE(SUM(amount), 0.0) FROM batch_expenses WHERE batch_id = ?")
                        .param(batchId).query(Double.class).single();
            } else {
                sum = jdbcClient.sql("SELECT COALESCE(SUM(amount), 0.0) FROM batch_expenses")
                        .query(Double.class).single();
            }
            return sum != null ? sum : 0.0;
        } catch (Exception e) {
            return 0.0;
        }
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
