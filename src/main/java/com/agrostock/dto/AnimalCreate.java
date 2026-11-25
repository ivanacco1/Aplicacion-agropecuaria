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
    Double target_weight_kg,
    String mother_id,
    String father_id,
    String pregnancy_stage
) {
    public AnimalCreate(
        String tag_number, String batch_id, String category_id, String paddock_id, String name,
        String breed, String gender, String birth_date, Double weight_kg, String rfid_chip,
        String notes, String reproductive_status, String insemination_date, String expected_calving_date,
        String slaughter_target_date, Double target_weight_kg
    ) {
        this(tag_number, batch_id, category_id, paddock_id, name, breed, gender, birth_date,
             weight_kg, rfid_chip, notes, reproductive_status, insemination_date,
             expected_calving_date, slaughter_target_date, target_weight_kg, null, null, null);
    }
}
