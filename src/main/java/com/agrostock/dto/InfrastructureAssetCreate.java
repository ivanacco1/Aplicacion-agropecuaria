package com.agrostock.dto;

public record InfrastructureAssetCreate(
    String paddock_id,
    String asset_type,
    String name,
    String condition_status,
    String last_inspection_date,
    String reported_by,
    String notes
) {}
