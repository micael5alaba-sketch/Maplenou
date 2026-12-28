package com.maplenou.backend.messaging;

import java.util.regex.Pattern;

/**
 * Détection des coordonnées personnelles dans les messages client↔vendeur (§9.3 du cahier des
 * charges) : empêche les transactions hors plateforme en bloquant les numéros de téléphone,
 * emails et mentions de réseaux sociaux/messageries externes.
 */
public final class PersonalDataFilter {

    private static final Pattern PHONE = Pattern.compile("(\\+?\\d[\\s.\\-]?){7,}\\d");
    private static final Pattern EMAIL = Pattern.compile("[\\w.+-]+@[\\w-]+\\.[a-zA-Z]{2,}");
    private static final Pattern SOCIAL_KEYWORDS = Pattern.compile(
            "(?i)\\b(whatsapp|whats app|telegram|instagram|facebook|messenger|tiktok|snapchat|imo)\\b|@[a-zA-Z0-9._]{3,}"
    );

    /**
     * Liens de carte envoyés par le bouton « Envoyer ma position » (Google Maps, OpenStreetMap) : ils contiennent des
     * coordonnées GPS (suites de chiffres) qui ressembleraient à un numéro de téléphone. Retirés avant l'analyse, le
     * reste du message reste filtré.
     */
    private static final Pattern MAP_LINK = Pattern.compile(
            "(?i)https?://(?:www\\.)?(?:google\\.[a-z.]+/maps|maps\\.google\\.[a-z.]+|maps\\.app\\.goo\\.gl|goo\\.gl/maps|openstreetmap\\.org)[^\\s]*");

    private PersonalDataFilter() {
    }

    public static boolean containsPersonalData(String text) {
        if (text == null || text.isBlank()) return false;
        text = MAP_LINK.matcher(text).replaceAll(" ");
        return PHONE.matcher(text).find()
                || EMAIL.matcher(text).find()
                || SOCIAL_KEYWORDS.matcher(text).find();
    }
}
