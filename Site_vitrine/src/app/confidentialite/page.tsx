import type { Metadata } from "next";

export const metadata: Metadata = {
  title: "Politique de confidentialité",
  description: "Quelles données personnelles Maplenou collecte, pourquoi, avec qui elles sont partagées et comment exercer vos droits.",
};

const CONTACT = "support@maplenou.app";

/** Politique de confidentialité publique (adresse demandée par Google Play). Texte aligné sur celui de l'application. */
export default function PrivacyPage() {
  return (
    <>
      <section className="page-hero" aria-labelledby="privacy-title">
        <div className="wrap">
          <div className="page-hero-copy">
            <p className="eyebrow">Maplenou</p>
            <h1 id="privacy-title">Politique de confidentialité</h1>
            <p className="lead">
              Cette page explique quelles données personnelles Maplenou collecte, pourquoi, avec qui elles sont partagées,
              combien de temps elles sont conservées et quels sont vos droits. Elle s&apos;applique à tous les utilisateurs de
              l&apos;application et du site : acheteurs, vendeurs, partenaires et agents de livraison.
            </p>
            <p className="small muted">Version du 29 décembre 2026.</p>
          </div>
        </div>
      </section>

      <section className="band">
        <div className="wrap" style={{ maxWidth: 820 }}>
          <h2>1. Responsable du traitement</h2>
          <p>
            Maplenou est exploitée par SOFTWARE SOLUTION FOR AFRICA SARL (SSA SARL), RCCM TG-LFW-01-2026-B12-01660,
            IFU 1002157994, Maison N°43, Rue KEGBEA, Quartier NYEKONAPKOE, Lomé, Togo. Pour toute question sur vos données :{" "}
            <a href={`mailto:${CONTACT}`}>{CONTACT}</a>.
          </p>

          <h2>2. Données collectées</h2>
          <ul>
            <li><strong>Compte</strong> : nom, numéro de téléphone, adresse email (utilisée pour récupérer votre mot de passe), date de naissance (vérification de l&apos;âge minimum de 18 ans), mot de passe (conservé uniquement sous forme chiffrée).</li>
            <li><strong>Commandes et livraison</strong> : produits commandés, adresses de livraison et coordonnées GPS de l&apos;adresse, historique des commandes, annulations, retours et réclamations.</li>
            <li><strong>Paiement</strong> : moyen de paiement choisi et statut du paiement. Les numéros de carte et de mobile money sont traités par le prestataire de paiement et ne sont pas conservés par Maplenou.</li>
            <li><strong>Photographies</strong> : preuve de livraison prise par l&apos;agent, photos jointes aux réclamations, images des produits et des boutiques.</li>
            <li><strong>Localisation</strong> : celle de l&apos;agent de livraison, uniquement pendant une mission ; celle du vendeur pour positionner sa boutique ; celle de l&apos;acheteur uniquement si vous choisissez d&apos;envoyer votre position dans une conversation ou de renseigner votre adresse. Maplenou ne suit pas en permanence la position des acheteurs.</li>
            <li><strong>Messages</strong> échangés via la messagerie de la plateforme et avec le service client.</li>
            <li><strong>Vendeurs et partenaires</strong> : informations de la boutique, numéros de mobile money de versement, historique des gains et retraits.</li>
            <li><strong>Données techniques</strong> : adresse IP (conservée sous forme non directement lisible), type d&apos;appareil, jeton de notification, journaux de sécurité et de connexion.</li>
          </ul>

          <h2>3. Finalités</h2>
          <ul>
            <li>Créer et gérer votre compte, vérifier votre âge, récupérer votre mot de passe par un code envoyé à votre adresse email.</li>
            <li>Traiter les commandes, paiements, livraisons, annulations, retours, réclamations et remboursements.</li>
            <li>Verser les sommes dues aux vendeurs, partenaires et agents.</li>
            <li>Organiser et prouver la livraison.</li>
            <li>Assurer le service client et la messagerie.</li>
            <li>Prévenir la fraude, sécuriser la plateforme et faire respecter nos conditions.</li>
            <li>Respecter nos obligations légales, comptables et fiscales.</li>
            <li>Vous envoyer les notifications de service nécessaires (état de commande, sécurité du compte). Aucun message promotionnel n&apos;est envoyé sans votre consentement.</li>
          </ul>

          <h2>4. Autorisations demandées par l&apos;application</h2>
          <ul>
            <li><strong>Localisation</strong> : pour calculer les frais de livraison, positionner une boutique, envoyer sa position dans le chat, et, pour les agents de livraison, trouver la course la plus proche pendant leur mission.</li>
            <li><strong>Appareil photo et photos</strong> : pour les images de produits, la preuve de livraison et les réclamations.</li>
            <li><strong>Notifications</strong> : pour vous prévenir de l&apos;avancement de vos commandes et de vos messages.</li>
          </ul>

          <h2>5. Partage des données</h2>
          <p>
            Maplenou ne vend pas vos données personnelles. Elles ne sont communiquées qu&apos;aux destinataires qui en ont besoin :
            le vendeur et l&apos;agent de livraison reçoivent uniquement ce qui est nécessaire à la commande en cours ; les
            prestataires techniques agissent pour le compte de Maplenou : paiement (FedaPay), hébergement (Render), stockage
            des images (Cloudinary), notifications (Firebase / Google), envoi des emails (Brevo) ; les autorités
            compétentes lorsque la loi l&apos;exige. Certains prestataires peuvent être situés hors du Togo et offrent des
            garanties de protection suffisantes.
          </p>

          <h2>6. Durée de conservation</h2>
          <p>
            Les données de compte sont conservées tant que le compte est actif, puis le temps nécessaire à la gestion des
            litiges. Les données de commande et de paiement sont conservées pendant la durée exigée par les obligations
            comptables et fiscales. Les photos de preuve et de réclamation sont supprimées une fois les litiges traités. La
            position des agents n&apos;est utilisée que le temps de la mission.
          </p>

          <h2>7. Sécurité</h2>
          <p>
            Mots de passe chiffrés, communications sécurisées (HTTPS), accès limité par rôle, journal des actions sensibles,
            authentification renforcée pour le personnel. En cas de violation de données, Maplenou vous informe ainsi que
            l&apos;autorité compétente lorsque la loi l&apos;exige.
          </p>

          <h2>8. Vos droits et suppression du compte</h2>
          <p>
            Vous disposez d&apos;un droit d&apos;accès, de rectification, d&apos;opposition, de suppression et de portabilité de vos
            données, conformément à la loi n° 2019-014 du 29 octobre 2019 relative à la protection des données à caractère
            personnel au Togo. Pour exporter vos données ou demander la suppression de votre compte, écrivez à{" "}
            <a href={`mailto:${CONTACT}`}>{CONTACT}</a> depuis l&apos;adresse email de votre compte, ou contactez le service
            client depuis l&apos;application. La suppression anonymise votre compte ; les données de commande déjà facturées sont
            conservées sans lien direct avec votre identité lorsque la loi l&apos;impose. Vous pouvez saisir l&apos;Instance de
            protection des données à caractère personnel (IPDCP) pour toute réclamation.
          </p>

          <h2>9. Mineurs</h2>
          <p>
            La plateforme est réservée aux personnes âgées d&apos;au moins 18 ans. Maplenou ne collecte pas sciemment de données
            de personnes plus jeunes ; un compte appartenant à un mineur peut être supprimé.
          </p>

          <h2>10. Mesure d&apos;audience</h2>
          <p>Maplenou n&apos;utilise aucun outil de mesure d&apos;audience ni de publicité. Si un tel outil est ajouté, votre consentement sera demandé au préalable.</p>

          <h2>11. Modifications</h2>
          <p>
            Cette politique peut évoluer. La version en vigueur est toujours celle de cette page. En cas de changement important,
            votre acceptation vous sera de nouveau demandée dans l&apos;application.
          </p>
        </div>
      </section>
    </>
  );
}
