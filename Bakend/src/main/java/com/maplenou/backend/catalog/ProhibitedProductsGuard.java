package com.maplenou.backend.catalog;

import com.maplenou.backend.common.exception.ApiException;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;

import java.text.Normalizer;
import java.util.Arrays;
import java.util.List;
import java.util.regex.Pattern;

/**
 * Blocage automatique des annonces dont le nom ou la description contiennent un terme de la
 * politique des produits interdits. Liste configurable (PROHIBITED_KEYWORDS, séparés par des virgules) ;
 * ce n'est qu'un premier filtre, la modération par signalement et par l'admin reste nécessaire.
 */
@Component
public class ProhibitedProductsGuard {

    private final List<Pattern> patterns;

    public ProhibitedProductsGuard(@Value("${app.catalog.prohibited-keywords:}") String keywords) {
        this.patterns = Arrays.stream(keywords.split(","))
                .map(String::trim).filter(k -> !k.isEmpty())
                .map(k -> Pattern.compile("\\b" + Pattern.quote(normalize(k)) + "\\b"))
                .toList();
    }

    public void check(String name, String description) {
        String text = normalize((name == null ? "" : name) + " " + (description == null ? "" : description));
        for (Pattern p : patterns) {
            if (p.matcher(text).find()) {
                throw new ApiException(HttpStatus.BAD_REQUEST,
                        "Cette annonce contient un produit interdit sur Maplenou. Consultez la politique des produits interdits.");
            }
        }
    }

    private static String normalize(String s) {
        return Normalizer.normalize(s.toLowerCase(), Normalizer.Form.NFD).replaceAll("\\p{M}", "");
    }
}
