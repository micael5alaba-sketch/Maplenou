package com.maplenou.backend.refund;

public enum OrderRefundStatus {
    /** Validé par Maplenou, à effectuer (délai cible : 7 jours). */
    PENDING,
    /** Argent rendu à l'acheteur. */
    PAID
}
