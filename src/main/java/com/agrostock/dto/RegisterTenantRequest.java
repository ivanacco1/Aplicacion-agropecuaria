package com.agrostock.dto;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record RegisterTenantRequest(
    @NotBlank(message = "El nombre del establecimiento es requerido")
    String establishmentName,

    @NotBlank(message = "El email del administrador es requerido")
    @Email(message = "Formato de email inválido")
    String email,

    @NotBlank(message = "La contraseña es requerida")
    @Size(min = 8, max = 72, message = "La contraseña debe tener entre 8 y 72 caracteres")
    String password,

    @NotBlank(message = "El nombre completo es requerido")
    String fullName,

    String renspa
) {}
