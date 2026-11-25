package com.agrostock.controller;

import com.agrostock.dto.BatchExpenseCreate;
import com.agrostock.dto.FixedOperatingCostCreate;
import com.agrostock.dto.LivestockPurchaseCreate;
import com.agrostock.dto.MarketPriceUpdate;
import com.agrostock.dto.SaleSettlementCreate;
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

    @GetMapping("/production-result")
    public Map<String, Object> getProductionResult(
            @RequestParam(required = false) String from,
            @RequestParam(required = false) String to,
            @RequestParam(required = false) Double initialInventoryKg) {
        return economicsService.getProductionResult(from, to, initialInventoryKg);
    }

    @GetMapping("/purchases")
    public List<Map<String, Object>> getPurchases() {
        return economicsService.getPurchases();
    }

    @PostMapping("/purchases")
    public Map<String, Object> createPurchase(@RequestBody LivestockPurchaseCreate dto) {
        return economicsService.createPurchase(dto);
    }

    @DeleteMapping("/purchases/{id}")
    public Map<String, Object> deletePurchase(@PathVariable String id) {
        return economicsService.deletePurchase(id);
    }

    @GetMapping("/settlements")
    public List<Map<String, Object>> getSaleSettlements() {
        return economicsService.getSaleSettlements();
    }

    @PostMapping("/settlements")
    public Map<String, Object> createSaleSettlement(@RequestBody SaleSettlementCreate dto) {
        return economicsService.createSaleSettlement(dto);
    }

    @DeleteMapping("/settlements/{id}")
    public Map<String, Object> deleteSaleSettlement(@PathVariable String id) {
        return economicsService.deleteSaleSettlement(id);
    }

    @GetMapping("/fixed-costs")
    public List<Map<String, Object>> getFixedCosts() {
        return economicsService.getFixedCosts();
    }

    @PostMapping("/fixed-costs")
    public Map<String, Object> createFixedCost(@RequestBody FixedOperatingCostCreate dto) {
        return economicsService.createFixedCost(dto);
    }

    @DeleteMapping("/fixed-costs/{id}")
    public Map<String, Object> deleteFixedCost(@PathVariable String id) {
        return economicsService.deleteFixedCost(id);
    }
}
