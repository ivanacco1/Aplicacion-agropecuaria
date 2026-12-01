package com.agrostock.controller;

import com.agrostock.dto.BatchCreate;
import com.agrostock.dto.BatchMovementRequest;
import com.agrostock.dto.BatchReclassifyRequest;
import com.agrostock.dto.BatchUpdate;
import com.agrostock.dto.CategoryRequest;
import com.agrostock.dto.CollectiveWeighingRequest;
import com.agrostock.dto.PaddockCreate;
import com.agrostock.dto.PaddockGeometryUpdate;
import com.agrostock.dto.QuickCounterUpdate;
import com.agrostock.dto.WeaningRequest;
import com.agrostock.service.LivestockService;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api")
public class LivestockController {

    private final LivestockService livestockService;

    public LivestockController(LivestockService livestockService) {
        this.livestockService = livestockService;
    }

    // Lotes de Hacienda
    @GetMapping("/batches")
    public List<Map<String, Object>> getBatches() {
        return livestockService.getAllBatches();
    }

    @PostMapping("/batches")
    public Map<String, Object> createBatch(@RequestBody BatchCreate b) {
        return livestockService.createBatch(b);
    }

    @PutMapping("/batches/{id}")
    public Map<String, Object> updateBatch(@PathVariable String id, @RequestBody BatchUpdate b) {
        return livestockService.updateBatch(id, b);
    }

    @DeleteMapping("/batches/{id}")
    public Map<String, Object> deleteBatch(@PathVariable String id) {
        return livestockService.deleteBatch(id);
    }

    @PostMapping("/batches/quick-counter")
    public Map<String, Object> quickCounter(@RequestBody QuickCounterUpdate q) {
        return livestockService.updateQuickCounter(q);
    }

    @PostMapping("/batches/move")
    public Map<String, Object> moveBatch(@RequestBody BatchMovementRequest m) {
        return livestockService.processMovement(m);
    }

    @PostMapping("/batches/{id}/collective-weigh")
    public Map<String, Object> collectiveWeighBatch(
            @PathVariable String id,
            @RequestBody CollectiveWeighingRequest req) {
        return livestockService.recordCollectiveWeighing(id, req);
    }

    @PostMapping("/batches/{id}/wean")
    public Map<String, Object> weanBatch(@PathVariable String id, @RequestBody WeaningRequest req) {
        return livestockService.weanBatch(id, req);
    }

    @PostMapping("/batches/{id}/reclassify")
    public Map<String, Object> reclassifyBatch(@PathVariable String id, @RequestBody BatchReclassifyRequest req) {
        return livestockService.reclassifyBatch(id, req);
    }

    // Potreros y Ubicaciones
    @GetMapping("/paddocks")
    public List<Map<String, Object>> getPaddocks() {
        return livestockService.getAllPaddocks();
    }

    @PostMapping("/paddocks")
    public Map<String, Object> createPaddock(@RequestBody PaddockCreate p) {
        return livestockService.createPaddock(p);
    }

    @PutMapping("/paddocks/{id}")
    public Map<String, Object> updatePaddock(@PathVariable String id, @RequestBody PaddockCreate p) {
        return livestockService.updatePaddock(id, p);
    }

    @PutMapping("/paddocks/{id}/geometry")
    public Map<String, Object> updatePaddockGeometry(@PathVariable String id, @RequestBody PaddockGeometryUpdate dto) {
        return livestockService.updatePaddockGeometry(id, dto);
    }

    // Catálogos Auxiliares
    @GetMapping("/categories")
    public List<Map<String, Object>> getCategories() {
        return livestockService.getAllCategories();
    }

    @PostMapping("/categories")
    public Map<String, Object> createCategory(@RequestBody CategoryRequest dto) {
        return livestockService.createCategory(dto);
    }

    @PutMapping("/categories/{id}")
    public Map<String, Object> updateCategory(@PathVariable String id, @RequestBody CategoryRequest dto) {
        return livestockService.updateCategory(id, dto);
    }

    @DeleteMapping("/categories/{id}")
    public Map<String, Object> deleteCategory(@PathVariable String id) {
        return livestockService.deleteCategory(id);
    }

    @GetMapping("/warehouses")
    public List<Map<String, Object>> getWarehouses() {
        return livestockService.getAllWarehouses();
    }

    // Auditoría
    @GetMapping("/history")
    public List<Map<String, Object>> getHistory() {
        return livestockService.getHistoryMovements(50);
    }
}
