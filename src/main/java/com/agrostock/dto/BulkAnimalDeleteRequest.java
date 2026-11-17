package com.agrostock.dto;

import java.util.List;

public record BulkAnimalDeleteRequest(
    List<String> animal_ids,
    Boolean deduct_from_batch
) {}
