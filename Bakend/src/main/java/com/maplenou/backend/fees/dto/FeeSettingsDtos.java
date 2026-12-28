package com.maplenou.backend.fees.dto;

import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;
import java.time.Instant;

public final class FeeSettingsDtos {

    private FeeSettingsDtos() {
    }

    public record FeeSettingsResponse(
            int version,
            /** Taux en fraction (0.05 = 5 %). */
            BigDecimal commissionRate,
            BigDecimal serviceFee,
            String changeReason,
            Instant createdAt) {
    }

    public record UpdateFeeSettingsRequest(
            @NotNull @DecimalMin("0.0") @DecimalMax("0.5") BigDecimal commissionRate,
            @NotNull @DecimalMin("0.0") @DecimalMax("10000") BigDecimal serviceFee,
            @NotBlank @Size(max = 500) String reason) {
    }

    /** Ce que voit l'acheteur avant de payer : montant des frais de service appliqués aux nouvelles commandes. */
    public record PublicFeesResponse(BigDecimal serviceFee) {
    }
}
