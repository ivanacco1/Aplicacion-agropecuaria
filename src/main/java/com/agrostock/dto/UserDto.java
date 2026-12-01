package com.agrostock.dto;

public record UserDto(
    String userId,
    String email,
    String fullName,
    String role,
    boolean active
) {}
