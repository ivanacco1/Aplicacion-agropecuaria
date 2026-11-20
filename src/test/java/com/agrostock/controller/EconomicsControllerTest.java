package com.agrostock.controller;

import com.agrostock.dto.MarketPriceUpdate;
import com.agrostock.service.EconomicsService;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.util.List;
import java.util.Map;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@ExtendWith(MockitoExtension.class)
class EconomicsControllerTest {

    private MockMvc mockMvc;
    private ObjectMapper objectMapper;

    @Mock
    private EconomicsService economicsService;

    @InjectMocks
    private EconomicsController economicsController;

    @BeforeEach
    void setUp() {
        mockMvc = MockMvcBuilders.standaloneSetup(economicsController).build();
        objectMapper = new ObjectMapper();
    }

    @Test
    @DisplayName("GET /api/economics/summary debe retornar valuación de hacienda y márgenes")
    void testGetEconomicsSummary() throws Exception {
        when(economicsService.getEconomicsSummary()).thenReturn(Map.of(
                "total_estimated_value", 85000000.0,
                "gross_margin", 24000000.0,
                "currency", "ARS"
        ));

        mockMvc.perform(get("/api/economics/summary"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.total_estimated_value").value(85000000.0))
                .andExpect(jsonPath("$.currency").value("ARS"));
    }

    @Test
    @DisplayName("GET /api/economics/market-prices debe retornar cotizaciones del mercado")
    void testGetMarketPrices() throws Exception {
        when(economicsService.getMarketPrices()).thenReturn(List.of(
                Map.of("category_name", "Novillos", "price_per_kg", 2450.0),
                Map.of("category_name", "Vaquillonas", "price_per_kg", 2380.0)
        ));

        mockMvc.perform(get("/api/economics/market-prices"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].category_name").value("Novillos"))
                .andExpect(jsonPath("$[0].price_per_kg").value(2450.0));
    }

    @Test
    @DisplayName("PUT /api/economics/market-prices/{categoryName} debe actualizar cotización")
    void testUpdateMarketPrice() throws Exception {
        MarketPriceUpdate dto = new MarketPriceUpdate(2500.0);
        when(economicsService.updateMarketPrice(eq("Novillos"), any())).thenReturn(Map.of(
                "category_name", "Novillos",
                "price_per_kg", 2500.0,
                "status", "success"
        ));

        mockMvc.perform(put("/api/economics/market-prices/Novillos")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(dto)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.price_per_kg").value(2500.0));
    }

    @Test
    @DisplayName("GET /api/economics/batch-margins debe retornar rentabilidad por lote")
    void testGetBatchEconomics() throws Exception {
        when(economicsService.getBatchEconomics()).thenReturn(List.of(
                Map.of("batch_name", "Lote Invernada 1", "estimated_revenue", 15000000.0)
        ));

        mockMvc.perform(get("/api/economics/batch-margins"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].batch_name").value("Lote Invernada 1"));
    }
}
