package com.agrostock.controller;

import com.agrostock.dto.SanitaryCampaignCompleteRequest;
import com.agrostock.dto.SanitaryCampaignCreate;
import com.agrostock.service.SanitaryScheduleService;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/health-schedule")
public class SanitaryScheduleController {

    private final SanitaryScheduleService sanitaryScheduleService;

    public SanitaryScheduleController(SanitaryScheduleService sanitaryScheduleService) {
        this.sanitaryScheduleService = sanitaryScheduleService;
    }

    @GetMapping
    public List<Map<String, Object>> getAllCampaigns(@RequestParam(required = false) String status) {
        return sanitaryScheduleService.getAllCampaigns(status);
    }

    @GetMapping("/alerts")
    public Map<String, Object> getAlerts() {
        return sanitaryScheduleService.getAlertsSummary();
    }

    @PostMapping
    public Map<String, Object> createCampaign(@RequestBody SanitaryCampaignCreate dto) {
        return sanitaryScheduleService.createCampaign(dto);
    }

    @PutMapping("/{id}")
    public Map<String, Object> updateCampaign(@PathVariable String id, @RequestBody SanitaryCampaignCreate dto) {
        return sanitaryScheduleService.updateCampaign(id, dto);
    }

    @PostMapping("/{id}/complete")
    public Map<String, Object> completeCampaign(
            @PathVariable String id,
            @RequestBody(required = false) SanitaryCampaignCompleteRequest req) {
        return sanitaryScheduleService.completeCampaign(id, req);
    }

    @DeleteMapping("/{id}")
    public Map<String, Object> deleteCampaign(@PathVariable String id) {
        return sanitaryScheduleService.deleteCampaign(id);
    }
}
