package com.agrostock.controller;

import com.agrostock.dto.BatchExpenseCreate;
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
    public Map<String, Object> getEconomicsSummary(
            @RequestParam(required = false) Double shrinkagePct) {
        return shrinkagePct != null
                ? economicsService.getEconomicsSummary(shrinkagePct)
                : economicsService.getEconomicsSummary();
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
    public List<Map<String, Object>> getBatchEconomics(
            @RequestParam(required = false) Double shrinkagePct) {
        return shrinkagePct != null
                ? economicsService.getBatchEconomics(shrinkagePct)
                : economicsService.getBatchEconomics();
    }

    @GetMapping("/expenses")
    public List<Map<String, Object>> getBatchExpenses(@RequestParam(required = false) String batchId) {
        return economicsService.getBatchExpenses(batchId);
    }

    @PostMapping("/expenses")
    public Map<String, Object> createBatchExpense(@RequestBody BatchExpenseCreate dto) {
        return economicsService.createBatchExpense(dto);
    }

    @DeleteMapping("/expenses/{id}")
    public Map<String, Object> deleteBatchExpense(@PathVariable String id) {
        return economicsService.deleteBatchExpense(id);
    }
}
