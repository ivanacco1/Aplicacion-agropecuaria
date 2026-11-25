package com.agrostock.controller;

import com.agrostock.dto.AnimalCreate;
import com.agrostock.dto.AnimalStatusUpdate;
import com.agrostock.dto.AnimalTreatmentCreate;
import com.agrostock.dto.AnimalWeighing;
import com.agrostock.dto.BulkAnimalDeleteRequest;
import com.agrostock.service.AnimalService;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/animals")
public class AnimalController {

    private final AnimalService animalService;

    public AnimalController(AnimalService animalService) {
        this.animalService = animalService;
    }

    @GetMapping
    public Object getAnimals(
            @RequestParam(required = false) String q,
            @RequestParam(required = false) String category_id,
            @RequestParam(required = false) String paddock_id,
            @RequestParam(required = false) Integer page,
            @RequestParam(required = false) Integer size) {
        if (page != null || size != null) {
            int safePage = page != null ? page : 0;
            int safeSize = size != null ? size : 50;
            return animalService.getAnimalsPaged(q, category_id, paddock_id, safePage, safeSize);
        }
        return animalService.getAllAnimals(q, category_id, paddock_id);
    }

    @GetMapping("/{id}")
    public Map<String, Object> getAnimal(@PathVariable String id) {
        return animalService.getAnimalById(id);
    }

    @PostMapping
    public Map<String, Object> createAnimal(@RequestBody AnimalCreate dto) {
        return animalService.createAnimal(dto);
    }

    @PutMapping("/{id}/status")
    public Map<String, Object> updateAnimalStatus(@PathVariable String id, @RequestBody AnimalStatusUpdate dto) {
        return animalService.updateStatus(id, dto);
    }

    @PostMapping("/{id}/weigh")
    public Map<String, Object> weighAnimal(@PathVariable String id, @RequestBody AnimalWeighing dto) {
        return animalService.recordWeighing(id, dto);
    }

    @PostMapping("/{id}/treatments")
    public Map<String, Object> recordAnimalTreatment(@PathVariable String id, @RequestBody AnimalTreatmentCreate dto) {
        return animalService.recordTreatment(id, dto);
    }

    @DeleteMapping("/{id}")
    public Map<String, Object> deleteAnimal(@PathVariable String id) {
        return animalService.deleteAnimal(id);
    }

    @PostMapping("/bulk-delete")
    public Map<String, Object> bulkDeleteAnimals(@RequestBody BulkAnimalDeleteRequest dto) {
        return animalService.bulkDeleteAnimals(dto);
    }
}
