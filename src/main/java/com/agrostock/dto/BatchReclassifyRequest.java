package com.agrostock.dto;

import java.util.List;

public record BatchReclassifyRequest(
    String target_category_id,
    Integer head_count,
    String new_batch_name,
    String physiological_state,
    List<String> animal_ids,
    String notes
) {}
