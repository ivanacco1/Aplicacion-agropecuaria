package com.agrostock.dto;

public record SanitaryCampaignCreate(
    String name,
    String campaign_type,
    String target_batch_id,
    String target_category_id,
    String supply_id,
    Double dose_per_head,
    String scheduled_date,
    Integer recurrence_days,
    String notes
) {}
