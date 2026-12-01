package com.agrostock.dto;

public record FixedOperatingCostCreate(
    String cost_category,
    String description,
    Double amount,
    String cost_date
) {}
