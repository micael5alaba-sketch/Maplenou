package com.maplenou.backend.returns.dto;

import com.maplenou.backend.returns.ClaimType;
import com.maplenou.backend.returns.ProductCondition;
import com.maplenou.backend.returns.ReturnKind;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.util.List;
import java.util.UUID;

public record CreateReturnRequest(
        @NotNull(message = "L'identifiant de la sous-commande est obligatoire")
        UUID subOrderId,

        @NotBlank(message = "La raison du retour est obligatoire")
        @Size(min = 10, max = 1000, message = "La raison doit contenir entre 10 et 1000 caractères")
        String reason,

        @NotNull(message = "L'état du produit est obligatoire")
        ProductCondition productCondition,

        /** RETURN (Électronique défectueux) ou CLAIM (par défaut). */
        ReturnKind kind,

        ClaimType claimType,

        /** Photos du problème (obligatoires depuis l'application, 1 à 6). */
        @Size(max = 6, message = "6 photos au maximum")
        List<String> photoUrls
) {
    public CreateReturnRequest(UUID subOrderId, String reason, ProductCondition productCondition) {
        this(subOrderId, reason, productCondition, null, null, null);
    }
}
