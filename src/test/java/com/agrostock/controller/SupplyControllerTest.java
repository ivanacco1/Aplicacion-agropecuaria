package com.agrostock.controller;

import com.agrostock.dto.SupplyMovementRequest;
import com.agrostock.service.SupplyService;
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
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@ExtendWith(MockitoExtension.class)
class SupplyControllerTest {

    private MockMvc mockMvc;
    private ObjectMapper objectMapper;

    @Mock
    private SupplyService supplyService;

    @InjectMocks
    private SupplyController supplyController;

    @BeforeEach
    void setUp() {
        mockMvc = MockMvcBuilders.standaloneSetup(supplyController).build();
        objectMapper = new ObjectMapper();
    }

    @Test
    @DisplayName("GET /api/supplies debe retornar stock de insumos y medicamentos")
    void testGetSupplies() throws Exception {
        when(supplyService.getAllSuppliesWithStock()).thenReturn(List.of(
                Map.of("id", "sup-1", "name", "Vacuna Antiaftosa", "total_stock", 200.0)
        ));

        mockMvc.perform(get("/api/supplies"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].name").value("Vacuna Antiaftosa"))
                .andExpect(jsonPath("$[0].total_stock").value(200.0));
    }

    @Test
    @DisplayName("POST /api/supplies/movement debe registrar ingreso o egreso de stock")
    void testRecordMovement() throws Exception {
        SupplyMovementRequest dto = new SupplyMovementRequest(
                "sup-1",
                "wh-1",
                "ingreso_compra",
                50.0,
                "LOTE-2026",
                "2027-12-31",
                "FC-101",
                "Compra"
        );

        when(supplyService.recordSupplyMovement(any())).thenReturn(Map.of("status", "success"));

        mockMvc.perform(post("/api/supplies/movement")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(dto)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("success"));
    }
}
