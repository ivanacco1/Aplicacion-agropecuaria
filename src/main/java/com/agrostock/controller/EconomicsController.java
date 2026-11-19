package com.agrostock.controller;

import com.agrostock.dto.MarketPriceUpdate;
import com.agrostock.service.EconomicsService;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/economics")
public class EconomicsController {

    private final EconomicsService economicsService;

    public EconomicsController(EconomicsService economicsService) {
        this.economicsService = economicsService;
    }

    @GetMapping("/summary")
    public Map<String, Object> getEconomicsSummary() {
        return economicsService.getEconomicsSummary();
    }

    @GetMapping("/market-prices")
    public List<Map<String, Object>> getMarketPrices() {
        return economicsService.getMarketPrices();
    }

    @PutMapping("/market-prices/{categoryName}")
    public Map<String, Object> updateMarketPrice(
            @PathVariable String categoryName,
            @RequestBody MarketPriceUpdate dto) {
        return economicsService.updateMarketPrice(categoryName, dto);
    }

    @GetMapping("/batch-margins")
    public List<Map<String, Object>> getBatchEconomics() {
        return economicsService.getBatchEconomics();
    }
}
