package com.maplenou.backend.refund;

import com.maplenou.backend.audit.AuditAction;
import com.maplenou.backend.audit.AuditService;
import com.maplenou.backend.common.exception.ApiException;
import com.maplenou.backend.order.Order;
import com.maplenou.backend.order.OrderRepository;
import com.maplenou.backend.order.SubOrder;
import com.maplenou.backend.refund.dto.RefundResponse;
import com.maplenou.backend.user.User;
import com.maplenou.backend.user.UserRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Duration;
import java.time.Instant;
import java.util.UUID;

/** Registre des remboursements acheteurs : création idempotente et suivi du paiement. */
@Service
@RequiredArgsConstructor
public class RefundService {

    /** Délai cible : remboursement effectué sous 7 jours après la validation par Maplenou. */
    public static final Duration REFUND_DELAY = Duration.ofDays(7);

    private final OrderRefundRepository refundRepository;
    private final OrderRepository orderRepository;
    private final UserRepository userRepository;
    private final AuditService auditService;
    private final com.maplenou.backend.notification.NotificationService notificationService;

    /**
     * Montant réellement payé par l'acheteur pour cette sous-commande : produits (prix affichés) + livraison, moins la
     * part de la réduction promo répartie au prorata des montants de chaque sous-commande.
     */
    public BigDecimal paidAmountFor(SubOrder so) {
        Order order = so.getOrder();
        BigDecimal gross = so.getSubtotal().add(so.getDeliveryFee());
        BigDecimal orderGross = order.getSubOrders().stream()
                .map(s -> s.getSubtotal().add(s.getDeliveryFee()))
                .reduce(BigDecimal.ZERO, BigDecimal::add);
        BigDecimal discount = order.getDiscountAmount() == null ? BigDecimal.ZERO : order.getDiscountAmount();
        if (discount.signum() == 0 || orderGross.signum() == 0) {
            return gross.setScale(2, RoundingMode.HALF_UP);
        }
        BigDecimal share = discount.multiply(gross).divide(orderGross, 0, RoundingMode.HALF_UP);
        return gross.subtract(share).max(BigDecimal.ZERO).setScale(2, RoundingMode.HALF_UP);
    }

    /**
     * Frais de service remboursés avec ce remboursement (mise à jour des frais V2) : annulation avant acceptation, refus
     * du vendeur, produit indisponible, annulation décidée par l'admin. Ils sont payés une seule fois par commande, donc
     * remboursés une seule fois : avec le remboursement qui clôt TOUTE la commande (toutes les autres sous-commandes
     * sont déjà remboursées pour un de ces motifs). Un retour ou une réclamation ne rembourse jamais les frais de service.
     */
    private BigDecimal serviceFeeRefundedWith(SubOrder so) {
        Order order = so.getOrder();
        if (order.isServiceFeeRefunded() || order.getServiceFee() == null || order.getServiceFee().signum() == 0) {
            return BigDecimal.ZERO;
        }
        for (SubOrder other : order.getSubOrders()) {
            if (other.getId().equals(so.getId())) continue;
            boolean refunded = refundRepository.existsBySubOrderIdAndReasonCode(other.getId(), RefundReason.SELLER_REJECTED)
                    || refundRepository.existsBySubOrderIdAndReasonCode(other.getId(), RefundReason.BUYER_CANCELLED)
                    || refundRepository.existsBySubOrderIdAndReasonCode(other.getId(), RefundReason.CANCELLATION_APPROVED)
                    || refundRepository.existsBySubOrderIdAndReasonCode(other.getId(), RefundReason.ADMIN_CANCELLED);
            if (!refunded) return BigDecimal.ZERO;
        }
        order.setServiceFeeRefunded(true);
        orderRepository.save(order);
        return order.getServiceFee();
    }

