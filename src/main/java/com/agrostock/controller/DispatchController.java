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
    public Map<String, Object> checkWithdrawal(@PathVariable String batchId) {
        return dispatchService.checkBatchWithdrawal(batchId);
    }

    @PostMapping
    public Map<String, Object> createDispatch(@RequestBody DispatchCreate dto) {
        return dispatchService.createDispatch(dto);
    }
}
