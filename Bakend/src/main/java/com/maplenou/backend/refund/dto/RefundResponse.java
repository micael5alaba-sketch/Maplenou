package com.maplenou.backend.refund.dto;

import com.maplenou.backend.refund.OrderRefundStatus;
import com.maplenou.backend.refund.RefundReason;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

public record RefundResponse(
        UUID id,
        UUID orderId,
        String orderNumber,
        UUID subOrderId,
        String buyerName,
        String buyerPhone,
        BigDecimal amount,
        RefundReason reason,
        String reasonText,
        OrderRefundStatus status,
        Instant createdAt,
        Instant dueAt,
        boolean overdue,
        Instant paidAt,
        String paymentNote
) {
}
