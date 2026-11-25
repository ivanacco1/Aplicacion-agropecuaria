package com.agrostock.controller;

import com.agrostock.dto.InfrastructureAssetCreate;
import com.agrostock.dto.RainfallRecordCreate;
import com.agrostock.service.FieldOpsService;
import org.springframework.web.bind.annotation.*;

import java.util.Map;

@RestController
@RequestMapping("/api")
public class FieldOpsController {

    private final FieldOpsService fieldOpsService;

    public FieldOpsController(FieldOpsService fieldOpsService) {
        this.fieldOpsService = fieldOpsService;
    }

    @GetMapping("/rainfall")
    public Map<String, Object> getRainfall() {
        return fieldOpsService.getRainfallSummary();
    }

    @PostMapping("/rainfall")
    public Map<String, Object> createRainfall(@RequestBody RainfallRecordCreate dto) {
        return fieldOpsService.createRainfall(dto);
    }

    @DeleteMapping("/rainfall/{id}")
    public Map<String, Object> deleteRainfall(@PathVariable String id) {
        return fieldOpsService.deleteRainfall(id);
    }

    @GetMapping("/infrastructure")
    public Map<String, Object> getInfrastructure(@RequestParam(required = false) String paddockId) {
        return fieldOpsService.getInfrastructureOverview(paddockId);
    }

    @PostMapping("/infrastructure")
    public Map<String, Object> createInfrastructure(@RequestBody InfrastructureAssetCreate dto) {
        return fieldOpsService.createInfrastructureAsset(dto);
    }

    @PutMapping("/infrastructure/{id}")
    public Map<String, Object> updateInfrastructure(@PathVariable String id, @RequestBody Map<String, String> payload) {
        return fieldOpsService.updateInfrastructureAsset(id, payload);
    }

    @DeleteMapping("/infrastructure/{id}")
    public Map<String, Object> deleteInfrastructure(@PathVariable String id) {
        return fieldOpsService.deleteInfrastructureAsset(id);
    }
}
