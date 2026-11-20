package com.agrostock.dto;

public record AuthResponse(
    String accessToken,
    long expiresIn,
    String userId,
    String tenantId,
    String email,
    String role,
    String establishmentName
) {}
