package com.agrostock.dto;

public record RainfallRecordCreate(
    String establishment_id,
    String paddock_id,
    String record_date,
    Double millimeters,
    String operator_name,
    String notes
) {}
