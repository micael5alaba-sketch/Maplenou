package com.maplenou.backend.order.dto;

import com.maplenou.backend.order.CancellationRequest;
import com.maplenou.backend.order.SubOrderStatus;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.time.Instant;
import java.util.UUID;

public final class CancellationDtos {

    private CancellationDtos() {
    }

    /** Formulaire de demande d'annulation (après l'acceptation du vendeur). */
    public record CreateCancellationRequest(
            @NotNull(message = "La commande est obligatoire") UUID subOrderId,
            @NotBlank(message = "Le motif est obligatoire") @Size(max = 1000) String reason
    ) {
    }

    public record DecideCancellationRequest(
            @NotNull(message = "La décision est obligatoire") Boolean approved,
            @Size(max = 1000) String note
    ) {
    }

    public record CancellationRequestResponse(
            UUID id,
            UUID orderId,
            String orderNumber,
            UUID subOrderId,
            String shopName,
            SubOrderStatus subOrderStatus,
            String buyerName,
            String reason,
            CancellationRequest.Status status,
            String decisionNote,
            Instant createdAt,
            Instant decidedAt
    ) {
    }
}
