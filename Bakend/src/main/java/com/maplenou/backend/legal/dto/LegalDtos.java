package com.maplenou.backend.legal.dto;

import com.maplenou.backend.legal.LegalDocumentType;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

import java.time.Instant;

public final class LegalDtos {

    private LegalDtos() {
    }

    public record LegalDocumentSummary(LegalDocumentType type, String title, String version, boolean requiresAcceptance) {
    }

    public record LegalDocumentResponse(LegalDocumentType type, String title, String version, String content) {
    }

    public record AcceptDocumentRequest(@NotNull LegalDocumentType documentType, @NotBlank String version) {
    }

    public record AcceptanceResponse(LegalDocumentType documentType, String title, String version, Instant acceptedAt,
                                     boolean currentVersion) {
    }
}
