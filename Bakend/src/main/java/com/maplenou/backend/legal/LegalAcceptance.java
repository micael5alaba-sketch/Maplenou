package com.maplenou.backend.legal;

import jakarta.persistence.*;
import lombok.*;

import java.time.Instant;
import java.util.UUID;

/** Une acceptation d'un document par un compte (date, heure, version) : preuve, jamais modifiée ni supprimée. */
@Entity
@Table(name = "legal_acceptances")
@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class LegalAcceptance {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(name = "user_id", nullable = false, updatable = false)
    private UUID userId;

    @Enumerated(EnumType.STRING)
    @Column(name = "document_type", nullable = false, length = 40, updatable = false)
    private LegalDocumentType documentType;

    @Column(name = "document_version", nullable = false, length = 20, updatable = false)
    private String documentVersion;

    @Column(name = "accepted_at", nullable = false, updatable = false)
    private Instant acceptedAt;

    @Column(name = "ip_hash", length = 64, updatable = false)
    private String ipHash;

    @PrePersist
    void onCreate() {
        if (acceptedAt == null) acceptedAt = Instant.now();
    }
}
