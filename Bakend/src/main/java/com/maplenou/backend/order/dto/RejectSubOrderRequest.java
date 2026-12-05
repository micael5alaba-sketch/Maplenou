package com.maplenou.backend.order.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** Refus d'une commande par le vendeur : le motif est obligatoire (il est transmis à l'acheteur). */
public record RejectSubOrderRequest(
        @NotBlank(message = "Le motif du refus est obligatoire")
        @Size(max = 500)
        String reason
) {}
