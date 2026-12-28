# Manuel d'utilisation — Backend Maplenou

Ce document donne à l'équipe projet tout ce qu'il faut pour démarrer, comprendre et faire évoluer
le backend : installation, configuration, modules, rôles, tests, état d'avancement et déploiement.

---

## 1. Vue d'ensemble

Maplenou est une marketplace mobile pour le Togo/Bénin : des vendeurs tiers vendent à des clients,
livrés par des livreurs internes à la plateforme. Ce dépôt est **le backend uniquement** — une API
REST consommée par une app Flutter unique (Client/Vendeur/Livreur, bascule d'interface selon le
rôle du compte) et un back-office Next.js séparé pour l'Admin.

**Package racine du code** : `com.maplenou.backend`, organisé par domaine métier (pas par couche
technique) dans `src/main/java/com/maplenou/backend/`.

---

## 2. Stack technique

| Composant | Techno |
|---|---|
| Langage / build | Java 21, Maven |
| Framework | Spring Boot 4.1 |
| Sécurité | Spring Security + JWT (jjwt 0.12.6), stateless |
| Base de données | PostgreSQL 16, migrations Flyway (36 fichiers à ce jour) |
| Cache / sessions courtes | Redis (blacklist JWT, rate limiting, verrouillage compte, cache catégories/zones) |
| Documentation API | springdoc-openapi (Swagger UI) |
| Médias | Cloudinary (upload signé côté client) |
| Notifications | Firebase Admin SDK (push FCM) |
| 2FA | TOTP (`dev.samstevens.totp`) |

---

## 3. Lancer avec Docker (recommandé)

Docker évite d'installer Java, PostgreSQL et Redis un par un sur chaque machine : une seule
commande démarre les trois ensemble, préconfigurés et identiques pour tout le monde (toi, ton
boss, un nouveau développeur). C'est la méthode à privilégier pour tester rapidement sans se
soucier des versions installées sur le poste.

