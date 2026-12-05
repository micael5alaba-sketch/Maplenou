-- Retours (Electronique defectueux) et reclamations (toutes categories), delai de 3 jours
ALTER TABLE return_requests
    ADD COLUMN kind                 VARCHAR(10)  NOT NULL DEFAULT 'CLAIM',
    ADD COLUMN claim_type           VARCHAR(30)  NOT NULL DEFAULT 'NOT_AS_DESCRIBED',
    ADD COLUMN photo_urls           TEXT,
    ADD COLUMN return_fee_payer     VARCHAR(20),
    ADD COLUMN seller_contested_at  TIMESTAMPTZ,
    ADD COLUMN seller_contest_note  TEXT,
    ADD COLUMN contest_closed_at    TIMESTAMPTZ,
    ADD COLUMN contest_final_note   TEXT;

-- Signalement d'annonces (produits interdits) et blocage par la moderation
CREATE TABLE product_reports (
    id            UUID         PRIMARY KEY DEFAULT gen_random_uuid(),
    product_id    UUID         NOT NULL REFERENCES products(id),
    reporter_id   UUID         NOT NULL REFERENCES users(id),
    reason        VARCHAR(40)  NOT NULL,
    details       TEXT,
    status        VARCHAR(20)  NOT NULL DEFAULT 'OPEN',
    handled_by    UUID         REFERENCES users(id),
    handled_at    TIMESTAMPTZ,
    handler_note  TEXT,
    created_at    TIMESTAMPTZ  NOT NULL DEFAULT NOW(),
    CONSTRAINT uq_product_report_once UNIQUE (product_id, reporter_id)
);
CREATE INDEX idx_product_reports_status ON product_reports (status, created_at);

ALTER TABLE products ADD COLUMN blocked_by_moderation BOOLEAN NOT NULL DEFAULT FALSE;
