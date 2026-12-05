package com.maplenou.backend.order.dto;

import com.maplenou.backend.order.SubOrder;
import com.maplenou.backend.order.SubOrderStatus;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

public record SubOrderResponse(
        UUID id,
        UUID orderId,
        String orderNumber,
        UUID shopId,
        String shopName,
        String buyerName,
        SubOrderStatus status,
        BigDecimal subtotal,
        BigDecimal commissionRate,
        BigDecimal commissionAmount,
        BigDecimal netAmount,
        BigDecimal deliveryFee,
        BigDecimal deliveryDistanceKm,
        List<SubOrderItemResponse> items,
        Instant createdAt,
        Instant updatedAt,
        com.maplenou.backend.seller.SellerFeeCategory feeCategory,  // categorie du vendeur a la commande (null = ancien modele)
        Instant acceptanceDeadline,   // limite d'acceptation par le vendeur (6 h apres le paiement)
        Instant acceptedAt,
        Instant preparationDeadline,  // limite de preparation (24 h apres l'acceptation)
        String decisionReason         // motif du refus / de l'annulation
) {
    public static SubOrderResponse from(SubOrder so) {
        return new SubOrderResponse(
                so.getId(),
                so.getOrder().getId(),
                so.getOrder().getOrderNumber(),
                so.getShop().getId(),
                so.getShop().getName(),
                so.getOrder().getBuyer().getFullName(),
                so.getStatus(),
                so.getSubtotal(),
                so.getCommissionRate(),
                so.getCommissionAmount(),
                so.getNetAmount(),
                so.getDeliveryFee(),
                so.getDeliveryDistanceKm(),
                so.getItems().stream().map(SubOrderItemResponse::from).toList(),
                so.getCreatedAt(),
                so.getUpdatedAt(),
                so.getFeeCategory(),
                so.getAcceptanceDeadline(),
                so.getAcceptedAt(),
                so.getPreparationDeadline(),
                so.getDecisionReason()
        );
    }
}
