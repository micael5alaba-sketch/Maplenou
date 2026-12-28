# CLAUDE.md — Contexte projet Maplenou (backend)

Ce fichier donne à Claude Code tout le contexte nécessaire pour travailler sur ce projet sans
qu'il ait besoin de redemander les décisions déjà prises. À placer à la racine du repo backend.

---

## 1. Le projet en une phrase

Maplenou est une marketplace mobile trois couches pour l'Afrique de l'Ouest (Togo, Bénin), qui
connecte acheteurs et vendeurs locaux, avec livraison interne. Le paiement cible à terme est du
Mobile Money (T-Money, Flooz) via un agrégateur comme FedaPay + carte bancaire (Stripe étant
bloqué pour un compte marchand togolais) — **mais l'intégration réelle est reportée dans son
ensemble pour l'instant, voir §7**.

**Ce dépôt couvre le backend uniquement.** Il expose une API REST consommée par :
- une app unique Flutter (web + mobile) pour Client / Vendeur / Livreur (bascule d'interface selon le profil du compte)
- un back-office Next.js séparé, sur un lien distinct, réservé à l'Admin, avec sécurité renforcée

---

## 2. Stack technique

- Java 21, Spring Boot 4.1, Maven
- Spring Security + JWT (jjwt 0.12.6) — auth stateless, 2FA TOTP disponible sur tous les comptes
- Spring Data JPA + Hibernate + PostgreSQL 16
- Flyway pour les migrations (⚠️ `ddl-auto: validate`, jamais `update` — le schéma vit uniquement dans les migrations SQL versionnées)
- Redis (Lettuce) : blacklist JWT au logout, rate limiting sur `/api/auth/**`, verrouillage de
  compte après 5 échecs, cache des catégories/zones de livraison — **indispensable au démarrage**,
  pas une optimisation future (voir §10)
- springdoc-openapi / Swagger UI
- Lombok
- Cloudinary (médias, upload signé côté client), Firebase Admin SDK (notifications FCM)
- **Paiement (FedaPay/Stripe) explicitement reporté** — voir §7, mis à jour

---

## 3. Décision structurante n°1 : modèle de compte

**Un compte utilisateur unique, avec des identifiants uniques (téléphone + mot de passe).**
Pas de compte séparé par rôle. Concrètement :

- `User.role` (enum `Role { ADMIN, DELIVERY_AGENT }`) est **nullable**. La grande majorité des
  comptes n'ont pas de rôle explicite — ils sont acheteurs par défaut, sans avoir besoin d'un
  rôle `BUYER`.
- `SellerProfile` est une entité **optionnelle, liée 1-1 à `User`**. Sa présence (avec
  `status = APPROVED`) donne les droits vendeur, sur le même compte, sans duplication.
- `User.getAuthorities()` calcule dynamiquement : `ROLE_USER` toujours, `ROLE_ADMIN` ou
  `ROLE_DELIVERY_AGENT` si `role` est renseigné, et `ROLE_SELLER` si `sellerProfile != null &&
  status == APPROVED`. **Conséquence pratique : tout `@PreAuthorize("hasRole('SELLER')")` marche
  normalement sans logique spéciale**, la résolution se fait entièrement dans `getAuthorities()`.
- Un vendeur peut utiliser son propre livreur, mais cette personne doit être un compte séparé
  avec `role = DELIVERY_AGENT` enregistré sur la plateforme (pas le compte vendeur lui-même).

**Ne jamais réintroduire `BUYER`/`SELLER` comme valeurs de l'enum `Role`** — c'est l'ancien modèle,
explicitement abandonné.

### 3.bis Onboarding Livreur (décidé le 01/10/2026, voir cahier des charges §3.3/§3.4)

Deux façons distinctes de devenir Livreur, toutes deux donnant `role = DELIVERY_AGENT` :

1. **Auto-inscription** (livreur indépendant) : `POST /api/auth/register` accepte un champ
   optionnel `accountType`, **seule valeur acceptée : `"DELIVERY_AGENT"`** (toute autre valeur,
   y compris `"ADMIN"`, est rejetée en 400 — `ADMIN` ne doit **jamais** être auto-attribuable).
   Le compte est créé immédiatement avec ce rôle, mais reste **sans aucune livraison tant que ses
   4 documents obligatoires ne sont pas tous `VALID`** (voir `CourierDocumentType` :
   `DRIVING_LICENSE`, `ID_CARD`, `VEHICLE_INSURANCE`, `VEHICLE_REGISTRATION`).
2. **Création directe par l'admin** (livreur interne à l'entreprise, coordonnées transmises hors
   application) : `POST /api/admin/delivery-agents` (`CourierAdminService`), l'admin choisit le
   mot de passe et le communique lui-même.

