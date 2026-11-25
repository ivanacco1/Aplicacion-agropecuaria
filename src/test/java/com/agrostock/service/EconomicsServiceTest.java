package com.agrostock.service;

import com.agrostock.dto.BatchExpenseCreate;
import com.agrostock.dto.FixedOperatingCostCreate;
import com.agrostock.dto.LivestockPurchaseCreate;
import com.agrostock.dto.MarketPriceUpdate;
import com.agrostock.dto.SaleSettlementCreate;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.jdbc.datasource.SingleConnectionDataSource;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class EconomicsServiceTest {

    private SingleConnectionDataSource dataSource;
    private JdbcClient jdbcClient;
    private EconomicsService economicsService;

    @BeforeEach
    void setUp() {
        dataSource = new SingleConnectionDataSource("jdbc:sqlite::memory:", true);
        jdbcClient = JdbcClient.create(dataSource);

        jdbcClient.sql("CREATE TABLE establishments (id TEXT PRIMARY KEY, name TEXT)").update();
        jdbcClient.sql("CREATE TABLE paddocks (id TEXT PRIMARY KEY, name TEXT, hectares REAL)").update();
        jdbcClient.sql("CREATE TABLE livestock_categories (id TEXT PRIMARY KEY, name TEXT)").update();
        jdbcClient.sql("CREATE TABLE livestock_batches (id TEXT PRIMARY KEY, paddock_id TEXT, category_id TEXT, name TEXT, head_count INTEGER, average_weight_kg REAL)").update();
        jdbcClient.sql("CREATE TABLE market_prices (category_name TEXT PRIMARY KEY, price_per_kg REAL NOT NULL, updated_at TEXT)").update();
        jdbcClient.sql("CREATE TABLE supplies (id TEXT PRIMARY KEY, name TEXT, unit_cost REAL DEFAULT 0.0)").update();
        jdbcClient.sql("CREATE TABLE health_events (id TEXT PRIMARY KEY, batch_id TEXT, supply_id TEXT, heads_treated INTEGER, application_date TEXT)").update();
        jdbcClient.sql("CREATE TABLE batch_expenses (id TEXT PRIMARY KEY, batch_id TEXT NOT NULL, expense_type TEXT NOT NULL, description TEXT NOT NULL, amount REAL NOT NULL, expense_date TEXT, created_at TEXT DEFAULT (datetime('now', 'localtime')))").update();
        jdbcClient.sql("CREATE TABLE dispatch_notes (id TEXT PRIMARY KEY, dispatch_number TEXT)").update();
        jdbcClient.sql("""
            CREATE TABLE livestock_purchases (
                id TEXT PRIMARY KEY, batch_id TEXT, category_id TEXT, purchase_date TEXT NOT NULL, supplier_name TEXT,
                head_count INTEGER NOT NULL, total_weight_kg REAL NOT NULL, price_per_kg REAL NOT NULL,
                freight_cost REAL DEFAULT 0.0, commission_cost REAL DEFAULT 0.0, total_cost REAL NOT NULL,
                notes TEXT, created_at TEXT DEFAULT (datetime('now', 'localtime'))
            )
        """).update();
        jdbcClient.sql("""
            CREATE TABLE sale_settlements (
                id TEXT PRIMARY KEY, dispatch_note_id TEXT, batch_id TEXT, settlement_date TEXT NOT NULL, buyer_name TEXT NOT NULL,
                head_count INTEGER NOT NULL, live_weight_kg REAL NOT NULL, carcass_weight_kg REAL, dressing_pct REAL,
                price_per_kg REAL NOT NULL, gross_amount REAL NOT NULL, commission_amount REAL DEFAULT 0.0,
                freight_amount REAL DEFAULT 0.0, tax_amount REAL DEFAULT 0.0, net_amount REAL NOT NULL,
                notes TEXT, created_at TEXT DEFAULT (datetime('now', 'localtime'))
            )
        """).update();
        jdbcClient.sql("""
            CREATE TABLE fixed_operating_costs (
                id TEXT PRIMARY KEY, establishment_id TEXT, cost_category TEXT NOT NULL, description TEXT NOT NULL,
                amount REAL NOT NULL, cost_date TEXT NOT NULL, period_month TEXT,
                created_at TEXT DEFAULT (datetime('now', 'localtime'))
            )
        """).update();

        economicsService = new EconomicsService(jdbcClient);
    }

    @AfterEach
    void tearDown() {
        if (dataSource != null) dataSource.destroy();
    }

    @Test
    @DisplayName("Debe calcular valuación patrimonial del rodeo y márgenes económicos")
    void testGetEconomicsSummary() {
        // Establecer potrero y categoría
        jdbcClient.sql("INSERT INTO paddocks (id, name, hectares) VALUES ('p1', 'Lote 1', 200.0)").update();
        jdbcClient.sql("INSERT INTO livestock_categories (id, name) VALUES ('c1', 'Novillito')").update();

        // 100 novillitos de 300 kg = 30.000 kg
        jdbcClient.sql("INSERT INTO livestock_batches (id, paddock_id, category_id, name, head_count, average_weight_kg) VALUES ('b1', 'p1', 'c1', 'Tropa Novillitos', 100, 300.0)").update();

        // Precio $2.000 / kg -> Valuación esperada = 30.000 kg * $2.000 = $60.000.000
        jdbcClient.sql("INSERT INTO market_prices (category_name, price_per_kg) VALUES ('Novillito', 2000.0)").update();

        Map<String, Object> summary = economicsService.getEconomicsSummary();

        assertNotNull(summary);
        assertEquals(60000000L, ((Number) summary.get("total_livestock_valuation")).longValue());
        assertEquals(100L, ((Number) summary.get("total_heads")).longValue());
        assertEquals(30000.0, ((Number) summary.get("total_weight_kg")).doubleValue());
        assertEquals(2000.0, ((Number) summary.get("weighted_avg_price_per_kg")).doubleValue());
        assertEquals(600000.0, ((Number) summary.get("avg_value_per_head")).doubleValue());
        assertEquals(300000.0, ((Number) summary.get("valuation_per_hectare")).doubleValue());
    }

    @Test
    @DisplayName("Debe permitir actualizar el precio de mercado de una categoría")
    void testUpdateMarketPrice() {
        jdbcClient.sql("INSERT INTO market_prices (category_name, price_per_kg) VALUES ('Ternero', 2200.0)").update();

        Map<String, Object> resp = economicsService.updateMarketPrice("Ternero", new MarketPriceUpdate(2550.0));
        assertEquals("success", resp.get("status"));
        assertEquals(2550.0, resp.get("price_per_kg"));

        List<Map<String, Object>> prices = economicsService.getMarketPrices();
        assertEquals(1, prices.size());
        assertEquals(2550.0, ((Number) prices.get(0).get("price_per_kg")).doubleValue());
    }

    @Test
    @DisplayName("Debe calcular resultado neto real usando gastos directos reales sin constantes mágicas")
    void testDirectExpensesAndRealNetMargin() {
        jdbcClient.sql("INSERT INTO paddocks (id, name, hectares) VALUES ('p1', 'Lote 1', 100.0)").update();
        jdbcClient.sql("INSERT INTO livestock_categories (id, name) VALUES ('c1', 'Novillo')").update();
        jdbcClient.sql("INSERT INTO livestock_batches (id, paddock_id, category_id, name, head_count, average_weight_kg) VALUES ('b1', 'p1', 'c1', 'Tropa Real', 50, 400.0)").update();
        jdbcClient.sql("INSERT INTO market_prices (category_name, price_per_kg) VALUES ('Novillo', 2000.0)").update();

        // Valuación = 50 * 400 * 2000 = $40.000.000
        // Registrar gasto directo real de $5.000.000 (alimento + rollos)
        Map<String, Object> exp = economicsService.createBatchExpense(
                new BatchExpenseCreate("b1", "alimentacion", "Factura Maíz + Rollos", 5000000.0, "2026-11-22")
        );
        assertEquals("success", exp.get("status"));

        Map<String, Object> summary = economicsService.getEconomicsSummary();
        assertEquals(40000000L, ((Number) summary.get("total_livestock_valuation")).longValue());
        assertEquals(5000000L, ((Number) summary.get("direct_expenses")).longValue());
        // Resultado neto real = 40.000.000 - 5.000.000 = 35.000.000 (sin 60% ni $180/día inventados)
        assertEquals(35000000L, ((Number) summary.get("projected_gross_margin")).longValue());
        assertEquals(250.0, ((Number) summary.get("cost_per_kg_live")).doubleValue());

        // Eliminar gasto y verificar que vuelve a 0
        economicsService.deleteBatchExpense((String) exp.get("id"));
        assertTrue(economicsService.getBatchExpenses("b1").isEmpty());
    }

    @Test
    @DisplayName("Debe calcular desbaste comercial (6% y 8%) separando peso bruto biológico de peso neto realizable")
    void testCommercialShrinkageValuation() {
        jdbcClient.sql("INSERT INTO paddocks (id, name, hectares) VALUES ('p1', 'Lote 1', 100.0)").update();
        jdbcClient.sql("INSERT INTO livestock_categories (id, name) VALUES ('c1', 'Novillito')").update();
        // 100 cabezas * 400 kg = 40.000 kg brutos * $2.000/kg = $80.000.000 brutos
        jdbcClient.sql("INSERT INTO livestock_batches (id, paddock_id, category_id, name, head_count, average_weight_kg) VALUES ('b1', 'p1', 'c1', 'Tropa Desbaste', 100, 400.0)").update();
        jdbcClient.sql("INSERT INTO market_prices (category_name, price_per_kg) VALUES ('Novillito', 2000.0)").update();

        // Desbaste 6% -> Peso neto = 37.600 kg, Valuación neta = $75.200.000
        Map<String, Object> summary6 = economicsService.getEconomicsSummary(6.0);
        assertEquals(6.0, ((Number) summary6.get("shrinkage_pct")).doubleValue());
        assertEquals(40000L, ((Number) summary6.get("gross_live_weight_kg")).longValue());
        assertEquals(37600L, ((Number) summary6.get("net_commercial_weight_kg")).longValue());
        assertEquals(80000000L, ((Number) summary6.get("gross_livestock_valuation")).longValue());
        assertEquals(75200000L, ((Number) summary6.get("net_livestock_valuation")).longValue());

        // Desbaste 8% -> Peso neto = 36.800 kg, Valuación neta = $73.600.000
        Map<String, Object> summary8 = economicsService.getEconomicsSummary(8.0);
        assertEquals(36800L, ((Number) summary8.get("net_commercial_weight_kg")).longValue());
        assertEquals(73600000L, ((Number) summary8.get("net_livestock_valuation")).longValue());
    }

    @Test
    @DisplayName("Debe calcular resultado productivo real (ventas, compras, diferencia de inventario, costos fijos y kg carne/ha/año)")
    void testGetProductionResult_CalculatesMeatPerHaAndNetResult() {
        jdbcClient.sql("INSERT INTO paddocks (id, name, hectares) VALUES ('p1', 'Campo Ganadero', 100.0)").update();
        jdbcClient.sql("INSERT INTO livestock_categories (id, name) VALUES ('c1', 'Novillo')").update();
        // Stock final actual: 50 novillos * 440 kg = 22.000 kg
        jdbcClient.sql("INSERT INTO livestock_batches (id, paddock_id, category_id, name, head_count, average_weight_kg) VALUES ('b1', 'p1', 'c1', 'Invernada', 50, 440.0)").update();
        jdbcClient.sql("INSERT INTO market_prices (category_name, price_per_kg) VALUES ('Novillo', 2000.0)").update();

        LocalDate today = LocalDate.now();
        LocalDate from = today.minusDays(365);

        // 1. Compra: 20 cabezas * 200 kg = 4.000 kg a $2.200/kg + $200.000 flete = $9.000.000
        Map<String, Object> pur = economicsService.createPurchase(new LivestockPurchaseCreate(
                "b1", "c1", today.minusDays(180).toString(), "Remate Feria",
                20, 4000.0, 2200.0, 200000.0, 0.0, "Reposición"
        ));
        assertEquals(9000000.0, ((Number) pur.get("total_cost")).doubleValue(), 0.1);

        // 2. Liquidación de venta: 40 cabezas, 18.000 kg vivos, 55% rinde = 9.900 kg carne a $3.800/kg gancho = $37.620.000 brutos - $1.620.000 gastos = $36.000.000 netos
        Map<String, Object> settle = economicsService.createSaleSettlement(new SaleSettlementCreate(
                null, "b1", today.minusDays(10).toString(), "Frigorífico Rioplatense",
                40, 18000.0, null, 55.0, 3800.0, true, 800000.0, 500000.0, 320000.0, "Tropa faena"
        ));
        assertEquals(9900.0, ((Number) settle.get("carcass_weight_kg")).doubleValue(), 0.1);
        assertEquals(36000000.0, ((Number) settle.get("net_amount")).doubleValue(), 0.1);

        // 3. Gasto directo ($2.000.000) + Costo fijo ($4.000.000)
        economicsService.createBatchExpense(new BatchExpenseCreate("b1", "alimentacion", "Suplemento maíz", 2000000.0, today.minusDays(30).toString()));
        economicsService.createFixedCost(new FixedOperatingCostCreate(null, "personal", "Sueldos anuales", 4000000.0, today.minusDays(5).toString()));

        // Stock inicial informado: 20.000 kg -> Diferencia inventario = 22.000 - 20.000 = +2.000 kg
        // Producción física de carne = 18.000 (vendidos) + 2.000 (dif inv) - 4.000 (comprados) = 16.000 kg
        // Sobre 100 ha en 365 días = 160.0 kg carne/ha/año
        Map<String, Object> result = economicsService.getProductionResult(from.toString(), today.toString(), 20000.0);
        assertEquals(16000.0, ((Number) result.get("meat_production_kg")).doubleValue(), 0.1);
        assertEquals(160.0, ((Number) result.get("meat_production_kg_ha_year")).doubleValue(), 0.1);

        // Valor producción = 36.000.000 (ventas netas) + 4.000.000 (2000kg * $2000 dif inv) - 9.000.000 (compras) = 31.000.000
        // Margen bruto = 31.000.000 - 2.000.000 = 29.000.000
        // Margen neto = 29.000.000 - 4.000.000 = 25.000.000
        assertEquals(29000000L, ((Number) result.get("productive_gross_margin")).longValue());
        assertEquals(25000000L, ((Number) result.get("productive_net_margin")).longValue());
        assertEquals(250000L, ((Number) result.get("productive_net_margin_per_ha")).longValue());
    }
}
