package com.agrostock.dto;

public record AnimalCreate(
    String tag_number,
    String batch_id,
    String category_id,
    String paddock_id,
    String name,
    String breed,
    String gender,
    String birth_date,
    Double weight_kg,
    String rfid_chip,
    String notes,
    String reproductive_status,
    String insemination_date,
    String expected_calving_date,
    String slaughter_target_date,
    Double target_weight_kg
) {}
