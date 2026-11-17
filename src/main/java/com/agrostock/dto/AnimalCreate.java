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
    String notes
) {}
