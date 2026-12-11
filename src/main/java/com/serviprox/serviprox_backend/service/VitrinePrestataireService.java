package com.serviprox.serviprox_backend.service;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * ═══════════════════════════════════════════════════════════════════
 * VITRINE PRESTATAIRE — ce que le client voit dans la liste
 * ═══════════════════════════════════════════════════════════════════
 *
 * Principe du mémoire (Couche 2) : rien n'est écrit en dur.
 * Chaque information de la carte est DÉRIVÉE de ce que le prestataire
 * a lui-même saisi dans « Configurer mon service » :
 *
 *   options activées      → étiquettes  (Express / Domicile / Atelier)
 *   prestations + prix    → « À partir de X FCFA »
 *   nom commercial vide   → prénom + nom du compte
 *
 * Aucune méthode ne regarde le type de service : ZÉRO if(typeService).
 * Classe volontairement sans Spring ni base de données : elle se teste
 * seule et ne peut pas planter une requête si le JSON est mal formé
 * (toute erreur de lecture donne simplement « inconnu »).
 */
public final class VitrinePrestataireService {

    private static final ObjectMapper MAPPER = new ObjectMapper();

    private VitrinePrestataireService() {
    }

    /**
     * Prix le plus bas (strictement positif) parmi les prestations saisies.
     *
     * @param prestationsJson contenu de ConfigPrestataire.prestationsAjoutees,
     *                        ex : [{"nom":"Chemise","prix":300.0,"unite":"pièce"}]
     * @return le prix minimum, ou null si aucune prestation n'a de prix
     *         (la carte masque alors la ligne « À partir de »).
     */
    public static Double prixMinimal(String prestationsJson) {
        Double min = null;
        for (Map<String, Object> prestation : lireListe(prestationsJson)) {
            Double prix = lirePrix(prestation);
            if (prix != null && prix > 0 && (min == null || prix < min)) {
                min = prix;
            }
        }
        return min;
    }

    /**
     * Étiquettes de la carte, déduites des options activées par le prestataire.
     *
     * @param optionsJson contenu de ConfigPrestataire.optionsActives,
     *                    ex : {"express":true,"collecte":true,"livraison":false}
     *
     *   express                   → « Express »
     *   collecte OU livraison     → « Domicile » (un agent se déplace)
     *   ni collecte ni livraison  → « Atelier »  (le client dépose sur place)
     */
    public static List<String> tags(String optionsJson) {
        Map<String, Object> options = lireObjet(optionsJson);
        boolean express = vrai(options.get("express"));
        boolean domicile = vrai(options.get("collecte")) || vrai(options.get("livraison"));

        List<String> tags = new ArrayList<>();
        if (express) {
            tags.add("Express");
        }
        tags.add(domicile ? "Domicile" : "Atelier");
        return tags;
    }

    /**
     * Nom affiché : le nom commercial s'il est renseigné, sinon « prénom nom »
     * du compte (un prestataire inscrit sans nom commercial ne s'affiche plus « ? »).
     *
     * @return le nom à afficher, ou null si tout est vide
     */
    public static String nomAffichable(String nomCommercial, String prenom, String nom) {
        if (nomCommercial != null && !nomCommercial.isBlank()) {
            return nomCommercial.trim();
        }
        String complet = ((prenom == null ? "" : prenom.trim()) + " "
                + (nom == null ? "" : nom.trim())).trim();
        return complet.isEmpty() ? null : complet;
    }

    // ─────────────────────────────────────────────────────────────────
    // Lecture tolérante du JSON saisi (nombre OU texte numérique, etc.)
    // ─────────────────────────────────────────────────────────────────

    private static Double lirePrix(Map<String, Object> prestation) {
        for (String cle : new String[]{"prix", "prixUnitaire"}) {
            Object brut = prestation.get(cle);
            if (brut instanceof Number) {
                return ((Number) brut).doubleValue();
            }
            if (brut instanceof String) {
                try {
                    return Double.parseDouble(((String) brut).trim().replace(',', '.'));
                } catch (NumberFormatException ignored) {
                    // on essaie la clé suivante
                }
            }
        }
        return null;
    }

    private static boolean vrai(Object valeur) {
        if (valeur instanceof Boolean) {
            return (Boolean) valeur;
        }
        return valeur instanceof String && "true".equalsIgnoreCase(((String) valeur).trim());
    }

    private static Map<String, Object> lireObjet(String json) {
        if (json == null || json.isBlank()) {
            return Map.of();
        }
        try {
            return MAPPER.readValue(json, new TypeReference<Map<String, Object>>() {
            });
        } catch (Exception e) {
            return Map.of();
        }
    }

    private static List<Map<String, Object>> lireListe(String json) {
        if (json == null || json.isBlank()) {
            return List.of();
        }
        try {
            return MAPPER.readValue(json, new TypeReference<List<Map<String, Object>>>() {
            });
        } catch (Exception e) {
            return List.of();
        }
    }
}
