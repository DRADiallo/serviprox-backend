package com.serviprox.serviprox_backend.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.text.Normalizer;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * ═══════════════════════════════════════════════════════════════════
 * COUCHE 2 → COUCHE 1 : les règles du constat de quantité, telles que
 * le noyau les LIT (il ne les devine jamais d'après le type de service)
 * ═══════════════════════════════════════════════════════════════════
 *
 * Le constat de quantité (la quantité annoncée par le client est remplacée par
 * la quantité réellement constatée par le prestataire) est un mécanisme de
 * Couche 1 : il existe pour tous les services. Ce qui CHANGE selon le service
 * est décrit en Couche 2, dans ConfigurationService.constatQuantite (JSON),
 * copié sur la commande à sa création (Commande.constatQuantite).
 *
 *   pressing   : kg (2 décimales), pièces (entières), forfait ; contenu déclaré contrôlé
 *   réparation : heures (1 décimale), pièces, forfait
 *   soins      : heures (2 décimales), séances, forfait
 *
 * Cette classe ne lit que ce dont le SERVEUR a besoin pour protéger la base :
 *
 *   "actif"                       le service fait-il un constat ? (défaut : oui)
 *   "unites":[{"code","libelle","pluriel","mode","decimales"}]
 *       mode      MESURE (kg, heure…)  | COMPTAGE (pièce : toujours entier)
 *                 | FORFAIT (jamais constaté)
 *       decimales nombre de décimales admis pour une MESURE (défaut : 2)
 *
 * Le vocabulaire (« Après pesée »…) et les contrôles d'affichage ne regardent que
 * l'application : le serveur les ignore.
 *
 * Configuration absente, vide ou illisible → règles NEUTRES : constat actif, toute
 * unité acceptée avec 2 décimales. Aucune méthode ne teste le type de service.
 * Classe sans Spring ni base : testable seule.
 */
public final class ConstatConfig {

    /** Nature d'une unité : mesure (kg, heure), comptage (pièce) ou forfait (non constatable). */
    public enum Mode { MESURE, COMPTAGE, FORFAIT }

    /** Décimales admises pour une mesure quand la configuration n'en dit rien. */
    static final int DECIMALES_NEUTRES = 2;
    private static final int DECIMALES_MAX = 6;

    private static final ObjectMapper MAPPER = new ObjectMapper();

    private static final ConstatConfig NEUTRE = new ConstatConfig(true, List.of());

    /** Une unité de la configuration : tous ses noms (normalisés), sa nature, ses décimales. */
    private record Unite(Set<String> noms, Mode mode, int decimales) {
    }

    private final boolean actif;
    private final List<Unite> unites;

    private ConstatConfig(boolean actif, List<Unite> unites) {
        this.actif = actif;
        this.unites = unites;
    }

    /** Règles neutres : constat actif, aucune unité particulière. */
    public static ConstatConfig parDefaut() {
        return NEUTRE;
    }

    /** Lit le JSON de ConfigurationService.constatQuantite ; ne lève jamais d'exception. */
    public static ConstatConfig depuisJson(String json) {
        if (json == null || json.isBlank()) {
            return NEUTRE;
        }
        JsonNode racine;
        try {
            racine = MAPPER.readTree(json);
        } catch (Exception e) {
            return NEUTRE;
        }
        if (racine == null || !racine.isObject()) {
            return NEUTRE;
        }

        JsonNode a = racine.get("actif");
        boolean actif = (a == null || a.isNull()) || a.asBoolean(true);

        List<Unite> unites = new ArrayList<>();
        JsonNode liste = racine.get("unites");
        if (liste != null && liste.isArray()) {
            for (JsonNode n : liste) {
                if (n == null || !n.isObject()) {
                    continue;
                }
                String code = texte(n.get("code"));
                if (code.isBlank()) {
                    continue;
                }
                Mode mode = lireMode(texte(n.get("mode")));
                Set<String> noms = new LinkedHashSet<>();
                for (String s : new String[]{code, texte(n.get("libelle")), texte(n.get("pluriel"))}) {
                    String k = normaliser(s);
                    if (!k.isEmpty()) {
                        noms.add(k);
                    }
                }
                unites.add(new Unite(noms, mode, lireDecimales(n.get("decimales"), mode)));
            }
        }
        return new ConstatConfig(actif, List.copyOf(unites));
    }

    // ── Ce que le noyau demande ─────────────────────────────────

    /** Le service fait-il un constat de quantité ? */
    public boolean actif() {
        return actif;
    }

    /** Faux pour une unité de nature FORFAIT ; vrai pour toute autre, connue ou non. */
    public boolean constatable(String unite) {
        Unite u = trouver(unite);
        return u == null || u.mode() != Mode.FORFAIT;
    }

    /** Décimales admises pour cette unité (0 pour un comptage ; 2 si l'unité est inconnue). */
    public int decimales(String unite) {
        Unite u = trouver(unite);
        return u == null ? DECIMALES_NEUTRES : u.decimales();
    }

    /** Arrondit la quantité aux décimales de l'unité (moitié vers le haut). */
    public double arrondir(String unite, double quantite) {
        if (!Double.isFinite(quantite)) {
            return quantite;
        }
        return BigDecimal.valueOf(quantite)
                .setScale(decimales(unite), RoundingMode.HALF_UP)
                .doubleValue();
    }

    // ── Outils ──────────────────────────────────────────────────

    private Unite trouver(String unite) {
        String k = normaliser(unite);
        if (k.isEmpty()) {
            return null;
        }
        for (Unite u : unites) {
            if (u.noms().contains(k)) {
                return u;
            }
        }
        return null;
    }

    private static Mode lireMode(String s) {
        String t = s.trim().toUpperCase(Locale.ROOT);
        if (t.equals("COMPTAGE")) {
            return Mode.COMPTAGE;
        }
        if (t.equals("FORFAIT")) {
            return Mode.FORFAIT;
        }
        return Mode.MESURE;
    }

    /** Un comptage et un forfait sont entiers par nature ; une mesure suit la configuration. */
    private static int lireDecimales(JsonNode n, Mode mode) {
        if (mode != Mode.MESURE) {
            return 0;
        }
        if (n != null && n.isIntegralNumber()) {
            int d = n.asInt();
            if (d >= 0 && d <= DECIMALES_MAX) {
                return d;
            }
        }
        return DECIMALES_NEUTRES;
    }

    private static String texte(JsonNode n) {
        return (n == null || n.isNull()) ? "" : n.asText("");
    }

    /** « Pièces » / « PIECE » / « pièce » → « piece » : sans accent, sans casse, espaces réduits. */
    static String normaliser(String s) {
        if (s == null) {
            return "";
        }
        String sansAccent = Normalizer.normalize(s.trim(), Normalizer.Form.NFD).replaceAll("\\p{M}+", "");
        return sansAccent.toLowerCase(Locale.ROOT).replaceAll("\\s+", " ");
    }
}