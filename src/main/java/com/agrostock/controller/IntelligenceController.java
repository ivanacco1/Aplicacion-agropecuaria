package com.agrostock.controller;

import com.agrostock.service.IntelligenceService;
import org.springframework.web.bind.annotation.*;

import java.util.Map;

@RestController
@RequestMapping("/api/intelligence")
public class IntelligenceController {

    private final IntelligenceService intelligenceService;

    public IntelligenceController(IntelligenceService intelligenceService) {
        this.intelligenceService = intelligenceService;
    }

    @GetMapping("/slaughter-projections")
    public Map<String, Object> getSlaughterProjections() {
        return intelligenceService.getSlaughterProjections();
    }

    @GetMapping("/rotation-advice")
    public Map<String, Object> getPastureRotationAdvice() {
        return intelligenceService.getPastureRotationAdvice();
    }

    @GetMapping("/dispatch-audit/{batchId}")
    public Map<String, Object> auditDispatchTroup(@PathVariable String batchId) {
        return intelligenceService.auditDispatchTroup(batchId);
    }
}
