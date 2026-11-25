package com.agrostock.dto;

public record LivestockPurchaseCreate(
    String batch_id,
    String category_id,
    String purchase_date,
    String supplier_name,
    Integer head_count,
    Double total_weight_kg,
    Double price_per_kg,
    Double freight_cost,
    Double commission_cost,
    String notes
) {}
