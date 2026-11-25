package com.agrostock.dto;

public record PaddockCreate(
    String establishment_id,
    String name,
    Double hectares,
    String forage_type,
    Double estimated_biomass_kg_dm_ha,
    Double min_residual_kg_dm_ha,
    Integer max_grazing_days,
    Integer min_rest_days
) {
    public PaddockCreate(String establishment_id, String name, Double hectares) {
        this(establishment_id, name, hectares, "campo_natural", 1800.0, 800.0, null, null);
    }
}