    /**
     * Crée le remboursement d'une sous-commande payée. Idempotent : un second appel pour le même motif ne crée
     * rien (protection contre les doubles remboursements).
     *
     * @return true si un remboursement a été créé
     */
    @Transactional
    public boolean createForSubOrder(SubOrder so, RefundReason reason, String reasonText) {
        if (refundRepository.existsBySubOrderIdAndReasonCode(so.getId(), reason)) {
            return false;
        }
        Instant now = Instant.now();
        BigDecimal amount = paidAmountFor(so).add(serviceFeeRefundedWith(so));
        refundRepository.save(OrderRefund.builder()
                .orderId(so.getOrder().getId())
                .subOrderId(so.getId())
                .buyerId(so.getOrder().getBuyer().getId())
                .amount(amount)
                .reasonCode(reason)
                .reasonText(reasonText)
                .createdAt(now)
                .dueAt(now.plus(REFUND_DELAY))
                .build());
        return true;
    }

    /** Remboursement d'un retour/d'une réclamation accepté : prix des produits (promo déduite), sans la livraison. */
    @Transactional
    public boolean createForReturn(SubOrder so, String reasonText) {
        if (refundRepository.existsBySubOrderIdAndReasonCode(so.getId(), RefundReason.RETURN_APPROVED)) {
            return false;
        }
        Instant now = Instant.now();
        BigDecimal amount = paidAmountFor(so).subtract(so.getDeliveryFee()).max(BigDecimal.ZERO);
        refundRepository.save(OrderRefund.builder()
                .orderId(so.getOrder().getId())
                .subOrderId(so.getId())
                .buyerId(so.getOrder().getBuyer().getId())
                .amount(amount)
                .reasonCode(RefundReason.RETURN_APPROVED)
                .reasonText(reasonText)
                .createdAt(now)
                .dueAt(now.plus(REFUND_DELAY))
                .build());
        return true;
    }

    @Transactional(readOnly = true)
    public Page<RefundResponse> list(OrderRefundStatus status, Pageable pageable) {
        Page<OrderRefund> page = status == null
                ? refundRepository.findAllByOrderByCreatedAtDesc(pageable)
                : refundRepository.findByStatusOrderByDueAtAsc(status, pageable);
        return page.map(this::toResponse);
    }

    /** Marque le remboursement comme effectué (idempotent : un second appel ne change rien). */
    @Transactional
    public RefundResponse markPaid(UUID refundId, String note, UUID actorId, String ip) {
        OrderRefund refund = refundRepository.lockById(refundId)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "Remboursement introuvable"));
        if (refund.getStatus() == OrderRefundStatus.PAID) {
            return toResponse(refund);
        }
        refund.setStatus(OrderRefundStatus.PAID);
        refund.setPaidAt(Instant.now().truncatedTo(java.time.temporal.ChronoUnit.MILLIS));
        refund.setPaidBy(actorId);
        refund.setPaymentNote(note);
        refundRepository.save(refund);
        auditService.log(actorId, AuditAction.REFUND_PAID, "ORDER_REFUND", refund.getId(),
                "Remboursement de " + refund.getAmount() + " FCFA effectué", ip);
        orderRepository.findById(refund.getOrderId()).ifPresent(order -> notificationService.refundPaid(
                refund.getBuyerId(), order.getId(), order.getOrderNumber(), refund.getAmount()));
        return toResponse(refund);
    }

    private RefundResponse toResponse(OrderRefund r) {
        String orderNumber = orderRepository.findById(r.getOrderId()).map(Order::getOrderNumber).orElse(null);
        User buyer = userRepository.findById(r.getBuyerId()).orElse(null);
        boolean overdue = r.getStatus() == OrderRefundStatus.PENDING && r.getDueAt().isBefore(Instant.now());
        return new RefundResponse(r.getId(), r.getOrderId(), orderNumber, r.getSubOrderId(),
                buyer == null ? null : buyer.getFullName(), buyer == null ? null : buyer.getPhoneNumber(),
                r.getAmount(), r.getReasonCode(), r.getReasonText(), r.getStatus(), r.getCreatedAt(), r.getDueAt(),
                overdue, r.getPaidAt(), r.getPaymentNote());
    }
}
