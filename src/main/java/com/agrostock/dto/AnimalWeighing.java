package com.agrostock.dto;

public record AnimalWeighing(
    Double weight_kg,
    String notes,
    String operator_name
) {}
