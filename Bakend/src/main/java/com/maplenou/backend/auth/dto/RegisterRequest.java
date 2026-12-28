package com.maplenou.backend.auth.dto;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import java.time.LocalDate;

// Compte acheteur par defaut. Le profil vendeur s'active ensuite via POST /api/sellers/apply,
// sur le meme compte. Un livreur independant peut en revanche choisir ce role des l'inscription
// (accountType="DELIVERY_AGENT") : seule cette valeur est acceptee ici, jamais "ADMIN" (voir
// AuthService.register - l'enum Role existe cote serveur mais ce champ n'autorise qu'un sous-
// ensemble volontairement restreint, verifie explicitement, independamment de ce que l'enum
// accepterait par ailleurs).
//
// Mise a jour du 1er decembre 2026 : date de naissance obligatoire (age minimum 18 ans, verifie dans
// AuthService.register) et acceptation des CGU/CGV (et du contrat agent pour un livreur), journalisee.
public record RegisterRequest(
        @NotBlank @Size(min = 2, max = 100) String fullName,

        @NotBlank
        @Pattern(regexp = "^\\+?[0-9]{8,15}$", message = "Numéro de téléphone invalide")
        String phoneNumber,

        @NotBlank
        @Size(min = 8, max = 72)
        @Pattern(
                regexp = "^(?=.*[A-Z])(?=.*[0-9]).{8,}$",
                message = "Le mot de passe doit contenir au moins 8 caractères, une majuscule et un chiffre"
        )
        String password,

        // Optionnel. Seule valeur acceptee : "DELIVERY_AGENT". Toute autre valeur (y compris
        // "ADMIN") est rejetee par AuthService.register, quelle que soit l'enum Role cote serveur.
        String accountType,

        @NotNull(message = "La date de naissance est obligatoire")
        LocalDate birthDate,

        // Case "J'ai lu et j'accepte" cochee par l'utilisateur
        @NotNull(message = "Vous devez accepter les conditions d'utilisation")
        Boolean termsAccepted,

        // Adresse email : l'application la demande (obligatoire cote ecran) car c'est par elle que l'utilisateur
        // recupere son mot de passe (code envoye par email). Optionnelle cote API pour les anciens clients.
        @Email(message = "Adresse email invalide")
        @Size(max = 255)
        String email
) {
    /** Raccourci pour les tests et appels internes : adulte, conditions acceptées, sans email. */
    public RegisterRequest(String fullName, String phoneNumber, String password, String accountType) {
        this(fullName, phoneNumber, password, accountType, LocalDate.of(1990, 1, 1), true, null);
    }

    /** Appels existants sans email. */
    public RegisterRequest(String fullName, String phoneNumber, String password, String accountType,
                           LocalDate birthDate, Boolean termsAccepted) {
        this(fullName, phoneNumber, password, accountType, birthDate, termsAccepted, null);
    }
}
