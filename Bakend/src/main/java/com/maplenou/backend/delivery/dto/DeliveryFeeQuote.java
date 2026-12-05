package com.maplenou.backend.delivery.dto;

import java.math.BigDecimal;
import java.time.Instant;

public record DeliveryFeeQuote(
        BigDecimal fee,
        BigDecimal distanceKm,
        /** Le devis est affiché comme valable jusqu'à cette heure ; au paiement, le prix est de toute façon recalculé. */
        Instant validUntil
) {
    public DeliveryFeeQuote(BigDecimal fee, BigDecimal distanceKm) {
        this(fee, distanceKm, null);
    }
}
