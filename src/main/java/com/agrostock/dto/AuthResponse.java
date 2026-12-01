package com.agrostock.dto;

public record AuthResponse(
    String accessToken,
    long expiresIn,
    String userId,
    String email,
    String fullName,
    String role
) {}
