package com.agrostock.dto;

public record UserDto(
    String userId,
    String tenantId,
    String email,
    String fullName,
    String role,
    String establishmentName,
    boolean active
) {}
