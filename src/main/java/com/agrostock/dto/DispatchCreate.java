package com.agrostock.dto;

public record DispatchCreate(
    String destination_type,
    String destination_name,
    String destination_locality,
    String transport_name,
    String driver_name,
    String driver_dni,
    String truck_plate,
    String batch_id,
    Integer head_count,
    Double average_weight_kg,
    String operator_name,
    String notes,
    Boolean deduct_from_stock
) {}
