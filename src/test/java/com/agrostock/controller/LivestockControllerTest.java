package com.agrostock.controller;

import com.agrostock.dto.BatchCreate;
import com.agrostock.dto.BatchMovementRequest;
import com.agrostock.dto.BatchUpdate;
import com.agrostock.dto.PaddockCreate;
import com.agrostock.dto.QuickCounterUpdate;
import com.agrostock.service.LivestockService;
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
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@ExtendWith(MockitoExtension.class)
class LivestockControllerTest {

    private MockMvc mockMvc;
    private ObjectMapper objectMapper;

    @Mock
    private LivestockService livestockService;

    @InjectMocks
    private LivestockController livestockController;

    @BeforeEach
    void setUp() {
        mockMvc = MockMvcBuilders.standaloneSetup(livestockController).build();
        objectMapper = new ObjectMapper();
    }

    @Test
    @DisplayName("GET /api/batches debe retornar lotes de hacienda")
    void testGetBatches() throws Exception {
        when(livestockService.getAllBatches()).thenReturn(List.of(
                Map.of("id", "b-1", "name", "Lote Invernada", "head_count", 40)
        ));

        mockMvc.perform(get("/api/batches"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].name").value("Lote Invernada"))
                .andExpect(jsonPath("$[0].head_count").value(40));
    }

    @Test
    @DisplayName("POST /api/batches debe crear lote nuevo")
    void testCreateBatch() throws Exception {
        BatchCreate dto = new BatchCreate("Lote Nuevo", "p-1", "cat-1", 50, 320.0);
        when(livestockService.createBatch(any())).thenReturn(Map.of("id", "b-new", "status", "success"));

        mockMvc.perform(post("/api/batches")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(dto)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("success"));
    }

    @Test
    @DisplayName("PUT /api/batches/{id} debe actualizar lote")
    void testUpdateBatch() throws Exception {
        BatchUpdate dto = new BatchUpdate("Lote Editado", "p-1", "cat-1", 45, 330.0);
        when(livestockService.updateBatch(eq("b-1"), any())).thenReturn(Map.of("status", "success"));

        mockMvc.perform(put("/api/batches/b-1")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(dto)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("success"));
    }

    @Test
    @DisplayName("DELETE /api/batches/{id} debe eliminar lote")
    void testDeleteBatch() throws Exception {
        when(livestockService.deleteBatch("b-1")).thenReturn(Map.of("status", "success"));

        mockMvc.perform(delete("/api/batches/b-1"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("success"));
    }

    @Test
    @DisplayName("POST /api/batches/quick-counter debe actualizar conteo en manga")
    void testQuickCounter() throws Exception {
        QuickCounterUpdate dto = new QuickCounterUpdate("b-1", 2, "ingreso_nacimiento", null, "Manga");
        when(livestockService.updateQuickCounter(any())).thenReturn(Map.of("batch_id", "b-1", "new_count", 42));

        mockMvc.perform(post("/api/batches/quick-counter")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(dto)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.new_count").value(42));
    }

    @Test
    @DisplayName("POST /api/batches/move debe registrar movimiento de lote")
    void testMoveBatch() throws Exception {
        BatchMovementRequest dto = new BatchMovementRequest("b-1", "traslado_potrero", 40, "p-2", null, null, "Rotación");
        when(livestockService.processMovement(any())).thenReturn(Map.of("status", "success"));

        mockMvc.perform(post("/api/batches/move")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(dto)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("success"));
    }

    @Test
    @DisplayName("GET /api/paddocks debe retornar potreros")
    void testGetPaddocks() throws Exception {
        when(livestockService.getAllPaddocks()).thenReturn(List.of(
                Map.of("id", "p-1", "name", "Potrero 1", "hectares", 100.0)
        ));

        mockMvc.perform(get("/api/paddocks"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].name").value("Potrero 1"));
    }

    @Test
    @DisplayName("POST /api/paddocks debe crear potrero")
    void testCreatePaddock() throws Exception {
        PaddockCreate dto = new PaddockCreate("est-1", "Potrero Nuevo", 80.0);
        when(livestockService.createPaddock(any())).thenReturn(Map.of("status", "success"));

        mockMvc.perform(post("/api/paddocks")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(dto)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("success"));
    }

    @Test
    @DisplayName("GET /api/categories debe retornar catálogo de categorías")
    void testGetCategories() throws Exception {
        when(livestockService.getAllCategories()).thenReturn(List.of(
                Map.of("id", "cat-1", "name", "Novillos")
        ));

        mockMvc.perform(get("/api/categories"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].name").value("Novillos"));
    }

    @Test
    @DisplayName("GET /api/history debe retornar historial de movimientos")
    void testGetHistory() throws Exception {
        when(livestockService.getHistoryMovements(50)).thenReturn(List.of(
                Map.of("id", "mov-1", "movement_type", "ingreso_compra")
        ));

        mockMvc.perform(get("/api/history"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].movement_type").value("ingreso_compra"));
    }
}
