package com.agrostock.dto;

public record UserSummaryDto(
    String id,
    String email,
    String fullName,
    String role,
    boolean active,
    String createdAt
) {}
