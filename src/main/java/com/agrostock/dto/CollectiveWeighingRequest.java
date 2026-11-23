package com.agrostock.dto;

public record CollectiveWeighingRequest(
    Double total_weight_kg,
    Integer head_count,
    String notes
) {}
