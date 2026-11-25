package com.agrostock.service;

import com.agrostock.dto.BatchExpenseCreate;
import com.agrostock.dto.FixedOperatingCostCreate;
import com.agrostock.dto.LivestockPurchaseCreate;
import com.agrostock.dto.MarketPriceUpdate;
import com.agrostock.dto.SaleSettlementCreate;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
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

    // ==================== COMPRAS DE HACIENDA ====================

    public List<Map<String, Object>> getPurchases() {
        try {
            return jdbcClient.sql("""
                SELECT lp.*, lb.name as batch_name, lc.name as category_name
                FROM livestock_purchases lp
                LEFT JOIN livestock_batches lb ON lp.batch_id = lb.id
                LEFT JOIN livestock_categories lc ON lp.category_id = lc.id
                ORDER BY lp.purchase_date DESC, lp.created_at DESC
            """).query().listOfRows();
        } catch (Exception e) {
            return List.of();
        }
    }

    public Map<String, Object> createPurchase(LivestockPurchaseCreate dto) {
        if (dto == null || dto.head_count() == null || dto.head_count() <= 0) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "La cantidad de cabezas compradas debe ser mayor a 0");
        }
        if (dto.total_weight_kg() == null || dto.total_weight_kg() <= 0) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "El peso total comprado debe ser mayor a 0 kg");
        }
        if (dto.price_per_kg() == null || dto.price_per_kg() <= 0) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "El precio por kg debe ser mayor a 0");
        }

        double freight = dto.freight_cost() != null && dto.freight_cost() > 0 ? dto.freight_cost() : 0.0;
        double commission = dto.commission_cost() != null && dto.commission_cost() > 0 ? dto.commission_cost() : 0.0;
        double totalCost = Math.round((dto.total_weight_kg() * dto.price_per_kg() + freight + commission) * 100.0) / 100.0;
        String purchaseDate = (dto.purchase_date() != null && !dto.purchase_date().isBlank())
                ? dto.purchase_date().trim()
                : LocalDate.now().toString();
        String id = UUID.randomUUID().toString();

        jdbcClient.sql("""
            INSERT INTO livestock_purchases (
                id, batch_id, category_id, purchase_date, supplier_name,
                head_count, total_weight_kg, price_per_kg, freight_cost, commission_cost, total_cost, notes
            ) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
        """).params(
                id,
                (dto.batch_id() != null && !dto.batch_id().isBlank()) ? dto.batch_id() : null,
                (dto.category_id() != null && !dto.category_id().isBlank()) ? dto.category_id() : null,
                purchaseDate,
                dto.supplier_name(),
                dto.head_count(),
                dto.total_weight_kg(),
                dto.price_per_kg(),
                freight,
                commission,
                totalCost,
                dto.notes()
        ).update();

        return Map.of("id", id, "status", "success", "total_cost", totalCost, "purchase_date", purchaseDate);
    }

    public Map<String, Object> deletePurchase(String id) {
        int rows = jdbcClient.sql("DELETE FROM livestock_purchases WHERE id = ?").param(id).update();
        if (rows == 0) throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Compra no encontrada");
        return Map.of("id", id, "status", "success");
    }

    // ==================== LIQUIDACIONES REALES DE VENTA ====================

    public List<Map<String, Object>> getSaleSettlements() {
        try {
            return jdbcClient.sql("""
                SELECT ss.*, dn.dispatch_number, lb.name as batch_name
                FROM sale_settlements ss
                LEFT JOIN dispatch_notes dn ON ss.dispatch_note_id = dn.id
                LEFT JOIN livestock_batches lb ON ss.batch_id = lb.id
                ORDER BY ss.settlement_date DESC, ss.created_at DESC
            """).query().listOfRows();
        } catch (Exception e) {
            return List.of();
        }
    }

    public Map<String, Object> createSaleSettlement(SaleSettlementCreate dto) {
        if (dto == null || dto.buyer_name() == null || dto.buyer_name().isBlank()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "El comprador / frigorífico es obligatorio");
        }
        if (dto.head_count() == null || dto.head_count() <= 0) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "La cantidad de cabezas vendidas debe ser mayor a 0");
        }
        if (dto.live_weight_kg() == null || dto.live_weight_kg() <= 0) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "El peso vivo vendido debe ser mayor a 0 kg");
        }
        if (dto.price_per_kg() == null || dto.price_per_kg() <= 0) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "El precio por kg debe ser mayor a 0");
        }

        Double carcassWeight = dto.carcass_weight_kg();
        Double dressingPct = dto.dressing_pct();
        if ((carcassWeight == null || carcassWeight <= 0) && dressingPct != null && dressingPct > 0) {
            carcassWeight = Math.round(dto.live_weight_kg() * (dressingPct / 100.0) * 100.0) / 100.0;
        } else if ((dressingPct == null || dressingPct <= 0) && carcassWeight != null && carcassWeight > 0) {
            dressingPct = Math.round((carcassWeight / dto.live_weight_kg()) * 10000.0) / 100.0;
        }

        double billableKg = (Boolean.TRUE.equals(dto.price_is_carcass()) && carcassWeight != null && carcassWeight > 0)
                ? carcassWeight
                : dto.live_weight_kg();
        double gross = Math.round(billableKg * dto.price_per_kg() * 100.0) / 100.0;
        double commission = dto.commission_amount() != null && dto.commission_amount() > 0 ? dto.commission_amount() : 0.0;
        double freight = dto.freight_amount() != null && dto.freight_amount() > 0 ? dto.freight_amount() : 0.0;
        double tax = dto.tax_amount() != null && dto.tax_amount() > 0 ? dto.tax_amount() : 0.0;
        double netAmount = Math.round((gross - commission - freight - tax) * 100.0) / 100.0;

        String settlementDate = (dto.settlement_date() != null && !dto.settlement_date().isBlank())
                ? dto.settlement_date().trim()
                : LocalDate.now().toString();
        String id = UUID.randomUUID().toString();

        jdbcClient.sql("""
            INSERT INTO sale_settlements (
                id, dispatch_note_id, batch_id, settlement_date, buyer_name, head_count,
                live_weight_kg, carcass_weight_kg, dressing_pct, price_per_kg,
                gross_amount, commission_amount, freight_amount, tax_amount, net_amount, notes
            ) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
        """).params(
                id,
                (dto.dispatch_note_id() != null && !dto.dispatch_note_id().isBlank()) ? dto.dispatch_note_id() : null,
                (dto.batch_id() != null && !dto.batch_id().isBlank()) ? dto.batch_id() : null,
                settlementDate,
                dto.buyer_name().trim(),
                dto.head_count(),
                dto.live_weight_kg(),
                carcassWeight,
                dressingPct,
                dto.price_per_kg(),
                gross,
                commission,
                freight,
                tax,
                netAmount,
                dto.notes()
        ).update();

        Map<String, Object> res = new LinkedHashMap<>();
        res.put("id", id);
        res.put("status", "success");
        res.put("gross_amount", gross);
        res.put("net_amount", netAmount);
        res.put("carcass_weight_kg", carcassWeight);
        res.put("dressing_pct", dressingPct);
        return res;
    }

    public Map<String, Object> deleteSaleSettlement(String id) {
        int rows = jdbcClient.sql("DELETE FROM sale_settlements WHERE id = ?").param(id).update();
        if (rows == 0) throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Liquidación no encontrada");
        return Map.of("id", id, "status", "success");
    }

    // ==================== COSTOS FIJOS / ESTRUCTURA ====================

    public List<Map<String, Object>> getFixedCosts() {
        try {
            return jdbcClient.sql("""
                SELECT fc.*, e.name as establishment_name
                FROM fixed_operating_costs fc
                LEFT JOIN establishments e ON fc.establishment_id = e.id
                ORDER BY fc.cost_date DESC, fc.created_at DESC
            """).query().listOfRows();
        } catch (Exception e) {
            return List.of();
        }
    }

    public Map<String, Object> createFixedCost(FixedOperatingCostCreate dto) {
        if (dto == null || dto.description() == null || dto.description().isBlank()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "La descripción del costo fijo es obligatoria");
        }
        if (dto.amount() == null || dto.amount() <= 0) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "El monto debe ser mayor a 0");
        }
        String costDate = (dto.cost_date() != null && !dto.cost_date().isBlank())
                ? dto.cost_date().trim()
                : LocalDate.now().toString();
        String periodMonth = costDate.length() >= 7 ? costDate.substring(0, 7) : null;
        String category = (dto.cost_category() != null && !dto.cost_category().isBlank())
                ? dto.cost_category().trim().toLowerCase()
                : "otros";
        String id = UUID.randomUUID().toString();

        jdbcClient.sql("""
            INSERT INTO fixed_operating_costs (id, establishment_id, cost_category, description, amount, cost_date, period_month)
            VALUES (?, ?, ?, ?, ?, ?, ?)
        """).params(
                id,
                (dto.establishment_id() != null && !dto.establishment_id().isBlank()) ? dto.establishment_id() : null,
                category,
                dto.description().trim(),
                dto.amount(),
                costDate,
                periodMonth
        ).update();

        return Map.of("id", id, "status", "success", "amount", dto.amount(), "cost_category", category);
    }

    public Map<String, Object> deleteFixedCost(String id) {
        int rows = jdbcClient.sql("DELETE FROM fixed_operating_costs WHERE id = ?").param(id).update();
        if (rows == 0) throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Costo fijo no encontrado");
        return Map.of("id", id, "status", "success");
    }

    // ==================== RESULTADO ECONÓMICO PRODUCTIVO & KG CARNE / HA ====================

    public Map<String, Object> getProductionResult(String fromDateStr, String toDateStr, Double initialInventoryKgOverride) {
        LocalDate toDate = (toDateStr != null && !toDateStr.isBlank()) ? LocalDate.parse(toDateStr.trim()) : LocalDate.now();
        LocalDate fromDate = (fromDateStr != null && !fromDateStr.isBlank()) ? LocalDate.parse(fromDateStr.trim()) : toDate.minusDays(365);
        long periodDays = Math.max(1L, ChronoUnit.DAYS.between(fromDate, toDate));
        String from = fromDate.toString();
        String to = toDate.toString();

        Map<String, Object> stockSummary = getEconomicsSummary();
        double closingWeightKg = ((Number) stockSummary.getOrDefault("gross_live_weight_kg", 0.0)).doubleValue();
        double totalHectares = ((Number) stockSummary.getOrDefault("total_hectares", 1.0)).doubleValue();
        double avgPriceKg = ((Number) stockSummary.getOrDefault("weighted_avg_price_per_kg", 0.0)).doubleValue();
        double closingStockValuation = ((Number) stockSummary.getOrDefault("net_livestock_valuation", 0.0)).doubleValue();

        long soldHeads = 0;
        double soldLiveKg = 0.0, soldCarcassKg = 0.0, grossSales = 0.0, netSales = 0.0, avgDressingPct = 0.0;
        try {
            Map<String, Object> salesRow = jdbcClient.sql("""
                SELECT COALESCE(SUM(head_count), 0) as heads,
                       COALESCE(SUM(live_weight_kg), 0.0) as live_kg,
                       COALESCE(SUM(COALESCE(carcass_weight_kg, 0.0)), 0.0) as carcass_kg,
                       COALESCE(SUM(gross_amount), 0.0) as gross_amt,
                       COALESCE(SUM(net_amount), 0.0) as net_amt
                FROM sale_settlements
                WHERE settlement_date >= ? AND settlement_date <= ?
            """).params(from, to).query().singleRow();
            soldHeads = ((Number) salesRow.get("heads")).longValue();
            soldLiveKg = ((Number) salesRow.get("live_kg")).doubleValue();
            soldCarcassKg = ((Number) salesRow.get("carcass_kg")).doubleValue();
            grossSales = ((Number) salesRow.get("gross_amt")).doubleValue();
            netSales = ((Number) salesRow.get("net_amt")).doubleValue();
            if (soldLiveKg > 0 && soldCarcassKg > 0) {
                avgDressingPct = Math.round((soldCarcassKg / soldLiveKg) * 1000.0) / 10.0;
            }
        } catch (Exception ignored) {}

        long purchasedHeads = 0;
        double purchasedKg = 0.0, totalPurchaseCost = 0.0;
        try {
            Map<String, Object> purRow = jdbcClient.sql("""
                SELECT COALESCE(SUM(head_count), 0) as heads,
                       COALESCE(SUM(total_weight_kg), 0.0) as total_kg,
                       COALESCE(SUM(total_cost), 0.0) as total_cost
                FROM livestock_purchases
                WHERE purchase_date >= ? AND purchase_date <= ?
            """).params(from, to).query().singleRow();
            purchasedHeads = ((Number) purRow.get("heads")).longValue();
            purchasedKg = ((Number) purRow.get("total_kg")).doubleValue();
            totalPurchaseCost = ((Number) purRow.get("total_cost")).doubleValue();
        } catch (Exception ignored) {}

        double periodHealthCost = 0.0;
        try {
            Double hc = jdbcClient.sql("""
                SELECT COALESCE(SUM(he.heads_treated * COALESCE(s.unit_cost, 0.0)), 0.0)
                FROM health_events he
                JOIN supplies s ON he.supply_id = s.id
                WHERE he.application_date >= ? AND he.application_date <= ?
            """).params(from, to).query(Double.class).single();
            periodHealthCost = hc != null ? hc : 0.0;
        } catch (Exception ignored) {}

        double periodDirectExpenses = 0.0;
        try {
            Double de = jdbcClient.sql("""
                SELECT COALESCE(SUM(amount), 0.0)
                FROM batch_expenses
                WHERE expense_date >= ? AND expense_date <= ?
            """).params(from, to).query(Double.class).single();
            periodDirectExpenses = de != null ? de : 0.0;
        } catch (Exception ignored) {}

        double fixedCosts = 0.0;
        try {
            Double fc = jdbcClient.sql("""
                SELECT COALESCE(SUM(amount), 0.0)
                FROM fixed_operating_costs
                WHERE cost_date >= ? AND cost_date <= ?
            """).params(from, to).query(Double.class).single();
            fixedCosts = fc != null ? fc : 0.0;
        } catch (Exception ignored) {}

        double openingWeightKg = (initialInventoryKgOverride != null && initialInventoryKgOverride >= 0)
                ? initialInventoryKgOverride
                : closingWeightKg;
        double inventoryWeightDeltaKg = Math.round((closingWeightKg - openingWeightKg) * 10.0) / 10.0;
        double inventoryValuationDelta = Math.round(inventoryWeightDeltaKg * avgPriceKg);

        // Producción física de carne (kg) = Ventas + Diferencia de Inventario - Compras
        double meatProductionKg = Math.round((soldLiveKg + inventoryWeightDeltaKg - purchasedKg) * 10.0) / 10.0;
        double meatKgPerHaYear = totalHectares > 0
                ? Math.round((meatProductionKg / totalHectares) * (365.0 / periodDays) * 10.0) / 10.0
                : 0.0;

        double directCosts = Math.round(periodHealthCost + periodDirectExpenses);
        double totalProductionValue = Math.round(netSales + inventoryValuationDelta - totalPurchaseCost);
        double productiveGrossMargin = Math.round(totalProductionValue - directCosts);
        double productiveNetMargin = Math.round(productiveGrossMargin - fixedCosts);
        double productiveNetMarginPerHa = totalHectares > 0 ? Math.round(productiveNetMargin / totalHectares) : 0.0;
        double realCostPerKgProduced = meatProductionKg > 0
                ? Math.round(((directCosts + fixedCosts) / meatProductionKg) * 100.0) / 100.0
                : 0.0;

        Map<String, Object> result = new LinkedHashMap<>();
        result.put("from_date", from);
        result.put("to_date", to);
        result.put("period_days", periodDays);
        result.put("total_hectares", totalHectares);

        // Inventario patrimonial vs productivo
        result.put("opening_stock_weight_kg", Math.round(openingWeightKg));
        result.put("closing_stock_weight_kg", Math.round(closingWeightKg));
        result.put("closing_stock_net_valuation", Math.round(closingStockValuation));
        result.put("inventory_weight_delta_kg", inventoryWeightDeltaKg);
        result.put("inventory_valuation_delta", inventoryValuationDelta);

        // Ventas & Compras reales
        result.put("sold_heads", soldHeads);
        result.put("sold_live_weight_kg", Math.round(soldLiveKg * 10.0) / 10.0);
        result.put("sold_carcass_weight_kg", Math.round(soldCarcassKg * 10.0) / 10.0);
        result.put("avg_dressing_pct", avgDressingPct);
        result.put("gross_sales_revenue", Math.round(grossSales));
        result.put("net_sales_revenue", Math.round(netSales));
        result.put("purchased_heads", purchasedHeads);
        result.put("purchased_weight_kg", Math.round(purchasedKg * 10.0) / 10.0);
        result.put("total_purchase_cost", Math.round(totalPurchaseCost));

        // Indicador Rey & Márgenes
        result.put("meat_production_kg", meatProductionKg);
        result.put("meat_production_kg_ha_year", meatKgPerHaYear);
        result.put("direct_costs", directCosts);
        result.put("fixed_structure_costs", Math.round(fixedCosts));
        result.put("total_production_value", totalProductionValue);
        result.put("productive_gross_margin", productiveGrossMargin);
        result.put("productive_net_margin", productiveNetMargin);
        result.put("productive_net_margin_per_ha", productiveNetMarginPerHa);
        result.put("real_cost_per_kg_produced", realCostPerKgProduced);
        return result;
    }
}
