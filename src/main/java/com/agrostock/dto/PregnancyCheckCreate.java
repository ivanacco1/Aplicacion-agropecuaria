package com.agrostock.dto;

public record PregnancyCheckCreate(
    String breeding_season_id,
    String batch_id,
    String animal_id,
    String check_date,
    String result,
    Integer heads_checked,
    String operator_name,
    String notes
) {}
