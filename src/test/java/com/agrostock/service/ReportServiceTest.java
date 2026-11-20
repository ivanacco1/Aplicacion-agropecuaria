package com.agrostock.service;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.jdbc.datasource.SingleConnectionDataSource;

import static org.junit.jupiter.api.Assertions.*;

class ReportServiceTest {

    private SingleConnectionDataSource dataSource;
    private JdbcClient jdbcClient;
    private ReportService reportService;

    @BeforeEach
    void setUp() {
        dataSource = new SingleConnectionDataSource("jdbc:sqlite::memory:", true);
        jdbcClient = JdbcClient.create(dataSource);

        jdbcClient.sql("CREATE TABLE paddocks (id TEXT PRIMARY KEY, name TEXT NOT NULL, hectares REAL DEFAULT 100.0, status TEXT DEFAULT 'activo')").update();
        jdbcClient.sql("CREATE TABLE livestock_categories (id TEXT PRIMARY KEY, name TEXT NOT NULL)").update();
        jdbcClient.sql("CREATE TABLE livestock_batches (id TEXT PRIMARY KEY, paddock_id TEXT, category_id TEXT, name TEXT NOT NULL, head_count INTEGER NOT NULL, average_weight_kg REAL)").update();

        // Seed data
        jdbcClient.sql("INSERT INTO paddocks (id, name) VALUES ('p-1', 'Potrero Central')").update();
        jdbcClient.sql("INSERT INTO livestock_categories (id, name) VALUES ('cat-1', 'Vaquillonas')").update();
        jdbcClient.sql("INSERT INTO livestock_batches (id, paddock_id, category_id, name, head_count, average_weight_kg) VALUES ('b-1', 'p-1', 'cat-1', 'Tropa 10', 45, 310.0)").update();

        reportService = new ReportService(jdbcClient);
    }

    @AfterEach
    void tearDown() {
        if (dataSource != null) {
            dataSource.destroy();
        }
    }

    @Test
    @DisplayName("Debe generar archivo CSV con BOM UTF-8 y planilla de existencias ganaderas")
    void testGenerateStockCsv() {
        String csv = reportService.generateStockCsv();

        assertNotNull(csv);
        // Validar BOM UTF-8
        assertEquals('\uFEFF', csv.charAt(0));

        // Validar encabezados y contenidos esperados
        assertTrue(csv.contains("PLANILLA OFICIAL DE EXISTENCIAS GANADERAS"));
        assertTrue(csv.contains("Categoría;Lote / Tropa;Potrero Actual;Cabezas;Peso Prom. (kg);Kilos Totales Estimados;Estado"));
        assertTrue(csv.contains("\"Vaquillonas\";\"Tropa 10\";\"Potrero Central\";45;"));
        assertTrue(csv.contains("En campo"));
        assertTrue(csv.contains("TOTAL GENERAL;;;45;;"));
    }
}
