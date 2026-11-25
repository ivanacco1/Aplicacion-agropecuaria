package com.agrostock.dto;

import java.util.List;

public record BreedingSeasonCreate(
    String name,
    String female_batch_id,
    String start_date,
    String end_date,
    String service_type,
    Integer bull_count,
    String venereal_test_status,
    String venereal_test_date,
    List<String> bull_animal_ids,
    String notes
) {}
