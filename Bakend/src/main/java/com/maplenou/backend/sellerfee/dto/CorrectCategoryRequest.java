package com.maplenou.backend.sellerfee.dto;

import com.maplenou.backend.seller.SellerFeeCategory;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.util.UUID;

/** Correction de la catégorie d'un vendeur par l'administrateur (mise à jour des frais V2). */
public record CorrectCategoryRequest(
        @NotNull UUID sellerProfileId,
        @NotNull SellerFeeCategory category,
        @NotBlank @Size(max = 500) String notes
) {
}
