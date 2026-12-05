package com.maplenou.backend.seller.dto;

import com.maplenou.backend.seller.SellerFeeCategory;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

public record ApplySellerRequest(
        @NotBlank @Size(min = 2, max = 100) String shopName,
        /** Optionnel — défaut STANDARD si absent (anciens clients mobiles pas encore mis à jour). */
        SellerFeeCategory feeCategory,
        /** Bouton « Accepter et commencer à vendre » : acceptation du Contrat vendeur (obligatoire). */
        @NotNull(message = "Vous devez accepter le contrat vendeur") Boolean contractAccepted
) {
    /** Raccourci pour les tests et appels internes : contrat accepté. */
    public ApplySellerRequest(String shopName, SellerFeeCategory feeCategory) {
        this(shopName, feeCategory, true);
    }
}
