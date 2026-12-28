package com.maplenou.backend.order;

import com.maplenou.backend.promo.PromoCode;
import com.maplenou.backend.user.User;
import jakarta.persistence.*;
import lombok.*;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

@Entity
@Table(name = "orders")
@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class Order {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    /** Référence courte affichée au client/vendeur (ex: "CMD-000482"), voir OrderService.onCreate. */
    @Column(name = "order_number", nullable = false, unique = true, length = 20)
    private String orderNumber;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "buyer_id", nullable = false)
    private User buyer;

    @Embedded
    private AddressSnapshot deliveryAddress;

    @Column(name = "total_amount", nullable = false, precision = 12, scale = 2)
    private BigDecimal totalAmount;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 30)
    @Builder.Default
    private OrderStatus status = OrderStatus.CREATED;

    @Column(name = "payment_reference", length = 255)
    private String paymentReference;

    /** Id de la transaction FedaPay associée — sert à retrouver la commande depuis le webhook. */
    @Column(name = "fedapay_transaction_id")
    private Long fedapayTransactionId;

    /**
     * Frais de service (150 FCFA par défaut, une seule fois par paiement), inclus dans {@link #totalAmount}. Figé à la
     * création : un changement de paramètre ne touche que les nouvelles commandes. Revient entièrement à Maplenou.
     */
    @Column(name = "service_fee", nullable = false, precision = 12, scale = 2)
    @Builder.Default
    private BigDecimal serviceFee = BigDecimal.ZERO;

    /** Vrai une fois les frais de service remboursés (annulation de toute la commande). */
    @Column(name = "service_fee_refunded", nullable = false)
    @Builder.Default
    private boolean serviceFeeRefunded = false;

    /** Code promo appliqué (null si aucun). */
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "promo_code_id")
    private PromoCode promoCode;

    /** Montant de la réduction (0 si pas de code promo). */
    @Column(name = "discount_amount", nullable = false, precision = 12, scale = 2)
    @Builder.Default
    private BigDecimal discountAmount = BigDecimal.ZERO;

    @OneToMany(mappedBy = "order", cascade = CascadeType.ALL, orphanRemoval = true)
    @Builder.Default
    private List<SubOrder> subOrders = new ArrayList<>();

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "updated_at")
    private Instant updatedAt;

    @PrePersist
    void onCreate() {
        this.createdAt = Instant.now();
        this.updatedAt = Instant.now();
    }

    @PreUpdate
    void onUpdate() {
        this.updatedAt = Instant.now();
    }
}
