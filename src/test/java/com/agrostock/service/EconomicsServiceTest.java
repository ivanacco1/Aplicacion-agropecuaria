package com.agrostock.service;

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
}
