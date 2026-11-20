package com.agrostock.controller;

import com.agrostock.dto.DispatchCreate;
import com.agrostock.service.DispatchService;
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
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@ExtendWith(MockitoExtension.class)
class DispatchControllerTest {

    private MockMvc mockMvc;
    private ObjectMapper objectMapper;

    @Mock
    private DispatchService dispatchService;

    @InjectMocks
    private DispatchController dispatchController;

    @BeforeEach
    void setUp() {
        mockMvc = MockMvcBuilders.standaloneSetup(dispatchController).build();
        objectMapper = new ObjectMapper();
    }

    @Test
    @DisplayName("GET /api/dispatches debe retornar listado de remitos de despacho")
    void testGetDispatches() throws Exception {
        when(dispatchService.getAllDispatches()).thenReturn(List.of(Map.of(
                "id", "disp-1",
                "dispatch_number", "REM-2026-0001",
                "destination_name", "Frigorífico Swift",
                "head_count", 30
        )));

        mockMvc.perform(get("/api/dispatches"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].dispatch_number").value("REM-2026-0001"))
                .andExpect(jsonPath("$[0].destination_name").value("Frigorífico Swift"));
    }

    @Test
    @DisplayName("GET /api/dispatches/{id} debe retornar detalle de un remito")
    void testGetDispatchById() throws Exception {
        when(dispatchService.getDispatchById("disp-1")).thenReturn(Map.of(
                "id", "disp-1",
                "dispatch_number", "REM-2026-0001",
                "driver_name", "Mario Rossi"
        ));

        mockMvc.perform(get("/api/dispatches/disp-1"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.dispatch_number").value("REM-2026-0001"))
                .andExpect(jsonPath("$.driver_name").value("Mario Rossi"));
    }

    @Test
    @DisplayName("GET /api/dispatches/check-withdrawal/{batchId} debe auditar carencia activa SENASA")
    void testCheckWithdrawal() throws Exception {
        when(dispatchService.checkBatchWithdrawal("batch-1")).thenReturn(Map.of(
                "has_active_withdrawal", true,
                "days_left", 14,
                "warning_message", "ATENCIÓN: Carencia farmacológica activa. No despachar a faena."
        ));

        mockMvc.perform(get("/api/dispatches/check-withdrawal/batch-1"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.has_active_withdrawal").value(true))
                .andExpect(jsonPath("$.days_left").value(14));
    }

    @Test
    @DisplayName("POST /api/dispatches debe emitir remito oficial y retornar resultado")
    void testCreateDispatch() throws Exception {
        DispatchCreate dto = new DispatchCreate(
                "frigorifico",
                "Frigorífico Rioplatense",
                "Campana",
                "Transporte El Pampero",
                "Juan Capataz",
                "30123456",
                "AA123BB",
                "batch-1",
                25,
                420.0,
                "Veterinario de Turno",
                "Despacho programado",
                true
        );

        when(dispatchService.createDispatch(any())).thenReturn(Map.of(
                "id", "disp-new",
                "dispatch_number", "REM-2026-0042",
                "status", "success"
        ));

        mockMvc.perform(post("/api/dispatches")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(dto)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("success"))
                .andExpect(jsonPath("$.dispatch_number").value("REM-2026-0042"));
    }
}
