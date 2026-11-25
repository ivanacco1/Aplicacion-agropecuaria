package com.agrostock.dto;

public record SaleSettlementCreate(
    String dispatch_note_id,
    String batch_id,
    String settlement_date,
    String buyer_name,
    Integer head_count,
    Double live_weight_kg,
    Double carcass_weight_kg,
    Double dressing_pct,
    Double price_per_kg,
    Boolean price_is_carcass,
    Double commission_amount,
    Double freight_amount,
    Double tax_amount,
    String notes
) {}
