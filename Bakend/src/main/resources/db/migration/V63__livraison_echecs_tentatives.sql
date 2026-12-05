-- Echecs de livraison : cause, nombre de tentatives, arrivee chez l'acheteur (attente de 15 min)
ALTER TABLE deliveries
    ADD COLUMN attempt_count   INT NOT NULL DEFAULT 0,
    ADD COLUMN arrived_at      TIMESTAMP,
    ADD COLUMN failure_reason  VARCHAR(30),
    ADD COLUMN failed_at       TIMESTAMP;
