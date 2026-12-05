package com.maplenou.backend.order;

import com.maplenou.backend.audit.AuditAction;
import com.maplenou.backend.audit.AuditService;
import com.maplenou.backend.common.exception.ApiException;
import com.maplenou.backend.notification.NotificationService;
import com.maplenou.backend.order.dto.CancellationDtos.*;
import com.maplenou.backend.refund.RefundReason;
import com.maplenou.backend.user.User;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * Demandes d'annulation après l'acceptation du vendeur. Avant l'acceptation l'annulation est libre
 * ({@link OrderService#cancelMyOrder}) ; ensuite l'admin examine la demande selon l'état de préparation.
 */
@Service
@RequiredArgsConstructor
public class CancellationRequestService {

    private final CancellationRequestRepository requestRepository;
    private final SubOrderRepository subOrderRepository;
    private final OrderCancellationService cancellationService;
    private final NotificationService notificationService;
    private final AuditService auditService;

    @Transactional
    public CancellationRequestResponse create(User buyer, CreateCancellationRequest request) {
        SubOrder so = subOrderRepository.findByIdWithDetails(request.subOrderId())
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "Commande introuvable"));
        if (!so.getOrder().getBuyer().getId().equals(buyer.getId())) {
            throw new ApiException(HttpStatus.FORBIDDEN, "Accès refusé");
        }
        if (so.getOrder().getStatus() != OrderStatus.PAID) {
            throw new ApiException(HttpStatus.CONFLICT, "Cette commande n'est pas payée");
        }
        if (so.getStatus() == SubOrderStatus.PENDING) {
            throw new ApiException(HttpStatus.CONFLICT,
                    "Le vendeur n'a pas encore accepté la commande : vous pouvez l'annuler directement.");
        }
        if (so.getStatus() != SubOrderStatus.PREPARING && so.getStatus() != SubOrderStatus.READY_FOR_PICKUP) {
            throw new ApiException(HttpStatus.CONFLICT,
                    "La commande est déjà en livraison ou terminée : faites plutôt une réclamation après réception.");
        }
        if (requestRepository.existsBySubOrderIdAndStatus(so.getId(), CancellationRequest.Status.PENDING)) {
            throw new ApiException(HttpStatus.CONFLICT, "Une demande d'annulation est déjà en cours pour cette commande");
        }
        CancellationRequest saved = requestRepository.save(CancellationRequest.builder()
                .orderId(so.getOrder().getId()).subOrderId(so.getId()).buyerId(buyer.getId())
                .reason(request.reason().trim()).build());
        return toResponse(saved, so);
    }

    @Transactional(readOnly = true)
    public List<CancellationRequestResponse> mine(User buyer) {
        return requestRepository.findByBuyerIdOrderByCreatedAtDesc(buyer.getId()).stream()
                .map(r -> toResponse(r, subOrderRepository.findByIdWithDetails(r.getSubOrderId()).orElse(null))).toList();
    }

    @Transactional(readOnly = true)
    public Page<CancellationRequestResponse> list(CancellationRequest.Status status, Pageable pageable) {
        Page<CancellationRequest> page = status == null
                ? requestRepository.findAllByOrderByCreatedAtDesc(pageable)
                : requestRepository.findByStatusOrderByCreatedAtAsc(status, pageable);
        return page.map(r -> toResponse(r, subOrderRepository.findByIdWithDetails(r.getSubOrderId()).orElse(null)));
    }

    /** Décision de l'admin : acceptée = annulation + remboursement ; refusée = la commande continue. */
    @Transactional
    public CancellationRequestResponse decide(UUID requestId, DecideCancellationRequest decision, UUID actorId, String ip) {
        CancellationRequest req = requestRepository.findById(requestId)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "Demande introuvable"));
        if (req.getStatus() != CancellationRequest.Status.PENDING) {
            throw new ApiException(HttpStatus.CONFLICT, "Cette demande a déjà été traitée");
        }
        SubOrder so = subOrderRepository.findByIdWithDetails(req.getSubOrderId()).orElseThrow();

        if (Boolean.TRUE.equals(decision.approved())) {
            cancellationService.cancelPaidSubOrder(so, RefundReason.CANCELLATION_APPROVED,
                    "Annulation acceptée à votre demande", actorId, ip);
            req.setStatus(CancellationRequest.Status.APPROVED);
        } else {
            req.setStatus(CancellationRequest.Status.REJECTED);
            notificationService.resellerEvent(req.getBuyerId(), "Demande d'annulation refusée",
                    "Votre commande est déjà en préparation et continue."
                            + (decision.note() == null || decision.note().isBlank() ? "" : " Motif : " + decision.note()),
                    "CANCELLATION_REJECTED", req.getOrderId());
        }
        req.setDecidedBy(actorId);
        req.setDecidedAt(Instant.now());
        req.setDecisionNote(decision.note());
        requestRepository.save(req);
        auditService.log(actorId, AuditAction.CANCELLATION_REQUEST_DECIDED, "CANCELLATION_REQUEST", req.getId(),
                (Boolean.TRUE.equals(decision.approved()) ? "Acceptée" : "Refusée"), ip);
        return toResponse(req, so);
    }

    private CancellationRequestResponse toResponse(CancellationRequest r, SubOrder so) {
        return new CancellationRequestResponse(r.getId(), r.getOrderId(),
                so == null ? null : so.getOrder().getOrderNumber(), r.getSubOrderId(),
                so == null ? null : so.getShop().getName(), so == null ? null : so.getStatus(),
                so == null ? null : so.getOrder().getBuyer().getFullName(), r.getReason(), r.getStatus(),
                r.getDecisionNote(), r.getCreatedAt(), r.getDecidedAt());
    }
}
