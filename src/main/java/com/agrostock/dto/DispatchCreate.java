package com.agrostock.dto;

import java.util.List;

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
    Boolean deduct_from_stock,
    String external_dte_number,
    List<String> animal_ids
) {
    public DispatchCreate(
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
    ) {
        this(
            destination_type, destination_name, destination_locality, transport_name,
            driver_name, driver_dni, truck_plate, batch_id, head_count, average_weight_kg,
            operator_name, notes, deduct_from_stock, null, null
        );
    }

    public DispatchCreate(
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
        Boolean deduct_from_stock,
        String external_dte_number
    ) {
        this(
            destination_type, destination_name, destination_locality, transport_name,
            driver_name, driver_dni, truck_plate, batch_id, head_count, average_weight_kg,
            operator_name, notes, deduct_from_stock, external_dte_number, null
        );
    }
}
