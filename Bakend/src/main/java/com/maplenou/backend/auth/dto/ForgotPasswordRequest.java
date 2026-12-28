package com.maplenou.backend.auth.dto;

import com.fasterxml.jackson.annotation.JsonIgnore;
import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.Email;

/**
 * Récupération du mot de passe : l'utilisateur saisit son adresse email (celle de son compte) et reçoit le code par
 * email. Le numéro de téléphone reste accepté pour les anciens clients.
 */
public record ForgotPasswordRequest(
        String phoneNumber,
        @Email String email
) {
    public ForgotPasswordRequest(String phoneNumber) {
        this(phoneNumber, null);
    }

    @JsonIgnore
    @AssertTrue(message = "Saisissez votre adresse email")
    public boolean isIdentified() {
        return (email != null && !email.isBlank()) || (phoneNumber != null && !phoneNumber.isBlank());
    }
}
