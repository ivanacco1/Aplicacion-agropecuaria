package com.agrostock.dto;

public record AnimalStatusUpdate(
    String reproductive_status,
    String insemination_date,
    String expected_calving_date,
    String slaughter_target_date,
    Double target_weight_kg
) {}
