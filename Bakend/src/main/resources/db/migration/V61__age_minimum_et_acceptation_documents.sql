-- Mise a jour de l'application du 1er decembre 2026 : age minimum 18 ans et journal d'acceptation des documents.

-- Date de naissance : demandee a l'inscription (les comptes existants n'en ont pas).
ALTER TABLE users ADD COLUMN birth_date DATE;

-- Journal d'acceptation : une ligne par acceptation (date, heure, compte, document, version).
-- Jamais de suppression ni de ON DELETE CASCADE : c'est une preuve (voir CLAUDE.md, RGPD).
CREATE TABLE legal_acceptances (
    id               UUID         PRIMARY KEY DEFAULT gen_random_uuid(),
    user_id          UUID         NOT NULL REFERENCES users(id),
    document_type    VARCHAR(40)  NOT NULL,
    document_version VARCHAR(20)  NOT NULL,
    accepted_at      TIMESTAMPTZ  NOT NULL DEFAULT NOW(),
    ip_hash          VARCHAR(64)
);
CREATE INDEX idx_legal_acceptances_user ON legal_acceptances (user_id, document_type, accepted_at DESC);
