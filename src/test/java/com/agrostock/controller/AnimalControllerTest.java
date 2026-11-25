package com.agrostock.controller;

import com.agrostock.dto.AnimalCreate;
import com.agrostock.dto.AnimalStatusUpdate;
import com.agrostock.dto.AnimalWeighing;
import com.agrostock.dto.BulkAnimalDeleteRequest;
import com.agrostock.service.AnimalService;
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
class AnimalControllerTest {

    private MockMvc mockMvc;
    private ObjectMapper objectMapper;

    @Mock
    private AnimalService animalService;

    @InjectMocks
    private AnimalController animalController;

    @BeforeEach
    void setUp() {
        mockMvc = MockMvcBuilders.standaloneSetup(animalController).build();
        objectMapper = new ObjectMapper();
    }

    @Test
    @DisplayName("GET /api/animals debe retornar listado de animales con HTTP 200")
    void testGetAnimals() throws Exception {
        Map<String, Object> mockAnimal = Map.of(
                "id", "anim-1",
                "tag_number", "AR-2024",
                "breed", "Angus",
                "weight_kg", 390.5
        );

        when(animalService.getAllAnimals(any(), any(), any())).thenReturn(List.of(mockAnimal));

        mockMvc.perform(get("/api/animals")
                        .contentType(MediaType.APPLICATION_JSON))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].tag_number").value("AR-2024"))
                .andExpect(jsonPath("$[0].weight_kg").value(390.5));
    }

    @Test
    @DisplayName("GET /api/animals/{id} debe retornar detalle de un animal")
    void testGetAnimalById() throws Exception {
        when(animalService.getAnimalById("anim-1")).thenReturn(Map.of(
                "id", "anim-1",
                "tag_number", "AR-2024",
                "breed", "Hereford"
        ));

        mockMvc.perform(get("/api/animals/anim-1"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.tag_number").value("AR-2024"))
                .andExpect(jsonPath("$.breed").value("Hereford"));
    }

    @Test
    @DisplayName("POST /api/animals debe dar de alta un animal trazado con caravana")
    void testCreateAnimal() throws Exception {
        AnimalCreate dto = new AnimalCreate(
                "AR-9999", null, null, null, "Toro Campeón", "Brangus", "macho",
                "2024-05-10", 410.0, "982000111222333", "Excelente", "normal",
                null, null, null, 460.0
        );

        when(animalService.createAnimal(any())).thenReturn(Map.of(
                "id", "anim-new",
                "status", "success",
                "tag_number", "AR-9999"
        ));

        mockMvc.perform(post("/api/animals")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(dto)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("success"))
                .andExpect(jsonPath("$.tag_number").value("AR-9999"));
    }

    @Test
    @DisplayName("POST /api/animals/{id}/weigh debe registrar un nuevo pesaje individual")
    void testWeighAnimal() throws Exception {
        AnimalWeighing dto = new AnimalWeighing(405.0, "Balanza de manga", "Juan Capataz");

        when(animalService.recordWeighing(eq("anim-1"), any())).thenReturn(Map.of(
                "status", "success",
                "new_weight_kg", 405.0
        ));

        mockMvc.perform(post("/api/animals/anim-1/weigh")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(dto)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.new_weight_kg").value(405.0));
    }

    @Test
    @DisplayName("PUT /api/animals/{id}/status debe actualizar estado del animal")
    void testUpdateAnimalStatus() throws Exception {
        AnimalStatusUpdate dto = new AnimalStatusUpdate("prenada", "2026-08-01", "2027-05-10", null, 450.0);

        when(animalService.updateStatus(eq("anim-1"), any())).thenReturn(Map.of(
                "status", "success"
        ));

        mockMvc.perform(put("/api/animals/anim-1/status")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(dto)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("success"));
    }

    @Test
    @DisplayName("DELETE /api/animals/{id} debe eliminar animal trazado")
    void testDeleteAnimal() throws Exception {
        when(animalService.deleteAnimal("anim-1")).thenReturn(Map.of("status", "success"));

        mockMvc.perform(delete("/api/animals/anim-1"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("success"));
    }

    @Test
    @DisplayName("POST /api/animals/bulk-delete debe eliminar lista de animales en lote")
    void testBulkDeleteAnimals() throws Exception {
        BulkAnimalDeleteRequest dto = new BulkAnimalDeleteRequest(List.of("anim-1", "anim-2"), true);

        when(animalService.bulkDeleteAnimals(any())).thenReturn(Map.of(
                "status", "success",
                "deleted_count", 2
        ));

        mockMvc.perform(post("/api/animals/bulk-delete")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(dto)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.deleted_count").value(2));
    }

    @Test
    @DisplayName("GET /api/animals con page y size debe retornar respuesta paginada")
    void testGetAnimalsPaged() throws Exception {
        Map<String, Object> mockAnimal = Map.of(
                "id", "anim-1",
                "tag_number", "AR-2024"
        );
        when(animalService.getAnimalsPaged(any(), any(), any(), eq(1), eq(25)))
                .thenReturn(Map.of(
                        "items", List.of(mockAnimal),
                        "total", 30L,
                        "page", 1,
                        "size", 25,
                        "totalPages", 2
                ));

        mockMvc.perform(get("/api/animals?page=1&size=25"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items[0].tag_number").value("AR-2024"))
                .andExpect(jsonPath("$.total").value(30))
                .andExpect(jsonPath("$.page").value(1))
                .andExpect(jsonPath("$.size").value(25))
                .andExpect(jsonPath("$.totalPages").value(2));
    }
}
