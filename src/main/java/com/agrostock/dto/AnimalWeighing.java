package com.agrostock.dto;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;

public record AnimalWeighing(
    @NotNull(message = "El peso es obligatorio")
    @Positive(message = "El peso debe ser mayor a 0 kg")
    Double weight_kg,
    String notes,
    String operator_name,
    String event_date
) {
    public AnimalWeighing(Double weight_kg, String notes, String operator_name) {
        this(weight_kg, notes, operator_name, null);
    }
}
