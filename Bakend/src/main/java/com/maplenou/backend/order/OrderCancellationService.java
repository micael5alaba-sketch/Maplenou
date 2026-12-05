package com.maplenou.backend.order;

import com.maplenou.backend.audit.AuditAction;
import com.maplenou.backend.audit.AuditService;
import com.maplenou.backend.catalog.ProductVariantRepository;
import com.maplenou.backend.common.exception.ApiException;
import com.maplenou.backend.delivery.Delivery;
import com.maplenou.backend.delivery.DeliveryRepository;
import com.maplenou.backend.delivery.DeliveryStatus;
import com.maplenou.backend.notification.NotificationService;
import com.maplenou.backend.refund.RefundReason;
import com.maplenou.backend.refund.RefundService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.EnumSet;
import java.util.Set;
import java.util.UUID;

/**
 * Annulation d'une sous-commande déjà PAYÉE (refus du vendeur, annulation par l'acheteur ou l'admin) : un seul
 * endroit pour que les effets soient toujours les mêmes — statut, stock remis en vente, commissions partenaire
 * annulées, remboursement créé (une seule fois), acheteur prévenu, trace d'audit.
 */
@Service
@RequiredArgsConstructor
public class OrderCancellationService {

    /** Une sous-commande n'est annulable que tant que le colis n'est pas parti avec l'agent. */
    private static final Set<SubOrderStatus> CANCELLABLE =
            EnumSet.of(SubOrderStatus.PENDING, SubOrderStatus.PREPARING, SubOrderStatus.READY_FOR_PICKUP);

    private final SubOrderRepository subOrderRepository;
    private final OrderRepository orderRepository;
    private final ProductVariantRepository variantRepository;
    private final DeliveryRepository deliveryRepository;
    private final RefundService refundService;
    private final NotificationService notificationService;
    private final AuditService auditService;
    private final com.maplenou.backend.reseller.ResellerAttributionService resellerAttributionService;

    public static boolean isCancellable(SubOrderStatus status) {
        return CANCELLABLE.contains(status);
    }

    @Transactional
    public void cancelPaidSubOrder(SubOrder so, RefundReason reason, String reasonText, UUID actorId, String ip) {
        Order order = so.getOrder();
        if (order.getStatus() != OrderStatus.PAID) {
            throw new ApiException(HttpStatus.CONFLICT, "Cette commande n'est pas payée (statut : " + order.getStatus() + ")");
        }
        if (!isCancellable(so.getStatus())) {
            throw new ApiException(HttpStatus.CONFLICT,
                    "Cette commande ne peut plus être annulée (statut : " + so.getStatus() + ")");
        }

        so.setStatus(SubOrderStatus.CANCELLED);
        so.setDecisionReason(reasonText);
        subOrderRepository.save(so);

        // Le stock a été décrémenté au paiement : on le remet en vente
        for (SubOrderItem item : so.getItems()) {
            if (item.getProductVariant() != null) {
                variantRepository.incrementStock(item.getProductVariant().getId(), item.getQuantity());
            }
        }
        // Livraison déjà créée mais pas encore partie : on la clôt pour libérer l'agent
        deliveryRepository.findBySubOrderId(so.getId()).ifPresent((Delivery d) -> {
            if (d.getStatus() == DeliveryStatus.PENDING || d.getStatus() == DeliveryStatus.ASSIGNED) {
                d.setStatus(DeliveryStatus.FAILED);
                deliveryRepository.save(d);
            }
        });
        resellerAttributionService.onSubOrderCancelled(so);

        boolean created = refundService.createForSubOrder(so, reason, reasonText);

        if (order.getSubOrders().stream().allMatch(s -> s.getStatus() == SubOrderStatus.CANCELLED)) {
            order.setStatus(OrderStatus.CANCELLED);
            orderRepository.save(order);
        }

        notificationService.orderCancelled(order.getBuyer().getId(), order.getId(),
                "Vous serez remboursé sous 7 jours." + (reasonText == null || reasonText.isBlank() ? "" : " Motif : " + reasonText));
        auditService.log(actorId, reason == RefundReason.SELLER_REJECTED
                        ? AuditAction.SUBORDER_REJECTED_BY_SELLER : AuditAction.SUBORDER_CANCELLED_REFUNDED,
                "SUB_ORDER", so.getId(),
                "Annulée (" + reason + ")" + (created ? ", remboursement créé" : ", remboursement déjà existant"), ip);
    }
}