**Prérequis** : [Docker Desktop](https://www.docker.com/products/docker-desktop/) installé et
lancé (Windows/Mac/Linux).

**Étape obligatoire avant de lancer** : comme expliqué au §5, `firebase-service-account.json`
n'est pas dans Git. Il doit être présent sur ta machine à
`src/main/resources/firebase-service-account.json` **avant** de lancer Docker — `docker-compose.yml`
monte ce fichier depuis ce chemin dans le conteneur, il ne le contient pas.

```bash
# Démarrer PostgreSQL + Redis + backend (construit l'image si besoin)
docker compose up --build

# Démarrer en arrière-plan (rendre la main au terminal)
docker compose up --build -d

# Voir les logs du backend en direct (utile en mode -d)
docker compose logs -f backend

# Tout arrêter
docker compose down

# Tout arrêter ET supprimer les données PostgreSQL (repartir d'une base vide)
docker compose down -v
```

Une fois démarré, le serveur est accessible exactement comme en local :
`http://localhost:8080/swagger-ui.html`. Flyway applique les migrations automatiquement au premier
démarrage, comme en installation manuelle.

**Ce que fait `docker-compose.yml`** : trois services — `postgres` (image officielle, port 5432),
`redis` (image officielle, port 6379) et `backend` (construit depuis le `Dockerfile` du projet,
port 8080) — connectés entre eux par leur nom de service, avec des vérifications de santé
(`healthcheck`) qui font attendre le backend jusqu'à ce que la base et le cache soient réellement
prêts. Les données PostgreSQL sont conservées dans un volume Docker nommé (`postgres_data`) entre
deux redémarrages.

Pour l'installation manuelle sans Docker (utile en développement actif avec rechargement à chaud),
voir §4 et §6 ci-dessous.

---

## 4. Prérequis pour lancer le projet en local (sans Docker)

1. **Java 21** installé
2. **PostgreSQL 16+** démarré, avec une base `maplenou_db` (créée automatiquement si elle
   n'existe pas selon votre install, sinon `CREATE DATABASE maplenou_db;`)
3. **Redis** démarré sur le port 6379 — **indispensable**, l'authentification entière en dépend
   (rate limiting, blacklist JWT, verrouillage compte). Sans lui, le login/register/2FA renvoient
   des 403/500 qui ressemblent à un bug applicatif mais qui n'en sont pas.
   - En local sans Redis installé : télécharger un binaire portable (ex. releases
     [tporadowski/redis](https://github.com/tporadowski/redis/releases), fichier `.zip`) et lancer
     `redis-server.exe --port 6379` depuis le dossier extrait. Ne persiste pas après fermeture —
     pour un usage durable, installer Redis comme service Windows ou utiliser Docker/WSL.
4. Le wrapper Maven est inclus (`mvnw` / `mvnw.cmd`), pas besoin d'installer Maven séparément.

---

## 5. Configuration (variables d'environnement)

Toutes les valeurs sensibles ont un **fallback de développement** codé dans
`src/main/resources/application.properties` (fonctionne sans rien configurer en local), mais
**doivent être surchargées en production** via ces variables d'environnement :

| Variable | Rôle | Défaut dev |
|---|---|---|
| `DB_URL`, `DB_USERNAME`, `DB_PASSWORD` | Connexion PostgreSQL | `localhost:5432/maplenou_db`, `postgres` |
| `JWT_SECRET` | Clé de signature JWT (256 bits min., sinon l'appli refuse de démarrer) | clé de dev incluse |
| `WEBHOOK_SECRET` | Secret partagé pour valider les webhooks de paiement | secret de dev |
| `CORS_ALLOWED_ORIGINS` | Origines autorisées (front Flutter web + Next.js admin) | `localhost:3000,localhost:4000` |
| `SWAGGER_ENABLED` | `false` en production pour masquer la doc API publique | `true` |
| `REDIS_HOST`, `REDIS_PORT`, `REDIS_PASSWORD`, `REDIS_SSL_ENABLED` | Connexion à une instance Redis managée (Upstash, Redis Cloud, AWS ElastiCache…) | `localhost:6379`, sans mot de passe, sans TLS |
| `AUTH_RATE_LIMIT_PER_MINUTE` | Nb de requêtes/min autorisées sur `/api/auth/**` par IP | `10` |
| `ADMIN_ALLOWED_IPS` | Liste blanche IP/CIDR pour `/api/admin/**` (ex: `41.207.12.34,10.8.0.0/24`), IPv4 uniquement | vide = pas de restriction |
| `CLOUDINARY_URL` | Format `cloudinary://<api_key>:<api_secret>@<cloud_name>` | placeholder non fonctionnel |
| `COLISSIMO_ENABLED`, `COLISSIMO_CONTRACT_NUMBER`, `COLISSIMO_API_KEY` | Intégration transporteur (voir §9, non fonctionnelle tant que désactivée) | désactivé |
| `RESELLER_LINK_BASE_URL`, `RESELLER_WEB_URL` | Programme partenaire : URL publique du backend (base des liens `/r/{code}`) et de l'appli web (cible de la redirection `/?ref=code`) | `localhost:8080`, `localhost:3000` |
| `SUPPORT_SERVICE_TOKEN` | Jeton partagé avec le Service client (`../ServiceClient`, même valeur des deux côtés, 32 caractères aléatoires au moins) : ouvre l'API interne `/internal/v1/**` (lecture + quatre actions demandées depuis un ticket, voir §9, `supportbridge`). En local : ligne `$env:SUPPORT_SERVICE_TOKEN = "…"` dans `.env.local.ps1` | vide = API interne désactivée (404) |
| `SUPPORT_SENDER_USER_ID` | Identifiant du compte `ADMIN` qui signe les messages du service client aux livreurs | vide = le plus ancien admin actif |
| `SUPPORT_LEGACY_READ_ONLY` | Passage au service client : `true` = la page admin des anciens tickets support (`/api/admin/support-tickets/{id}/resolve`) répond 409, les tickets se traitent dans le Service client, qui importe les nouveaux et suit leurs changements (`LEGACY_SYNC_ENABLED=true` de son côté). Les clients créent toujours leurs tickets depuis l'app | `false` |
| `FIREBASE_SERVICE_ACCOUNT_PATH` | Emplacement du fichier de clé Firebase (`classpath:...` = embarqué, `file:/chemin` = fichier externe monté, utilisé par Docker — voir §3) | `classpath:firebase-service-account.json` |

Le compte de service Firebase doit être placé dans
`src/main/resources/firebase-service-account.json` (fichier réel téléchargé depuis la console
Firebase — actuellement présent mais à vérifier qu'il s'agit bien du vrai projet en production).

> **⚠️ Ce fichier n'est PAS dans le dépôt Git** (ajouté au `.gitignore` car c'est un secret réel :
> une clé privée qui donne un accès admin au projet Firebase). Toute personne qui clone le dépôt
> pour la première fois (nouveau poste, autre développeur, testeur) doit se procurer ce fichier
> séparément (transmission directe et sécurisée par le porteur du projet — jamais par email en
> clair ni sur un canal public) et le copier dans `src/main/resources/firebase-service-account.json`
> avant de démarrer le serveur. **Le serveur démarre quand même sans lui** (`FirebaseConfig`
> capture l'échec et log un avertissement) : seuls les notifications push, le tracking GPS
> temps réel et `GET /api/auth/firebase-token` sont indisponibles tant qu'il manque — c'est ce
> qui permet à la CI (voir `.github/workflows/backend-ci.yml`) de lancer les tests sans ce
> secret.

---

## 6. Démarrer le serveur en local

```bash
# Windows (PowerShell ou Git Bash)
./mvnw.cmd spring-boot:run

# Linux/Mac
./mvnw spring-boot:run
```

Le serveur démarre sur `http://localhost:8080`. Au démarrage, Flyway applique automatiquement
toutes les migrations manquantes (le schéma vit **uniquement** dans les fichiers de migration,
`ddl-auto=validate` — ne jamais passer à `update` ou `create`).

**Documentation API interactive** une fois lancé : `http://localhost:8080/swagger-ui.html`

### Jeu de données de démonstration (dev)

Sur une base fraîche, aucune donnée n'existe : `GET /api/categories` et `GET /api/products`
renvoient une liste vide (pas une erreur), tant que personne n'a créé de contenu. Voici une
recette pour peupler rapidement une base locale — via `curl` (ou les mêmes appels dans Swagger UI,
bouton "Try it out") :

```bash
BASE=http://localhost:8080

# 1. Connexion admin (compte pré-créé, voir §7)
ADMIN_TOKEN=$(curl -s -X POST $BASE/api/auth/login \
  -H "Content-Type: application/json" \
  -d '{"phoneNumber":"+22890000000","password":"Micael2005@"}' | jq -r .accessToken)

# 2. Créer une catégorie (admin uniquement)
curl -s -X POST $BASE/api/categories -H "Content-Type: application/json" \
  -H "Authorization: Bearer $ADMIN_TOKEN" \
  -d '{"name":"Mode","imageUrl":null}'
CATEGORY_ID="<coller l'id renvoyé ci-dessus>"

# 3. Inscrire un compte vendeur de test
curl -s -X POST $BASE/api/auth/register -H "Content-Type: application/json" \
  -d '{"fullName":"Vendeur Demo","phoneNumber":"+22891112222","password":"Demo1234"}'

# 4. Se connecter avec ce compte
SELLER_TOKEN=$(curl -s -X POST $BASE/api/auth/login -H "Content-Type: application/json" \
  -d '{"phoneNumber":"+22891112222","password":"Demo1234"}' | jq -r .accessToken)

# 5. Activer le profil vendeur sur ce même compte
curl -s -X POST $BASE/api/sellers/apply -H "Content-Type: application/json" \
  -H "Authorization: Bearer $SELLER_TOKEN" -d '{"shopName":"Boutique Demo"}'
SELLER_PROFILE_ID="<coller l'id renvoyé ci-dessus>"

# 6. L'admin approuve le profil vendeur (donne ROLE_SELLER sur le compte)
curl -s -X PATCH $BASE/api/sellers/admin/$SELLER_PROFILE_ID/status \
  -H "Content-Type: application/json" -H "Authorization: Bearer $ADMIN_TOKEN" \
  -d '{"status":"APPROVED"}'

# 7. Le vendeur crée sa boutique
curl -s -X POST $BASE/api/shops -H "Content-Type: application/json" \
  -H "Authorization: Bearer $SELLER_TOKEN" \
  -d '{"name":"Boutique Demo","description":"Boutique de test","city":"Lomé","district":"Centre"}'
SHOP_ID="<coller l'id renvoyé ci-dessus>"

# 8. L'admin approuve la boutique (nécessaire pour publier des produits)
curl -s -X PATCH $BASE/api/admin/shops/$SHOP_ID/status \
  -H "Content-Type: application/json" -H "Authorization: Bearer $ADMIN_TOKEN" \
  -d '{"status":"APPROVED"}'

# 9. Créer un produit (le sku est optionnel : généré automatiquement si omis)
curl -s -X POST $BASE/api/shops/mine/products -H "Content-Type: application/json" \
  -H "Authorization: Bearer $SELLER_TOKEN" \
  -d '{"name":"T-shirt Demo","description":"Produit de test","basePrice":5000,"categoryId":"'"$CATEGORY_ID"'","variants":[{"label":"Taille M","stockQuantity":10}]}'
PRODUCT_ID="<coller l'id renvoyé ci-dessus>"

# 10. Activer le produit pour qu'il apparaisse dans le catalogue public
curl -s -X PATCH $BASE/api/shops/mine/products/$PRODUCT_ID \
  -H "Content-Type: application/json" -H "Authorization: Bearer $SELLER_TOKEN" \
  -d '{"status":"ACTIVE"}'
```

À ce stade, `GET /api/categories` et `GET /api/products` renvoient du contenu réel. Répéter les
étapes 9-10 pour ajouter plusieurs produits/catégories selon les besoins de test du frontend.

---

## 7. Compte super admin (pré-créé)

| Champ | Valeur |
|---|---|
| Téléphone | `+22890000000` |
| Mot de passe | `Micael2005@` |

Utiliser `POST /api/auth/login` avec ces identifiants pour obtenir un token avec le rôle `ADMIN`
et accéder à tous les endpoints `/api/admin/**`.

---

## 8. Rôles et modèle de compte

**Un seul compte par utilisateur, pas de compte séparé par rôle.** `User.role` (enum `ADMIN` /
`DELIVERY_AGENT`) est nullable — la grande majorité des comptes n'ont pas de rôle explicite : ils
sont acheteurs par défaut. Le statut vendeur n'est pas un rôle mais un profil optionnel
(`SellerProfile`, 1-1 avec `User`) : dès qu'il existe avec `status = APPROVED`, le compte obtient
les droits vendeur **sur le même compte**, sans double inscription.

Autorités calculées dynamiquement (`User.getAuthorities()`) :
- `ROLE_USER` toujours
- `ROLE_ADMIN` ou `ROLE_DELIVERY_AGENT` si `role` est renseigné
- `ROLE_SELLER` si `sellerProfile != null && status == APPROVED`

Un rôle `DELIVERY_AGENT` ne peut être attribué que par un admin (`PATCH
/api/admin/users/{id}/role`) — il n'y a pas d'auto-inscription livreur.

---

## 9. Modules du backend

| Package | Rôle |
|---|---|
| `auth` | Inscription, connexion, refresh token, logout, 2FA TOTP (setup/activate/verify-login/disable) |
| `user` | Profil (`/api/users/me`), adresses, gestion admin des utilisateurs (liste/ban/rôle) |
| `seller` | Candidature vendeur, validation admin (PENDING/APPROVED/SUSPENDED/REJECTED) |
| `catalog` | Catégories, boutiques (`Shop`), produits, variantes, images |
| `cart` | Panier, favoris |
| `order` | Commandes, sous-commandes par boutique, commission intégrée au prix affiché (5 % / 3 % selon la catégorie vendeur), webhook de paiement |
| `delivery` | Zones de livraison, affectation livreur, statuts, preuve de livraison, navigation |
| `returns` | Demandes de retour (fenêtre 30 jours), décision vendeur/admin, restauration de stock |
| `review` | Avis produits et boutiques (liés à un achat livré vérifié) |
| `promo` | Codes promo plateforme ou boutique, validation avant commande |
| `payout` | Reversements vendeurs (cron hebdomadaire lundi 2h UTC + génération manuelle admin) |
| `admin` | Dashboard KPI, RGPD (anonymisation/auto-suppression) |
| `audit` | Journal des actions sensibles (qui a fait quoi, quand) |
| `notification` | Tokens FCM pour notifications push |
| `security` | JWT, blacklist Redis, rate limiting, verrouillage compte |
| `media` | Upload signé Cloudinary, suppression modérée |
| `messaging` | Messagerie client↔boutique et utilisateur↔support, filtre anti-coordonnées personnelles |
| `content` | Pages de contenu statiques (CGU/CGV/FAQ) |
| `newsletter` | Capture d'emails (pas d'envoi automatique) |
| `shipping` | Scaffold transporteur tiers (Colissimo) — voir §11 |
| `reseller` | Programme Partenaire Revendeur : demandes, liens `/r/{code}`, clics, attribution figée par ligne de commande, commissions par unité, portefeuille (registre immuable), retraits (circuit commun), paramètres versionnés |
| `supportbridge` | API interne pour le Service client (`../ServiceClient`) : **lecture** de la commande (avec ses sous-commandes), du paiement, de la livraison, du vendeur, du remboursement, des commandes et livraisons d'un compte, des anciens tickets support ; **quatre actions** demandées par un agent depuis un ticket, chacune par le service métier existant et tracée dans `AuditLog` (`SUPPORT_*`) : ouvrir une demande de retour pour l'acheteur (`POST /orders/{n}/return-requests`), remettre une course ASSIGNED/FAILED à disposition (`POST /deliveries/{id}/reschedule`), écrire au livreur dans sa conversation support (`POST /drivers/{id}/support-messages`), relayer une notification push (`POST /users/{id}/push`) (`/internal/v1/**`, en-tête `X-Maplenou-Service-Token`). Masquée de Swagger ; 404 tant que `SUPPORT_SERVICE_TOKEN` est vide ; ne jamais l'exposer sur Internet |

---

## 10. Base de données

- 36 migrations Flyway (`src/main/resources/db/migration/V1__...` à `V36__...`)
- **Ne jamais modifier une migration déjà appliquée** — toujours en créer une nouvelle, numérotée
- Montants en FCFA : toujours `BigDecimal`, jamais `double`/`float`
- Anonymisation plutôt que suppression physique pour les comptes liés à des commandes (obligation
  comptable + RGPD) — voir `GdprService`

---

## 11. Ce qui est fait / pas fait

**Fait et testé** : auth/2FA, catalogue, panier, commandes/**paiement réel FedaPay** (voir
`CLAUDE.md` §7), livraison interne, messagerie livreur↔client/boutique, documents légaux livreur,
retours, avis, codes promo, reversements, KPI admin, RGPD, audit, notifications push, upload
médias Cloudinary, messagerie, pages CMS, capture newsletter, restriction IP/VPN sur l'Admin
(`AdminIpFilter`), CI GitHub Actions (tests backend + analyze/test frontend sur push/PR).

**Explicitement reporté** (décision assumée avec le porteur du projet) :
- **Transporteur tiers (Colissimo)** : interface `CarrierShippingClient` posée et branchée dans le
  flux vendeur (`POST /api/shops/mine/sub-orders/{id}/shipping/label`), mais désactivée par défaut
  (`COLISSIMO_ENABLED=false`) — répond avec une erreur claire tant qu'un vrai contrat n'est pas
  fourni.
- **Newsletter** : capture d'emails uniquement, aucun envoi (l'outil d'emailing sera choisi plus
  tard).

**Non commencé** :
- Tests de charge

---

## 12. Lancer les tests

**Prérequis : PostgreSQL ET Redis démarrés localement** (ce projet n'utilise pas Testcontainers —
les tests tournent contre les mêmes services réels que l'application).

```bash
./mvnw.cmd test                                    # toute la suite
./mvnw.cmd test "-Dtest=NomDeLaClasse"              # une seule classe
```

- **Tests unitaires** (rapides, pas de serveur HTTP) : `PersonalDataFilterTest`,
  `CloudinaryUrlUtilsTest`, `TotpServiceTest`, `JwtServiceTest`, `CommissionServiceTest`,
  `PromoCodeServiceTest` (Mockito)
- **Tests d'intégration** (démarrent un vrai serveur, appels HTTP réels) dans
  `src/test/java/com/maplenou/backend/integration/` : `AuthAndUserIntegrationTest`,
  `CatalogAndCartIntegrationTest`, `OrderLifecycleIntegrationTest` (parcours complet
  commande→paiement→livraison→avis→retour→payout), `NewFeaturesIntegrationTest`

État actuel : **69 tests, tous verts**, couvrant les 31 contrôleurs du projet.

---

## 13. Déploiement / hébergement

Le `Dockerfile` du projet (voir §3) produit une image autonome que la plupart des plateformes
d'hébergement (Railway, Render, Fly.io…) savent construire et déployer directement depuis le dépôt
GitHub — c'est le chemin le plus direct pour donner accès au projet à quelqu'un sans qu'il
installe quoi que ce soit chez lui.

1. Provisionner PostgreSQL et Redis managés (ex. Redis : Upstash, Redis Cloud, AWS ElastiCache —
   toute instance hors `localhost` nécessite `REDIS_SSL_ENABLED=true` si elle exige TLS)
2. Définir toutes les variables d'environnement du §5 (ne jamais laisser les valeurs de dev en
   production, notamment `JWT_SECRET` et `DB_PASSWORD`)
3. `SWAGGER_ENABLED=false` en production
4. Fournir le vrai `firebase-service-account.json` du projet Firebase de production
5. Build : `./mvnw.cmd clean package` produit un jar exécutable dans `target/`

---

## 14. Dépannage courant

| Symptôme | Cause probable |
|---|---|
| Login/register renvoient 403 vide ou 500 | Redis n'est pas démarré |
| `IllegalStateException: app.jwt.secret doit faire au moins 256 bits` au démarrage | `JWT_SECRET` trop court (< 32 caractères) |
| `Web server failed to start... Port 8080 was already in use` | Une instance précédente tourne encore — l'arrêter avant de relancer |
| 429 `Trop de tentatives` pendant des tests répétés | Rate limit `/api/auth/**` atteint (10/min par défaut) — attendre 1 min ou augmenter `AUTH_RATE_LIMIT_PER_MINUTE` en dev |
| Upload média échoue en 503 | `CLOUDINARY_URL` non configuré (normal tant que le compte Cloudinary réel n'est pas branché) |
| Appel transporteur échoue en 503 | Colissimo désactivé (`COLISSIMO_ENABLED=false`, normal tant qu'aucun contrat réel) |


## Rôles et accès du personnel (back-office)

- Rôles : Super Admin (`ADMIN`), Administrateur des livraisons, Agent support et retraits, Auditeur.
  Droits : `src/main/java/com/maplenou/backend/security/RolePermissions.java`.
- Création des comptes : Super Admin, page « Personnel » (`/api/admin/staff`). Le mot de passe initial
  est affiché une seule fois ; la personne le change et active la MFA à sa première connexion.
- Retraits : voir `CLAUDE.md` §11 (circuit en 5 étapes, MFA redemandée à l'approbation).
- Variable d'environnement `STAFF_ENFORCE_MFA_SUPER_ADMIN=true` : impose la MFA aux Super Admin dès la
  connexion (à activer une fois leur MFA configurée).


## Programme Partenaire Revendeur (11/11/2026, guide fonctionnel + spécification v2.0)

- **Principe** : un utilisateur demande à devenir partenaire (`POST /api/reseller/apply`, conditions v2.0
  acceptées), le support ou le Super Admin approuve (`RESELLERS_WRITE`). Le partenaire génère un lien
  par produit éligible (`POST /api/reseller/links`, un seul lien par couple partenaire/produit), le partage
  (`GET /r/{code}` redirige vers `/?ref=code` de l'appli web, qui enregistre le clic via
  `POST /api/reseller/clicks` et conserve un jeton signé HMAC joint à la commande : `attributionTokens`).
- **Éligibilité** : prix unitaire final affiché (commission incluse) d'au moins 2 500 FCFA, produit actif,
  boutique approuvée, produit non exclu par l'administration, programme ouvert, partenaire approuvé, acheteur
  différent du partenaire. Le dernier clic valide l'emporte, pendant 30 jours.
- **Commission** (`ResellerCommissionCalculator`) : sur le prix unitaire final réellement payé (après part de
  remise), taux Maplenou 5 % jusqu'à 10 000 FCFA inclus, 3 % au-dessus ; le partenaire reçoit 25 % de cette
  commission. Arrondi demi-supérieur au FCFA, **par unité** (une ligne `reseller_commissions` par unité,
  unique sur `(order_item_id, unit_index)`). Exemples : 2 500 → 125 / 31 ; 3 000 → 150 / 38 ; 5 000 → 250 / 63 ;
  10 000 → 500 / 125 ; 15 000 → 450 / 113.
- **Cycle de vie** : attribution et commissions PENDING créées à la commande (figées avec la version des
  paramètres) ; crédit au portefeuille **uniquement à la livraison validée** (`DeliveryService`, idempotent) ;
  annulées si la commande est annulée / le paiement échoue ; reprises par une écriture de régularisation
  négative si un retour est approuvé.
- **Portefeuille** : registre `reseller_wallet_transactions` IMMUABLE (trigger PostgreSQL), soldes toujours
  calculés par somme, clé d'idempotence unique par événement, verrou sur le profil pour sérialiser les retraits.
- **Retraits** : minimum 3 000 FCFA, Mixx by Yas ou Moov Money, un seul en cours à la fois, montant réservé
  dès la demande, circuit commun `WithdrawalWorkflow` (préparation support, approbation Super Admin avec MFA),
  frais de 3 % prélevés uniquement au paiement, rejet = libération de la réserve (`/api/admin/resellers/withdrawals/**`).
- **Paramètres** versionnés (`reseller_settings`, `PUT /api/admin/resellers/settings`, permission
  `RESELLERS_SETTINGS` = Super Admin, motif obligatoire) : les commandes déjà créées gardent leur version.
- **Revenus plateforme** : les parts partenaires créditées sont déduites du revenu net (`RevenueService`).
- **Tests** : `ResellerCommissionCalculatorTest` (exemples du guide), `ResellerProgramIntegrationTest` (parcours complet),
  `ResellerScenariosIntegrationTest` (les 34 scénarios d'acceptation du document, section 23, + notifications et
  performance par produit), `ResellerIdempotencyIntegrationTest` (double envoi, requêtes simultanées, plafond de clics),
  `ResellerAccessControlIntegrationTest` (401 sans session, cloisonnement entre partenaires, droits par rôle du
  personnel, paramètres invalides, aucune donnée client exposée).
- **Règles du guide à ne pas contredire** : un retour après crédit ne reprend PAS la commission ; le taux Maplenou
  (5 % / 3 %) n'est jamais montré au partenaire (DTO `PartnerCommissionResponse`, `PartnerSettingsResponse`) ;
  notifications partenaire = vente attribuée, commission créditée, retrait approuvé/payé/rejeté, rien d'autre.
- **Statistiques partenaire** : `GET /api/reseller/stats?period=7|30|90` ou `from`/`to`.
- **Hors périmètre / à décider** : paiement automatique des retraits partenaires (virement manuel confirmé par
  le Super Admin pour l'instant), liens profonds natifs mobile (le lien ouvre l'appli web).


## Service client dans l'application mobile (option 3)

Le service client (`../ServiceClient`, développé par l'équipe service client) est branché à l'application Flutter :

- **Connexion sans second mot de passe** : l'application, déjà connectée à Maplenou, échange son jeton contre un
  jeton du service client (`POST /api/v1/auth/maplenou/exchange`, côté `ServiceClient`). Le jeton n'est gardé qu'en
  mémoire. La session Maplenou reste ouverte (elle appartient à l'application).
- **Écrans Flutter** : `service_client_screen.dart` (mes demandes), `service_client_new_ticket_screen.dart`
  (nouvelle demande, numéro de commande pré-rempli depuis le suivi de commande), `service_client_ticket_screen.dart`
  (conversation, réouverture, note), `service_client_notifications_screen.dart`. Accès : Centre d'aide, « Signaler un
  problème » d'une commande, « Aide & Support » du livreur.
- **Envoi idempotent** : chaque message porte un `clientMessageId` conservé tant que l'envoi n'a pas réussi.
- **Notifications** : une notification dont la charge utile contient `source=support` et `ticketId` ouvre la demande.
- **Rôles** : le rôle « Agent support » du back-office Maplenou est agent du service client ; `ADMIN` est administrateur.
- **Pont interne** (`supportbridge`, `/internal/v1/**`) : lecture des commandes, paiements, livraisons, vendeurs,
  remboursements + 4 actions ; actif seulement si `SUPPORT_SERVICE_TOKEN` est défini (même valeur des deux côtés).
- **Variable de compilation Flutter** : `SUPPORT_API_URL` (défaut `https://maplenou-support-api.onrender.com`). Le client ne
  quitte jamais l'application : en cas d'indisponibilité, l'écran propose seulement « Réessayer ».
- **Bascule de l'ancien module** : `SUPPORT_LEGACY_READ_ONLY=true` (Bakend) et `LEGACY_SYNC_ENABLED=true` (service
  client) une fois l'import fait ; ne jamais traiter un ticket aux deux endroits.
- **Vérifié de bout en bout en local** avec les deux serveurs réels : échange de jeton, ticket, réponse de l'équipe,
  idempotence du message, notifications, cloisonnement entre clients, pont interne protégé par le jeton.

### Back-office Maplenou et service client (Super Admin)

Le service client garde **sa propre administration et ses propres rôles** (page « Agents » de son espace) ; le back-office
Maplenou ne les reprend pas. Le Super Admin Maplenou (compte `ADMIN`, reconnu comme administrateur du service client) a :
- le menu **Service client → Ouvrir le service client** : ouvre l'espace du personnel connecté, sans mot de passe
  (jeton Maplenou dans le fragment `/maplenou#token=…`, jamais envoyé à un serveur, effacé de la barre d'adresse) ;
- la page **Service client → Supervision** (lecture seule) : tickets ouverts, sans agent, délais dépassés, activité
  récente, équipe et rôles ; et la **pastille rouge** « tickets sans agent » (toutes les 30 s).
- Variables du back-office : `NEXT_PUBLIC_SUPPORT_API_URL`, `NEXT_PUBLIC_SUPPORT_WEB_URL`. Côté API du service client,
  `CORS_ALLOWED_ORIGINS` doit contenir l'adresse du back-office Maplenou.

### Agents et administrateurs du service client, créés depuis le back-office Maplenou

- **Création** : back-office Maplenou → Personnel → créer un compte (rôle « Agent support et retraits ») : mot de passe
  provisoire comme pour les autres rôles. Un compte « Agent support » est agent du service client automatiquement.
- **Rôle dans le service client** : colonne « Service client » de la page Personnel (Agent, Responsable, Administrateur,
  ou le rôle automatique). Appliqué par numéro de téléphone (`PUT /api/v1/support/admin/staff-roles`) ; effectif à la
  prochaine connexion de la personne. L'administration propre du service client (page « Agents » de son espace) reste.
- **Connexion de l'agent** : `https://maplenou-support-web.onrender.com` avec son **numéro de téléphone** et son mot de
  passe (pas l'email).
- **Première connexion obligatoire d'abord** : le service client refuse (`ONBOARDING_REQUIRED`) un compte du personnel
  qui n'a pas changé son mot de passe provisoire ou, hors Super Admin, activé la MFA — même règle que le back-office
  Maplenou (`StaffOnboardingFilter`). L'agent termine donc sa première connexion dans le back-office Maplenou.

## Mises à jour du 01/12/2026 (commandes, livraison, retours, partenaires)

- **Commandes** : le vendeur a 6 h pour accepter ou refuser une commande payée, puis 24 h pour la préparer ; l'acheteur
  annule librement avant l'acceptation (remboursement intégral) ou demande l'annulation ensuite (examinée par l'admin).
  Les remboursements sont suivis dans « Remboursements acheteurs » ; l'argent est rendu à la main puis marqué remboursé.
- **Livraison** : frais = 300 FCFA + 100 FCFA par km (réglables : DELIVERY_BASE_FEE, DELIVERY_PER_KM_FEE,
  DELIVERY_ROAD_FACTOR) ; zone limitée par DELIVERY_ZONE_RADIUS_KM ; photo de preuve obligatoire ; en cas d'échec le livreur
  indique la cause, attend 15 minutes si l'acheteur est absent, 2 tentatives au maximum.
- **Retours et réclamations** : 3 jours après la livraison, avec photos ; retour réservé à l'Électronique défectueux ;
  contestation du vendeur sous 48 h ; remboursement du prix des produits (sans la livraison).
- **Produits interdits** : blocage à la publication (PROHIBITED_KEYWORDS), bouton « Signaler cette annonce », page admin
  « Annonces signalées » (retirer l'annonce ou classer le signalement).
- **Partenaires revendeurs** : commission calculée sur le prix de base au taux de la catégorie du vendeur ; part du partenaire
  de 25 % ; les promotions ne la réduisent pas ; produits éligibles dès 2 500 FCFA de prix de base.
- **Documents légaux** : consultables dans l'application ; l'âge minimum est de 18 ans (date de naissance à l'inscription).

## Mise à jour des frais V2 (26/12/2026, lancement de janvier 2027)

- **Commission unique de 5 %** pour tous les produits (le prix affiché = prix de base + 5 %, arrondi). Le vendeur reçoit
  toujours son prix de base. Les catégories 1 et 2 ne fixent plus que les frais mensuels (500 / 2 000 FCFA).
- **Frais de service de 150 FCFA par commande**, une seule fois par paiement, payés par l'acheteur et entièrement pour
  Maplenou. Ils apparaissent dans le panier, au paiement et dans le détail de la commande. Ils sont remboursés quand toute
  la commande est annulée (avant acceptation, refus du vendeur, produit indisponible) et jamais pour un retour ou une
  réclamation.
- **Back-office** : page « Commission et frais » (Super Admin) pour modifier le taux et les frais de service, avec motif et
  historique ; le changement ne touche que les nouvelles commandes. Page « Revenus plateforme » : nouvelle source
  « Frais de service ». Page « Vendeurs » : bouton « Corriger la catégorie » (effet au 1er du mois suivant).
- **Mis de côté au lancement** : programme partenaire revendeur (menu masqué) et demande de changement de catégorie par le
  vendeur (il contacte le support).

## Mot de passe oublié par adresse email

- **Inscription** : l'adresse email est demandée (obligatoire dans l'application) et ne peut servir qu'à un seul compte.
- **Mot de passe oublié** : l'utilisateur saisit l'adresse email de son compte, reçoit un code à 6 chiffres à cette adresse
  (valable 10 minutes), le saisit puis choisit un nouveau mot de passe. Le code est haché, limité en essais et à usage
  unique ; toutes les sessions ouvertes sont fermées après le changement.
- **Anciens comptes sans email** : un message à l'ouverture de l'accueil leur propose d'ajouter leur adresse (aussi
  possible depuis « Informations personnelles »). Sans adresse, le service client doit réinitialiser le mot de passe.
- **Configuration du serveur** : l'envoi par email passe par Brevo ; sans `BREVO_ENABLED=true`, `BREVO_API_KEY` et un
  expéditeur vérifié (`BREVO_SENDER_EMAIL`), aucun email ne part (le code est seulement écrit dans les journaux).
- Récupération par SMS : non fournie (nécessiterait un fournisseur de SMS payant).
