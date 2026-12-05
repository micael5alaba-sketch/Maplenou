package com.maplenou.backend.order.dto;

import com.maplenou.backend.order.SubOrder;
import com.maplenou.backend.order.SubOrderStatus;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

public record SubOrderSummary(
        UUID id,
        UUID shopId,
        String shopName,
        SubOrderStatus status,
        BigDecimal subtotal,
        BigDecimal commissionAmount,
        BigDecimal netAmount,
        BigDecimal deliveryFee,
        BigDecimal deliveryDistanceKm,
        // Detail des articles - necessaire pour que l'acheteur puisse voir/imprimer un vrai
        // recu (nom produit, variante, quantite, prix), pas seulement le sous-total.
        List<SubOrderItemResponse> items,
        Instant createdAt,
        Instant acceptanceDeadline,   // le vendeur a 6 h pour accepter ou refuser
        Instant preparationDeadline,  // puis 24 h pour preparer
        String decisionReason         // motif d'un refus / d'une annulation
) {
    public static SubOrderSummary from(SubOrder so) {
        return new SubOrderSummary(
                so.getId(),
                so.getShop().getId(),
                so.getShop().getName(),
                so.getStatus(),
                so.getSubtotal(),
                so.getCommissionAmount(),
                so.getNetAmount(),
                so.getDeliveryFee(),
                so.getDeliveryDistanceKm(),
                so.getItems().stream().map(SubOrderItemResponse::from).toList(),
                so.getCreatedAt(),
                so.getAcceptanceDeadline(),
                so.getPreparationDeadline(),
                so.getDecisionReason()
        );
    }
}