**Verrou de sécurité appliqué dans `DeliveryService.assignAgent`** : affecter une livraison à un
livreur dont `CourierDocumentService.isFullyVerified()` est faux lève une 409 — impossible de
contourner ce verrou même en passant directement par l'API, pas seulement une restriction d'UI.

---

## 4. Décision structurante n°2 : commande multi-vendeurs

Un panier (et donc une commande) peut contenir des produits de plusieurs boutiques.

- `Order` = la commande globale, un seul paiement client
- `SubOrder` = une par vendeur concerné, avec son propre statut de préparation/livraison, sa
  propre commission, son propre montant net vendeur
- Un vendeur ne voit et ne modifie **que ses propres `SubOrder`**, jamais celles d'un autre
  vendeur dans la même commande (vérification de propriété systématique, pas juste de rôle)

**Statuts `Order`** : `CREATED → PAID → CLOSED` ; branches `CANCELLED`, `PAYMENT_FAILED`,
`PARTIALLY_REFUNDED`, `REFUNDED`.

**Statuts `SubOrder`** : `PENDING → PREPARING → READY_FOR_PICKUP → IN_DELIVERY → DELIVERED` ;
branches `CANCELLED`, `RETURN_REQUESTED`, `RETURNED`.

---

## 5. Règles métier validées par le chef de projet (à coder telles quelles)

### Commission INTEGREE au prix affiche (document "Frais vendeurs et commissions acheteurs", en vigueur depuis le 05/11/2026)
**Remplace l'ancien barème 25 % / 22,5 % prélevé sur le vendeur** (les commandes antérieures
gardent leurs anciens montants, jamais réécrits).
- Prix minimum de mise en vente d'un produit : **500 FCFA**
- Le vendeur définit un **prix de base** ; l'acheteur voit et paie **prix de base + commission**,
  jamais un supplément ajouté au paiement. Le vendeur reçoit son prix de base (net = somme des
  prix de base) : la commission n'est pas prélevée sur son solde.
- **Mise à jour des frais V2 (26/12/2026, lancement de janvier 2027) : commission UNIQUE de 5 % pour tous les
  produits** (plus de 3 % pour la catégorie 2). Les catégories (`SellerFeeCategory`) ne servent plus qu'aux frais
  mensuels (500 / 2 000 FCFA). Taux et frais de service sont modifiables par le Super Admin
  (`fees/FeeSettingsService`, table versionnée `fee_settings`, page « Commission et frais » du back-office) : une
  modification ne s'applique qu'aux nouvelles commandes. Calculée sur le prix de base, hors livraison.
