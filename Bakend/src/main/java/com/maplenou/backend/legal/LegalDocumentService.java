package com.maplenou.backend.legal;

import com.maplenou.backend.common.Sha256Utils;
import com.maplenou.backend.common.exception.ApiException;
import com.maplenou.backend.legal.dto.LegalDtos.*;
import lombok.RequiredArgsConstructor;
import org.springframework.core.io.ClassPathResource;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;

/** Consultation des documents légaux et journal d'acceptation (date, heure, compte, version). */
@Service
@RequiredArgsConstructor
public class LegalDocumentService {

    private final LegalAcceptanceRepository acceptanceRepository;

    public List<LegalDocumentSummary> list() {
        return Arrays.stream(LegalDocumentType.values())
                .map(t -> new LegalDocumentSummary(t, t.title(), t.version(), t.requiresAcceptance()))
                .toList();
    }

    public LegalDocumentResponse get(LegalDocumentType type) {
        try (var in = new ClassPathResource("legal/" + type.resource() + ".md").getInputStream()) {
            return new LegalDocumentResponse(type, type.title(), type.version(),
                    new String(in.readAllBytes(), StandardCharsets.UTF_8));
        } catch (IOException e) {
            throw new ApiException(HttpStatus.NOT_FOUND, "Document indisponible");
        }
    }

    /** Enregistre l'acceptation de la version EN VIGUEUR du document (idempotent : une seule ligne par version). */
    @Transactional
    public void recordAcceptance(UUID userId, LegalDocumentType type, String ip) {
        if (acceptanceRepository.existsByUserIdAndDocumentTypeAndDocumentVersion(userId, type, type.version())) {
            return;
        }
        acceptanceRepository.save(LegalAcceptance.builder()
                .userId(userId).documentType(type).documentVersion(type.version())
                .ipHash(ip == null ? null : Sha256Utils.hex(ip)).build());
    }

    /** Acceptation explicite depuis l'application : la version doit être celle en vigueur. */
    @Transactional
    public AcceptanceResponse accept(UUID userId, AcceptDocumentRequest request, String ip) {
        LegalDocumentType type = request.documentType();
        if (!type.version().equals(request.version())) {
            throw new ApiException(HttpStatus.CONFLICT,
                    "Une nouvelle version du document est en vigueur (" + type.version() + "). Relisez-la avant d'accepter.");
        }
        recordAcceptance(userId, type, ip);
        return new AcceptanceResponse(type, type.title(), type.version(), Instant.now(), true);
    }

    @Transactional(readOnly = true)
    public List<AcceptanceResponse> mine(UUID userId) {
        return acceptanceRepository.findByUserIdOrderByAcceptedAtDesc(userId).stream()
                .map(a -> new AcceptanceResponse(a.getDocumentType(), a.getDocumentType().title(), a.getDocumentVersion(),
                        a.getAcceptedAt(), a.getDocumentType().version().equals(a.getDocumentVersion())))
                .toList();
    }
}
