package com.maplenou.backend.auth.dto;

import com.fasterxml.jackson.annotation.JsonIgnore;
import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

public record ResetPasswordRequest(
        String phoneNumber,

        @Email String email,

        @NotBlank(message = "Le code est obligatoire")
        @Pattern(regexp = "^[0-9]{6}$", message = "Le code doit contenir 6 chiffres")
        String code,

        @NotBlank
        @Size(min = 8, max = 72)
        @Pattern(
                regexp = "^(?=.*[A-Z])(?=.*[0-9]).{8,}$",
                message = "Le mot de passe doit contenir au moins 8 caractères, une majuscule et un chiffre"
        )
        String newPassword
) {
    /** Ancien format (numéro de téléphone). */
    public ResetPasswordRequest(String phoneNumber, String code, String newPassword) {
        this(phoneNumber, null, code, newPassword);
    }

    @JsonIgnore
    @AssertTrue(message = "Saisissez votre adresse email")
    public boolean isIdentified() {
        return (email != null && !email.isBlank()) || (phoneNumber != null && !phoneNumber.isBlank());
    }
}
