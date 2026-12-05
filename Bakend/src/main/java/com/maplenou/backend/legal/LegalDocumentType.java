package com.maplenou.backend.legal;

/**
 * Documents légaux de la plateforme. Le texte vit dans src/main/resources/legal/{resource}.md ; pour publier une
 * nouvelle version, modifier le fichier ET incrémenter {@code version} : l'application redemande alors l'acceptation.
 */
public enum LegalDocumentType {
    BUYER_TERMS("Conditions Générales d'Utilisation et de Vente (acheteurs)", "cgu-cgv-acheteurs", "1.0", true),
    SELLER_CONTRACT("Contrat vendeur", "contrat-vendeur", "1.1", true),
    RESELLER_CONTRACT("Contrat Partenaire Revendeur", "contrat-revendeur", "1.0", true),
    DELIVERY_AGENT_CONTRACT("Contrat Agent de Livraison", "contrat-agent", "1.0", true),
    PRIVACY_POLICY("Politique de confidentialité", "politique-confidentialite", "1.0", true),
    DELIVERY_POLICY("Politique de livraison", "politique-livraison", "1.0", false),
    RETURN_POLICY("Politique de retour, remboursement et réclamation", "politique-retour", "1.0", false),
    PROHIBITED_PRODUCTS_POLICY("Politique des produits interdits", "produits-interdits", "1.0", false),
    LEGAL_NOTICE("Mentions légales", "mentions-legales", "1.0", false);

    private final String title;
    private final String resource;
    private final String version;
    private final boolean requiresAcceptance;

    LegalDocumentType(String title, String resource, String version, boolean requiresAcceptance) {
        this.title = title;
        this.resource = resource;
        this.version = version;
        this.requiresAcceptance = requiresAcceptance;
    }

    public String title() { return title; }
    public String resource() { return resource; }
    public String version() { return version; }
    public boolean requiresAcceptance() { return requiresAcceptance; }
}
