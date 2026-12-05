-- Mise a jour du 1er decembre 2026 (commandes) : acceptation par le vendeur sous 6 h, annulations, remboursements.

-- Delais d'une sous-commande payee : le vendeur a 6 h pour accepter ou refuser, puis 24 h pour preparer.
ALTER TABLE sub_orders ADD COLUMN acceptance_deadline    TIMESTAMPTZ;
ALTER TABLE sub_orders ADD COLUMN accepted_at            TIMESTAMPTZ;
ALTER TABLE sub_orders ADD COLUMN preparation_deadline   TIMESTAMPTZ;
ALTER TABLE sub_orders ADD COLUMN decision_reason        TEXT;
ALTER TABLE sub_orders ADD COLUMN overdue_notified_at    TIMESTAMPTZ;

-- Sous-commandes en attente d'acceptation, pour la liste "delai depasse" de l'admin
CREATE INDEX idx_sub_orders_pending_deadline ON sub_orders (acceptance_deadline) WHERE status = 'PENDING';

-- Registre des remboursements dus aux acheteurs (le paiement mobile money est fait a la main puis marque "paye").
-- Une seule ligne par (sous-commande, motif) : impossible de rembourser deux fois la meme chose.
CREATE TABLE order_refunds (
    id            UUID          PRIMARY KEY DEFAULT gen_random_uuid(),
    order_id      UUID          NOT NULL REFERENCES orders(id),
    sub_order_id  UUID          REFERENCES sub_orders(id),
    buyer_id      UUID          NOT NULL REFERENCES users(id),
    amount        NUMERIC(12,2) NOT NULL CHECK (amount >= 0),
    reason_code   VARCHAR(40)   NOT NULL,
    reason_text   TEXT,
    status        VARCHAR(20)   NOT NULL DEFAULT 'PENDING',
    created_at    TIMESTAMPTZ   NOT NULL DEFAULT NOW(),
    due_at        TIMESTAMPTZ   NOT NULL,           -- 7 jours apres la validation par Maplenou
    paid_at       TIMESTAMPTZ,
    paid_by       UUID          REFERENCES users(id),
    payment_note  TEXT
);
CREATE UNIQUE INDEX uq_order_refunds_sub_reason ON order_refunds (sub_order_id, reason_code) WHERE sub_order_id IS NOT NULL;
CREATE INDEX idx_order_refunds_status_due ON order_refunds (status, due_at);

-- Demandes d'annulation apres acceptation du vendeur : examinees par l'admin selon l'etat de preparation.
CREATE TABLE cancellation_requests (
    id            UUID          PRIMARY KEY DEFAULT gen_random_uuid(),
    order_id      UUID          NOT NULL REFERENCES orders(id),
    sub_order_id  UUID          NOT NULL REFERENCES sub_orders(id),
    buyer_id      UUID          NOT NULL REFERENCES users(id),
    reason        TEXT          NOT NULL,
    status        VARCHAR(20)   NOT NULL DEFAULT 'PENDING',
    decided_by    UUID          REFERENCES users(id),
    decided_at    TIMESTAMPTZ,
    decision_note TEXT,
    created_at    TIMESTAMPTZ   NOT NULL DEFAULT NOW()
);
-- Une seule demande en attente par sous-commande
CREATE UNIQUE INDEX uq_cancellation_pending ON cancellation_requests (sub_order_id) WHERE status = 'PENDING';
