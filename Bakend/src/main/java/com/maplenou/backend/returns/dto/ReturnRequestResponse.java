package com.maplenou.backend.returns.dto;

import com.maplenou.backend.returns.ClaimType;
import com.maplenou.backend.returns.ProductCondition;
import com.maplenou.backend.returns.RefundStatus;
import com.maplenou.backend.returns.ReturnDecision;
import com.maplenou.backend.returns.ReturnFeePayer;
import com.maplenou.backend.returns.ReturnKind;
import com.maplenou.backend.returns.ReturnRequest;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

public record ReturnRequestResponse(
        UUID id,
        UUID subOrderId,
        UUID shopId,
        String shopName,
        UUID buyerId,
        String buyerName,
        Instant deliveryDate,
        Instant returnDeadline,
        String reason,
        ProductCondition productCondition,
        ReturnDecision decision,
        Instant decidedAt,
        String decidedByName,
        String adminNotes,
        RefundStatus refundStatus,
        Instant createdAt,
        ReturnKind kind,
        ClaimType claimType,
        List<String> photoUrls,
        ReturnFeePayer returnFeePayer,
        /** Fin du délai de 48 h dont dispose le vendeur pour contester une décision. */
        Instant contestDeadline,
        Instant sellerContestedAt,
        String sellerContestNote,
        Instant contestClosedAt,
        String contestFinalNote
) {
    public static ReturnRequestResponse from(ReturnRequest r) {
        return new ReturnRequestResponse(
                r.getId(),
                r.getSubOrder().getId(),
                r.getSubOrder().getShop().getId(),
                r.getSubOrder().getShop().getName(),
                r.getBuyer().getId(),
                r.getBuyer().getFullName(),
                r.getDeliveryDate(),
                r.getReturnDeadline(),
                r.getReason(),
                r.getProductCondition(),
                r.getDecision(),
                r.getDecidedAt(),
                r.getDecidedBy() != null ? r.getDecidedBy().getFullName() : null,
                r.getAdminNotes(),
                r.getRefundStatus(),
                r.getCreatedAt(),
                r.getKind(),
                r.getClaimType(),
                r.getPhotoUrls() == null || r.getPhotoUrls().isBlank() ? List.of() : List.of(r.getPhotoUrls().split("\n")),
                r.getReturnFeePayer(),
                r.getDecidedAt() == null ? null : r.getDecidedAt().plus(java.time.Duration.ofHours(48)),
                r.getSellerContestedAt(),
                r.getSellerContestNote(),
                r.getContestClosedAt(),
                r.getContestFinalNote()
        );
    }
}
