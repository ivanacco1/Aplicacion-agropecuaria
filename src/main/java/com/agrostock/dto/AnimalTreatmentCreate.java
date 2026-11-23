package com.agrostock.dto;

public record AnimalTreatmentCreate(
    String supply_id,
    Double dose,
    String event_type,
    String event_date,
    String warehouse_id,
    String operator_name,
    String description
) {
}
