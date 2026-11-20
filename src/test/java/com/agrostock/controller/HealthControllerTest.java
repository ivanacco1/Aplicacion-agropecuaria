package com.agrostock.controller;

import com.agrostock.dto.HealthEventCreate;
import com.agrostock.service.HealthService;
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
class HealthControllerTest {

    private MockMvc mockMvc;
    private ObjectMapper objectMapper;

    @Mock
    private HealthService healthService;

    @InjectMocks
    private HealthController healthController;

    @BeforeEach
    void setUp() {
        mockMvc = MockMvcBuilders.standaloneSetup(healthController).build();
        objectMapper = new ObjectMapper();
    }

    @Test
    @DisplayName("GET /api/health-events debe retornar lista de tratamientos sanitarios")
    void testGetHealthEvents() throws Exception {
        when(healthService.getAllHealthEvents()).thenReturn(List.of(
                Map.of("id", "ev-1", "supply_name", "Ivermectina", "is_active_withdrawal", true)
        ));

        mockMvc.perform(get("/api/health-events"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].supply_name").value("Ivermectina"))
                .andExpect(jsonPath("$[0].is_active_withdrawal").value(true));
    }

    @Test
    @DisplayName("POST /api/health-events debe registrar un tratamiento veterinario")
    void testCreateHealthEvent() throws Exception {
        HealthEventCreate dto = new HealthEventCreate(
                "batch-1",
                "sup-1",
                50,
                5.0,
                "wh-1",
                "Dr. Veterinario",
                "Dosis preventiva"
        );

        when(healthService.recordTreatment(any())).thenReturn(Map.of(
                "id", "ev-new",
                "status", "success",
                "days_of_withdrawal", 35
        ));

        mockMvc.perform(post("/api/health-events")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(dto)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("success"))
                .andExpect(jsonPath("$.days_of_withdrawal").value(35));
    }
}
