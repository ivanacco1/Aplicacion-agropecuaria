package com.agrostock.service;

import com.agrostock.dto.BatchExpenseCreate;
import com.agrostock.dto.MarketPriceUpdate;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.jdbc.datasource.SingleConnectionDataSource;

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

        jdbcClient.sql("CREATE TABLE paddocks (id TEXT PRIMARY KEY, name TEXT, hectares REAL)").update();
        jdbcClient.sql("CREATE TABLE livestock_categories (id TEXT PRIMARY KEY, name TEXT)").update();
        jdbcClient.sql("CREATE TABLE livestock_batches (id TEXT PRIMARY KEY, paddock_id TEXT, category_id TEXT, name TEXT, head_count INTEGER, average_weight_kg REAL)").update();
        jdbcClient.sql("CREATE TABLE market_prices (category_name TEXT PRIMARY KEY, price_per_kg REAL NOT NULL, updated_at TEXT)").update();
        jdbcClient.sql("CREATE TABLE supplies (id TEXT PRIMARY KEY, name TEXT, unit_cost REAL DEFAULT 0.0)").update();
        jdbcClient.sql("CREATE TABLE health_events (id TEXT PRIMARY KEY, batch_id TEXT, supply_id TEXT, heads_treated INTEGER)").update();
        jdbcClient.sql("CREATE TABLE batch_expenses (id TEXT PRIMARY KEY, batch_id TEXT NOT NULL, expense_type TEXT NOT NULL, description TEXT NOT NULL, amount REAL NOT NULL, expense_date TEXT, created_at TEXT DEFAULT (datetime('now', 'localtime')))").update();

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
}
