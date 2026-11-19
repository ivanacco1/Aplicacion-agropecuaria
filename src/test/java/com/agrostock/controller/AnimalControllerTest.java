package com.agrostock.controller;

import com.agrostock.service.AnimalService;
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
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@ExtendWith(MockitoExtension.class)
class AnimalControllerTest {

    private MockMvc mockMvc;

    @Mock
    private AnimalService animalService;

    @InjectMocks
    private AnimalController animalController;

    @BeforeEach
    void setUp() {
        mockMvc = MockMvcBuilders.standaloneSetup(animalController).build();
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
}
