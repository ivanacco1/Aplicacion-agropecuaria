package com.agrostock.controller;

import com.agrostock.dto.BreedingSeasonCreate;
import com.agrostock.dto.PregnancyCheckCreate;
import com.agrostock.service.ReproductionService;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/reproduction")
public class ReproductionController {

    private final ReproductionService reproductionService;

    public ReproductionController(ReproductionService reproductionService) {
        this.reproductionService = reproductionService;
    }

    @GetMapping("/seasons")
    public List<Map<String, Object>> getSeasons() {
        return reproductionService.getAllSeasons();
    }

    @PostMapping("/seasons")
    public Map<String, Object> createSeason(@RequestBody BreedingSeasonCreate dto) {
        return reproductionService.createSeason(dto);
    }

    @PutMapping("/seasons/{id}/venereal-status")
    public Map<String, Object> updateVenerealStatus(
            @PathVariable String id,
            @RequestBody Map<String, String> payload) {
        return reproductionService.updateVenerealStatus(id, payload);
    }

    @GetMapping("/pregnancy-checks")
    public List<Map<String, Object>> getPregnancyChecks() {
        return reproductionService.getAllPregnancyChecks();
    }

    @PostMapping("/pregnancy-checks")
    public Map<String, Object> recordPregnancyCheck(@RequestBody PregnancyCheckCreate dto) {
        return reproductionService.recordPregnancyCheck(dto);
    }

    @GetMapping("/metrics")
    public Map<String, Object> getMetrics() {
        return reproductionService.getMetrics();
    }
}
