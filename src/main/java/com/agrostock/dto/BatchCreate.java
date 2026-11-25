package com.agrostock.dto;

public record BatchCreate(
    String name,
    String paddock_id,
    String category_id,
    Integer head_count,
    Double average_weight_kg,
    String physiological_state
) {
    public BatchCreate(String name, String paddock_id, String category_id, Integer head_count, Double average_weight_kg) {
        this(name, paddock_id, category_id, head_count, average_weight_kg, "general");
    }
}