- **Frais de service : 150 FCFA par commande (une seule fois par paiement)**, payés par l'acheteur, entièrement pour
  Maplenou (jamais dans le solde du vendeur, de l'agent ni de la commission partenaire). `Order.serviceFee` est inclus
  dans `totalAmount` (= ce qui est envoyé à FedaPay) et ajouté APRÈS la réduction promo. Affichés dans le panier, au
  paiement (`GET /api/fees`) et dans le détail/reçu de la commande. Remboursés avec l'annulation de TOUTE la commande
  (avant acceptation, refus vendeur, produit indisponible, annulation admin : `RefundService.serviceFeeRefundedWith`,
  `Order.serviceFeeRefunded`), jamais pour un retour/une réclamation. Revenu : `RevenueSource.SERVICE_FEE`.
  Non automatisé : le remboursement des frais de service après un échec de livraison causé par le vendeur/l'agent/Maplenou
  (aucun flux de remboursement n'existe encore pour les échecs de livraison : traité à la main par le Super Admin).
- Programme partenaire revendeur : mis de côté au lancement (V65 désactive `program_active`, menu masqué dans l'app via
  `FeatureFlags.resellerProgram`) ; demande de changement de catégorie par le vendeur : masquée (`FeatureFlags`), la
  correction se fait par l'administrateur (`POST /api/admin/seller-fees/category-corrections`, effective au 1er du mois
  suivant, historique dans `seller_fee_category_change_requests`).
- Arrondi au FCFA entier **par unité** (`CommissionService.commissionPerUnit`) pour que prix
  affiché, total de ligne et commission restent cohérents. Logique isolée dans `CommissionService`
  (méthodes statiques, utilisées aussi par les DTO).
- Champs exposés : `displayPrice`/`displayOldPrice` (fiche produit, listes, variantes) ; le panier et
  les favoris renvoient directement le prix affiché ; `basePrice` reste le prix vendeur (écrans
  vendeur/édition) — ne jamais renvoyer le prix affiché dans un champ que le vendeur re-sauvegarde.
- Par commande : `SubOrder.feeCategory` (catégorie au moment de l'achat), `commissionRate`,
  `commissionAmount`, `netAmount` ; par ligne : `unitPrice` (affiché) et `baseUnitPrice` (vendeur).
- Changement de catégorie approuvé : effectif au 1er du mois suivant, jamais rétroactif
  (tâche quotidienne `SellerFeeService.applyDueCategoryChanges`, car la catégorie fixe les prix affichés).

### Reversement vendeur
- Hebdomadaire pour la version test.
- Point encore ouvert : déclenché après paiement client ou après livraison confirmée ?
  → **recommandation retenue : après `SubOrder.DELIVERED`**, pas après `PAID` (évite d'avoir à
  réclamer de l'argent à un vendeur en cas de remboursement).

### Retour / remboursement (mis à jour le 01/12/2026)
- Fenêtre de **3 jours calendaires après livraison**, photos obligatoires (acheteur) ; retour standard =
  Électronique défectueux uniquement (`ReturnKind.RETURN`), réclamation (`CLAIM`) pour toutes les catégories ;
  contestation vendeur sous 48 h ; remboursement = prix des produits sans livraison (`RefundService.createForReturn`),
  frais de retour enregistrés (`ReturnFeePayer`). Tout remboursement passe par le registre `order_refunds`
  (paiement manuel, « marquer remboursé » par le Super Admin).
- Livraison : 300 FCFA + 100 FCFA/km de route estimée (vol d'oiseau x 1,3), zone Grand Lomé -> Dague (rayon 35 km),
  photo de preuve obligatoire, échec = cause + attente de 15 min + 2 tentatives (`app.delivery.*`).
- Commission du partenaire revendeur : prix de BASE x taux de la catégorie du vendeur, part de 25 %, jamais
  réduite par une promotion (`ResellerCommissionCalculator`). Produits interdits : filtre `ProhibitedProductsGuard`
  + signalements (`moderation/`).
- (Ancien texte, avant la mise à jour) fenêtre de 30 jours après livraison.
- Entité `ReturnRequest` à créer avec : `delivery_date`, `return_deadline`, `requested_at`,
  `reason`, `product_condition`, `decision`, `decided_at`, `refund_status`.
- Conditions précises de remboursement non définies → décision manuelle vendeur/admin au cas par
  cas pour l'instant.

### Zones de livraison
- Lancement : Grand Lomé, extensible jusqu'à Dagué (Adamavo, Baguida, Avépozo, Kpogan…).
- Entité `DeliveryZone` : `name`, `delivery_fee`, `estimated_time_minutes`, `is_active`, gérable
  dynamiquement depuis l'admin (CRUD complet, pas de valeurs codées en dur).

### Stock
- **Pas de réservation permanente au panier.** Le stock ne bouge qu'à la confirmation du
  paiement.
- Premier paiement confirmé gagne en cas de concurrence sur le dernier exemplaire.
- **Décrémentation obligatoirement atomique** : requête du type
  `UPDATE product_variant SET stock_quantity = stock_quantity - :qty WHERE id = :id AND
  stock_quantity >= :qty`, jamais un `SELECT` puis `UPDATE` séparés.
- Une courte réservation expirante pendant le processus de paiement est recommandée (quelques
  minutes) mais pas encore tranchée formellement.

---

## 6. Ce qui est explicitement hors périmètre pour l'instant

- **Transporteur tiers** (Colissimo) : scaffold posé (`shipping/`, interface
  `CarrierShippingClient`) mais désactivé par défaut (`COLISSIMO_ENABLED=false`) — pas de vrai
  contrat/webservice branché, pas un simple "pas commencé"
- **Paiement réel FedaPay/Stripe** — voir §7, reporté explicitement par le porteur du projet
- Cumul de rôles au-delà de Client/Vendeur (ex. un livreur qui serait aussi vendeur) — non prévu

*(La messagerie client↔vendeur, initialement prévue ici comme repoussée, est en réalité déjà
implémentée — voir §8.)*

---

## 7. Paiement — état réel (mis à jour)

**FedaPay est intégré et fonctionnel** (Mobile Money T-Money/Flooz + carte) — décision tranchée
avec le porteur du projet, clés sandbox obtenues et testées en conditions réelles le 28/09/2026.
Stripe reste hors sujet (compte marchand togolais toujours bloqué, pas revisité).

- Package `payment` : `FedaPayClient` (client HTTP JDK, pas de SDK Java officiel FedaPay),
  `FedaPayCheckoutService` (construit la requête depuis un `Order`), `FedaPayWebhookController`
  (`POST /api/webhooks/fedapay`, signature HMAC-SHA256 vérifiée selon l'algorithme officiel du
  SDK PHP FedaPay — voir le code pour les détails, non documentés publiquement dans le détail).
- `OrderService.placeOrder` crée la transaction FedaPay et renvoie `paymentUrl` (page de paiement
  hébergée) dans la réponse dès que la commande est créée.
- Le webhook ne fait **jamais confiance au contenu du corps reçu** pour le statut : il relit
  systématiquement l'état réel de la transaction via l'API FedaPay avant de toucher à la commande.
- **Flag `app.fedapay.enabled` (`FEDAPAY_ENABLED`), désactivé par défaut** — comme
  `COLISSIMO_ENABLED` : sans clés réelles (dev local, CI), une commande reste créée sans paiement
  réel plutôt que d'échouer, et la suite de tests (`OrderLifecycleIntegrationTest`) continue de
  simuler le paiement via l'ancien webhook générique à secret partagé (`PaymentWebhookController`,
  toujours en place, usage interne/tests uniquement désormais).
- **Ne jamais commiter les vraies clés FedaPay** (même sandbox) : uniquement via
  `FEDAPAY_SECRET_KEY`/`FEDAPAY_WEBHOOK_SECRET` en variables d'environnement, jamais dans
  `application.properties` (qui ne contient qu'un défaut vide).

---

## 8. État actuel du code (déjà livré)

Ce qui suit (§1-9 de la roadmap originale) est **déjà codé et testé**, pas une roadmap à venir —
seul le paiement réel (§7) reste en dehors du périmètre actuel :

auth JWT + 2FA TOTP, profil/adresses, profil vendeur (`SellerProfile`), catalogue complet
(`Shop`/`Category`/`Product`/`ProductVariant`/`ProductImage`), panier/favoris, commandes
multi-vendeurs (`Order`/`SubOrder`/`SubOrderItem`) avec commission à 2 tranches, livraison interne
(`DeliveryZone`/`Delivery`), retours (`ReturnRequest`), avis (`ProductReview`/`ShopReview`), codes
promo (`PromoCode`), reversements vendeurs (`Payout`, cron hebdomadaire), notifications push
Firebase, admin (KPI, RGPD, audit), messagerie client↔vendeur/support avec filtrage
anti-coordonnées personnelles, pages CMS, capture newsletter, upload média Cloudinary.

Pour la liste exacte des modules et de ce qui est fait/pas fait à une date donnée, se référer à
`MANUEL.md` (§9 et §11) plutôt qu'à ce fichier — il est mis à jour à chaque changement de
périmètre, contrairement à ce `CLAUDE.md` qui décrit surtout les **décisions structurantes**
(pourquoi, pas l'état d'avancement).

### 8.bis Service client et site public (29/10/2026)

- Le **service client** (tickets, SLA 24 h/24 7 j/7, agents, rapports, centre d'aide) est un service séparé dans
  `../ServiceClient` (Spring Boot + Next.js + PostgreSQL à lui, ports 3001/8081). Il **ne touche jamais à la base
  de Bakend** : il connecte les utilisateurs via `/api/auth/login` (+ `/api/auth/2fa/verify-login`) et lit les
  commandes, paiements, livraisons et anciens tickets via le package `supportbridge` (`/internal/v1/**`, jeton
  partagé `SUPPORT_SERVICE_TOKEN`). Il ne fait que lire, sauf quatre actions demandées par un agent depuis un
  ticket (`SupportBridgeActionService` : retour pour l'acheteur, remise à disposition d'une course, message au livreur,
  push relayé), qui passent par les services métier existants et sont tracées dans `AuditLog` (`SUPPORT_*`). Les anciens tickets `TKT-AAAA-NNNNNN` de Bakend s'importent une fois
  dans le service client (bouton « Importer les anciens tickets »).
- Le **site public** (`../Site_vitrine`, port 3002) ne lit que les points publics `GET /api/categories`,
  `/api/products`, `/api/delivery-pricing-tiers`.
- Toute modification de ces DTO (`supportbridge/SupportBridgeDtos`) doit rester compatible avec
  `ServiceClient/backend/.../context/adapter/out/maplenou` (`HttpEcosystemGateway`, `HttpEcosystemActions`,
  `HttpLegacyTicketSource`, vérifiés par `BakendContractTest`) et `notification/adapter/out/maplenou/BakendPushRelay`.

---

## 9. Contraintes de performance et scalabilité (à respecter dès la première ligne de code, pas en correctif)

- **Aucun endpoint ne renvoie une liste sans pagination.** Jamais de `findAll()` brut exposé.
- Catalogue public (potentiellement des dizaines de milliers de produits) : pagination par
  **keyset/curseur** (basé sur `id`/`created_at`), pas par `OFFSET` qui devient lent à volume.
- Back-office à faible volume (boutiques, catégories) : `Pageable` standard de Spring Data suffit.
- Index composites à prévoir explicitement à chaque nouvelle table selon les filtres réels
  (ex. `(shop_id, status)` sur `Product`, déjà appliqué sur `categories` et `seller_profiles`).
- **Recherche catalogue** : full-text PostgreSQL natif (`tsvector` + index GIN), pas de `LIKE
  '%...%'`. Pas besoin d'Elasticsearch pour le lancement.
- **Cache / Redis** : la décision initiale ("pas de Redis pour l'instant") a été révisée — Redis
  est en réalité **déjà utilisé et indispensable au démarrage** (blacklist JWT, rate limiting,
  verrouillage de compte, cache des catégories/zones). Sans lui en local, l'authentification
  échoue en 403/500 silencieux (voir `MANUEL.md` §14, dépannage).
- **Rate limiting** : fait — `/api/auth/**` limité (défaut 10/min/IP, configurable via
  `AUTH_RATE_LIMIT_PER_MINUTE`).
- Pool de connexions HikariCP : dimensionné dans `application.properties`
  (`hikari.maximum-pool-size`/`minimum-idle`), à ajuster avant une vraie montée en charge.

## 10. RGPD — contrainte de conception dès maintenant

- **Jamais de `ON DELETE CASCADE` entre `User` et les entités liées à des commandes** (`Order`,
  `SubOrder`, factures, avis). Une suppression de compte doit être une **anonymisation
  traçable**, pas une suppression physique — obligation comptable sur les données de commande déjà
  facturées.
- Prévoir dès la conception un endpoint d'export des données personnelles et un flux de demande
  de suppression/anonymisation (portés par l'Admin, §5.10 du cahier).

## 11. Sécurité spécifique au back-office Admin

- L'Admin est un **back-office séparé, sur un lien distinct**, jamais mélangé avec l'app
  Client/Vendeur/Livreur.
- 2FA TOTP existe désormais **au niveau compte, pour tout utilisateur** (module `auth`,
  setup/activate/verify-login/disable) — mais rien de spécifique à l'Admin par-dessus. Le cahier
  des charges demande une authentification *renforcée spécifiquement* pour `/api/admin/**`
  (restriction IP/VPN, flux différent) : **fait** — `security.AdminIpFilter`, liste blanche
  IP/CIDR (IPv4) configurable via `ADMIN_ALLOWED_IPS`, désactivée par défaut en développement
  (vide = pas de restriction, à définir explicitement avant la mise en production). Distinct du
  2FA générique déjà en place, qui reste actif en plus.
- **Rôles et accès du personnel (document "Rôles et accès au tableau de bord", 11/11/2026) — fait** :
  4 rôles — `ADMIN` (= Super Admin, nom conservé pour les comptes existants), `DELIVERY_ADMIN`
  (livraisons/livreurs), `SUPPORT_AGENT` (support, vendeurs, retours, **préparation** des retraits),
  `AUDITOR` (lecture seule). Matrice des droits **centralisée** dans `security/Permission.java` +
  `RolePermissions.java` (un seul endroit) ; chaque route vérifie `hasAuthority('PERMISSION')` côté
  serveur (les menus masqués du back-office ne sont qu'un confort). Tarification de livraison pour
  l'Admin livraisons : case `deliveryPricingGranted` cochée par le Super Admin.
  Ne jamais remettre un `hasRole('ADMIN')` sur une route qui doit s'ouvrir à un autre rôle, ni
  contourner une permission : ajouter/ajuster la permission dans `RolePermissions`.
- **Comptes du personnel** (`staff/`, `/api/admin/staff`, permission `STAFF_MANAGE` = Super Admin) :
  jamais d'inscription publique ; mot de passe initial généré (renvoyé une fois), changement
  obligatoire à la première connexion, MFA TOTP obligatoire (codes de récupération à usage unique,
  `MfaService`), `StaffOnboardingFilter` bloque tout sauf `/api/auth/**` + profil + changement de mot
  de passe tant que ce n'est pas fait. Désactivation immédiate (401 + sessions révoquées), garde-fou
  « dernier Super Admin », rôles du personnel gérés **uniquement** via cette API.
  `STAFF_ENFORCE_MFA_SUPER_ADMIN` (défaut `false`) : à passer à `true` une fois la MFA activée sur les
  Super Admin existants, pour ne verrouiller personne.
- **Circuit obligatoire des retraits** (vendeurs `Payout` ET livreurs `CourierWithdrawal`), logique
  unique dans `withdrawal/WithdrawalWorkflow` + `WithdrawalAction` : PENDING → PREPARED → SUBMITTED →
  APPROVED → (PROCESSING) → PAID, branches NEEDS_CORRECTION / REJECTED / FAILED. Agent support : prépare,
  renvoie, soumet — **jamais** approuve ni paie. Super Admin : approuve (**nouveau code MFA exigé**,
  verrou après 5 échecs), rejette (justification obligatoire), paie. Un retrait n'est payable
  que s'il est approuvé. Historique de chaque transition (`withdrawal_status_history`), approbateur et
  horodatage conservés ; un rejet libère les sous-commandes/gains et rétablit les frais déduits.
  L'ancien marquage direct « gain livreur payé » a été supprimé (il contournait l'approbation).
- Tout refus d'accès d'un compte du personnel est tracé (`AuditAction.ACCESS_DENIED`).
- **Affectation automatique des livraisons** (`delivery/DeliveryDispatchService`) : quand le vendeur marque un
  colis prêt (READY_FOR_PICKUP), la livraison est créée puis affectée au livreur **le plus proche de la boutique**
  parmi ceux qui sont actifs, aux 4 documents validés, avec une position < 10 min, dans un rayon de 15 km, pas
  déjà occupés (1 course) et qui n'ont pas refusé cette course. **Plus de bouton « En ligne »** : l'app livreur
  envoie sa position en permanence (service de premier plan sur Android). Le livreur peut refuser une course
  affectée (`PATCH /api/deliveries/{id}/decline`) : elle passe au suivant ; sans livreur utilisable elle reste
  PENDING, retentée chaque minute, et l'admin (pastille « à affecter ») peut affecter/réaffecter à la main.
  Réglages : `DISPATCH_ENABLED`, `DISPATCH_MAX_DISTANCE_KM`, `DISPATCH_LOCATION_MAX_AGE_MINUTES`,
  `DISPATCH_MAX_ACTIVE_DELIVERIES`. Les boutiques sans coordonnées GPS ne sont jamais affectées automatiquement.
- **Registre des revenus de la plateforme** (`revenue/`, `/api/admin/revenue`, permission `REVENUE_READ` =
  Super Admin + Auditeur) : commissions intégrées (reconnues à la livraison de la sous-commande, hors
  annulations/retours), part plateforme de 25 % sur les livraisons, frais mensuels vendeurs réellement
  déduits (annulés si le reversement est rejeté). Calculé depuis les données existantes, jamais saisi.
  **Pas encore déduit : les frais de l'agrégateur de paiement (FedaPay)**, non exposés par son API.
- Toute action admin sensible (modération, remboursement, changement de rôle, changement de statut
  vendeur/boutique) est tracée dans `AuditLog` avec auteur et horodatage — **fait**
  (`audit.AuditAction`, voir `MODELE_DONNEES.md`).

## 12. Modèle de données détaillé

Le détail complet des entités (champs, types, relations, enums), à jour, vit dans
`MODELE_DONNEES.md` à la racine du dépôt — ne pas le dupliquer ici. Ce fichier inclut aussi un
diagramme de classes Mermaid exploitable directement.

## 13. Conventions de code à respecter

- Package racine : `com.maplenou.backend` — un sous-package par domaine métier
  (`auth`, `user`, `seller`, `catalog`, futur `order`, `delivery`, etc.), pas par couche technique.
- DTOs en `record` Java, jamais d'entité JPA exposée directement dans une réponse API.
- Vérification de propriété systématique sur toute écriture liée à une ressource (ex. un vendeur
  ne peut modifier que ses propres produits) — jamais uniquement un contrôle de rôle.
- Toute nouvelle table passe par une migration Flyway numérotée (`V5__...`, `V6__...`, jamais de
  modification rétroactive d'une migration déjà appliquée).
- Montants en FCFA : toujours `BigDecimal`, jamais `double`/`float`.
- Commentaires de code en français, cohérents avec le reste du projet.
