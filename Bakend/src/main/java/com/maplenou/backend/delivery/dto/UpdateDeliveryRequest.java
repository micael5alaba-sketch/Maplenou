package com.maplenou.backend.delivery.dto;

import com.maplenou.backend.delivery.DeliveryFailureReason;
import com.maplenou.backend.delivery.DeliveryStatus;
import com.maplenou.backend.delivery.ProofType;
import jakarta.validation.constraints.NotNull;

public record UpdateDeliveryRequest(
        @NotNull(message = "Le statut est obligatoire")
        DeliveryStatus status,

        /** Obligatoire si status = DELIVERED */
        ProofType proofType,

        /** URL Cloudinary de la photo ou signature (obligatoire si status = DELIVERED) */
        String proofUrl,

        String notes,

        /** Obligatoire si status = FAILED */
        DeliveryFailureReason failureReason
) {
    public UpdateDeliveryRequest(DeliveryStatus status, ProofType proofType, String proofUrl, String notes) {
        this(status, proofType, proofUrl, notes, null);
    }
}
