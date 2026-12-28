package com.maplenou.backend.fees;

import jakarta.persistence.*;
import lombok.*;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

/**
 * Taux de commission et frais de service, VERSIONNÉS : une modification ajoute une ligne, l'ancienne reste lisible.
 * Les commandes déjà créées gardent ce qui leur a été appliqué (taux sur la sous-commande, frais sur la commande).
 */
@Entity
@Table(name = "fee_settings")
@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class FeeSettings {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(nullable = false, unique = true)
    private int version;

    /** Commission unique, incluse dans le prix affiché (0.0500 = 5 %). */
    @Column(name = "commission_rate", nullable = false, precision = 5, scale = 4)
    private BigDecimal commissionRate;

    /** Frais de service par commande payée, à la charge de l'acheteur (150 FCFA). */
    @Column(name = "service_fee", nullable = false, precision = 12, scale = 2)
    private BigDecimal serviceFee;

    @Column(name = "change_reason", nullable = false, columnDefinition = "TEXT")
    private String changeReason;

    @Column(name = "created_by")
    private UUID createdBy;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @PrePersist
    void onCreate() {
        if (createdAt == null) createdAt = Instant.now();
    }
}
