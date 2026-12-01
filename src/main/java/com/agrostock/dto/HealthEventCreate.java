package com.agrostock.dto;

public record HealthEventCreate(
    String batch_id,
    String supply_id,
    String supply_name,
    Integer heads_treated,
    Double dose_per_head,
    String warehouse_id,
    String operator_name,
    String notes
) {
    public HealthEventCreate(
        String batch_id,
        String supply_id,
        Integer heads_treated,
        Double dose_per_head,
        String warehouse_id,
        String operator_name,
        String notes
    ) {
        this(batch_id, supply_id, null, heads_treated, dose_per_head, warehouse_id, operator_name, notes);
    }
}
