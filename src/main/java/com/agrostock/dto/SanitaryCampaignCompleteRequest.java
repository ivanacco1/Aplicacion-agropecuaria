package com.agrostock.dto;

public record SanitaryCampaignCompleteRequest(
    String warehouse_id,
    String operator_name,
    Double dose_per_head,
    String notes
) {}
