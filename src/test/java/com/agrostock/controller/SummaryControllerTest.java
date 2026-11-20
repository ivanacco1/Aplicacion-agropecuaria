package com.agrostock.controller;

import com.agrostock.service.SummaryService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.util.Map;

import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@ExtendWith(MockitoExtension.class)
class SummaryControllerTest {

    private MockMvc mockMvc;

    @Mock
    private SummaryService summaryService;

    @InjectMocks
    private SummaryController summaryController;

    @BeforeEach
    void setUp() {
        mockMvc = MockMvcBuilders.standaloneSetup(summaryController).build();
    }

    @Test
    @DisplayName("GET /api/summary debe retornar dashboard de KPIs generales")
    void testGetSummary() throws Exception {
        when(summaryService.calculateSummary()).thenReturn(Map.of(
                "total_heads", 350,
                "total_paddocks", 6,
                "total_hectares", 420.0
        ));

        mockMvc.perform(get("/api/summary"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.total_heads").value(350))
                .andExpect(jsonPath("$.total_paddocks").value(6))
                .andExpect(jsonPath("$.total_hectares").value(420.0));
    }
}
