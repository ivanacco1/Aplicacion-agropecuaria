package com.agrostock.dto;

public record AnimalStatusUpdate(
    String reproductive_status,
    String insemination_date,
    String expected_calving_date,
    String slaughter_target_date,
    Double target_weight_kg,
    String mother_id,
    String father_id,
    String pregnancy_stage
) {
    public AnimalStatusUpdate(
        String reproductive_status,
        String insemination_date,
        String expected_calving_date,
        String slaughter_target_date,
        Double target_weight_kg
    ) {
        this(reproductive_status, insemination_date, expected_calving_date, slaughter_target_date,
             target_weight_kg, null, null, null);
    }
}
