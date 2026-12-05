package com.maplenou.backend.legal;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.UUID;

public interface LegalAcceptanceRepository extends JpaRepository<LegalAcceptance, UUID> {

    boolean existsByUserIdAndDocumentTypeAndDocumentVersion(UUID userId, LegalDocumentType type, String version);

    List<LegalAcceptance> findByUserIdOrderByAcceptedAtDesc(UUID userId);
}
