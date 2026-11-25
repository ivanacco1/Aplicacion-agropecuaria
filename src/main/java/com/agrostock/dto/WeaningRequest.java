package com.agrostock.dto;

import java.util.List;

public record WeaningRequest(
    Integer calf_count,
    String target_paddock_id,
    String target_category_id,
    String new_batch_name,
    Double average_weight_kg,
    List<String> calf_animal_ids,
    String notes
) {}
