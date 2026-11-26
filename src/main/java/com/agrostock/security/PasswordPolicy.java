package com.agrostock.security;

import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

import java.nio.charset.StandardCharsets;
import java.util.Set;

/**
 * Política de contraseñas para registro y alta de usuarios.
 */
public final class PasswordPolicy {

    private static final int MIN_LENGTH = 8;
    private static final int MAX_BYTES = 72; // Límite de entrada de BCrypt
    private static final Set<String> COMMON_PASSWORDS = Set.of(
        "password", "password123", "12345678", "123456789", "1234567890",
        "qwerty123", "admin123", "agrostock", "agrostock123", "letmein123"
    );

    private PasswordPolicy() {}

    public static void validate(String password, String email) {
        if (password == null || password.length() < MIN_LENGTH) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                "La contraseña debe tener al menos " + MIN_LENGTH + " caracteres.");
        }
        if (password.getBytes(StandardCharsets.UTF_8).length > MAX_BYTES) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                "La contraseña no puede superar los " + MAX_BYTES + " bytes.");
        }
        String lower = password.toLowerCase();
        if (COMMON_PASSWORDS.contains(lower)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                "La contraseña elegida es demasiado común. Elige una más segura.");
        }
        if (email != null && email.contains("@")) {
            String localPart = email.substring(0, email.indexOf('@')).trim().toLowerCase();
            if (localPart.length() >= 4 && lower.contains(localPart)) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "La contraseña no debe contener tu dirección de correo.");
            }
        }
    }
}
