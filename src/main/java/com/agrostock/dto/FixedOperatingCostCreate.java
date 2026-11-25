package com.agrostock.dto;

public record FixedOperatingCostCreate(
    String establishment_id,
    String cost_category,
    String description,
    Double amount,
    String cost_date
) {}
