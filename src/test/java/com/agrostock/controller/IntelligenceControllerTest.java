package com.agrostock.controller;

import com.agrostock.service.IntelligenceService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.util.List;
import java.util.Map;

import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@ExtendWith(MockitoExtension.class)
class IntelligenceControllerTest {

    private MockMvc mockMvc;

    @Mock
    private IntelligenceService intelligenceService;

    @InjectMocks
    private IntelligenceController intelligenceController;

    @BeforeEach
    void setUp() {
        mockMvc = MockMvcBuilders.standaloneSetup(intelligenceController).build();
    }

    @Test
    @DisplayName("GET /api/intelligence/slaughter-projections debe retornar proyecciones de peso y faena")
    void testGetSlaughterProjections() throws Exception {
        when(intelligenceService.getSlaughterProjections()).thenReturn(Map.of(
                "total_monitored", 45,
                "projected_animals", List.of(Map.of("tag_number", "AR-501", "days_to_target", 30))
        ));

        mockMvc.perform(get("/api/intelligence/slaughter-projections"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.total_monitored").value(45))
                .andExpect(jsonPath("$.projected_animals[0].tag_number").value("AR-501"));
    }

    @Test
    @DisplayName("GET /api/intelligence/rotation-advice debe retornar recomendaciones agronómicas de pastoreo")
    void testGetPastureRotationAdvice() throws Exception {
        when(intelligenceService.getPastureRotationAdvice()).thenReturn(Map.of(
                "status", "critical_attention",
                "recommended_moves", List.of(Map.of("from_paddock", "P-1", "to_paddock", "P-2"))
        ));

        mockMvc.perform(get("/api/intelligence/rotation-advice"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("critical_attention"));
    }

    @Test
    @DisplayName("GET /api/intelligence/dispatch-audit/{batchId} debe auditar lote para salida")
    void testAuditDispatchTroup() throws Exception {
        when(intelligenceService.auditDispatchTroup("batch-10")).thenReturn(Map.of(
                "can_dispatch", true,
                "head_count", 40
        ));

        mockMvc.perform(get("/api/intelligence/dispatch-audit/batch-10"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.can_dispatch").value(true));
    }
}
