-- Mise a jour des frais V2 (26/12/2026, lancement de janvier 2027) :
--   * commission unique de 5 % pour tous les produits (les categories ne servent plus qu'aux frais mensuels) ;
--   * frais de service de 150 FCFA par commande (par paiement), a la charge de l'acheteur, entierement pour Maplenou.
-- Le taux et les frais de service sont modifiables par le Super Admin, VERSIONNES : une modification ajoute une ligne
-- et ne touche que les nouvelles commandes (chaque commande garde ce qui lui a ete applique).

CREATE TABLE fee_settings (
    id               UUID          PRIMARY KEY DEFAULT gen_random_uuid(),
    version          INT           NOT NULL UNIQUE,
    commission_rate  NUMERIC(5,4)  NOT NULL CHECK (commission_rate >= 0 AND commission_rate <= 0.5),
    service_fee      NUMERIC(12,2) NOT NULL CHECK (service_fee >= 0),
    change_reason    TEXT          NOT NULL,
    created_by       UUID          REFERENCES users(id),
    created_at       TIMESTAMPTZ   NOT NULL DEFAULT NOW()
);

INSERT INTO fee_settings (version, commission_rate, service_fee, change_reason)
VALUES (1, 0.0500, 150.00, 'Mise a jour des frais V2 : commission unique de 5 % et frais de service de 150 FCFA');

-- Frais de service enregistres sur chaque commande (inclus dans total_amount). 0 pour toutes les commandes passees.
ALTER TABLE orders ADD COLUMN service_fee NUMERIC(12,2) NOT NULL DEFAULT 0 CHECK (service_fee >= 0);
-- Vrai une fois les frais de service rembourses (annulation de toute la commande) : jamais rembourses deux fois,
-- et retires du registre des revenus.
ALTER TABLE orders ADD COLUMN service_fee_refunded BOOLEAN NOT NULL DEFAULT FALSE;

-- Programme partenaire revendeur : mis de cote pour le lancement (a reactiver plus tard par le Super Admin, en un clic,
-- dans les parametres du programme). Nouvelle version des parametres, l'ancienne reste dans l'historique.
INSERT INTO reseller_settings (version, share_rate, min_unit_price, tier_threshold, rate_low, rate_high,
                               attribution_days, min_withdrawal, withdrawal_fee_rate, program_active, change_reason)
SELECT version + 1, share_rate, min_unit_price, tier_threshold, rate_low, rate_high,
       attribution_days, min_withdrawal, withdrawal_fee_rate, FALSE,
       'Programme masque au lancement de janvier 2027 (mise a jour des frais V2)'
FROM reseller_settings ORDER BY version DESC LIMIT 1;
