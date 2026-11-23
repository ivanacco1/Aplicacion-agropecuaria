package com.agrostock.controller;

import com.agrostock.dto.DispatchCreate;
import com.agrostock.service.DispatchService;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/dispatches")
public class DispatchController {

    private final DispatchService dispatchService;

    public DispatchController(DispatchService dispatchService) {
        this.dispatchService = dispatchService;
    }

    @GetMapping
    public List<Map<String, Object>> getDispatches() {
        return dispatchService.getAllDispatches();
    }

    @GetMapping("/{id}")
    public Map<String, Object> getDispatch(@PathVariable String id) {
        return dispatchService.getDispatchById(id);
    }

    @GetMapping("/check-withdrawal/{batchId}")
    public Map<String, Object> checkWithdrawal(
            @PathVariable String batchId,
            @RequestParam(required = false) List<String> animal_ids) {
        if (animal_ids == null || animal_ids.isEmpty()) {
            return dispatchService.checkBatchWithdrawal(batchId);
        }
        return dispatchService.checkWithdrawal(batchId, animal_ids);
    }

    @GetMapping("/check-withdrawal")
    public Map<String, Object> checkWithdrawalFlexible(
            @RequestParam(required = false) String batch_id,
            @RequestParam(required = false) List<String> animal_ids) {
        return dispatchService.checkWithdrawal(batch_id, animal_ids);
    }

    @PostMapping
    public Map<String, Object> createDispatch(@RequestBody DispatchCreate dto) {
        return dispatchService.createDispatch(dto);
    }
}
