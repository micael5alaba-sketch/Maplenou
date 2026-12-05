package com.maplenou.backend.moderation;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.time.Instant;
import java.util.UUID;

public final class ModerationDtos {

    private ModerationDtos() {
    }

    public record CreateReportRequest(
            @NotNull ReportReason reason,
            @Size(max = 1000) String details) {
    }

    /** Action de l'admin : DISMISS (signalement non fondé) ou REMOVE (retirer l'annonce, remise en ligne bloquée). */
    public record HandleReportRequest(
            @NotNull Action action,
            @Size(max = 1000) String note) {
        public enum Action { DISMISS, REMOVE }
    }

    public record ReportResponse(
            UUID id, UUID productId, String productName, String shopName,
            ReportReason reason, String details, ReportStatus status,
            String handlerNote, Instant createdAt, Instant handledAt) {
    }
}
