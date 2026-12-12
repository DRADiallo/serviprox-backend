package com.serviprox.serviprox_backend.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.serviprox.serviprox_backend.entity.Commande;
import com.serviprox.serviprox_backend.entity.LigneCommande;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * ═══════════════════════════════════════════════════════════════════
 * CONSTAT DE QUANTITÉ — la quantité constatée devient la quantité facturée
 * (mécanisme de COUCHE 1 : identique pour tous les services)
 * ═══════════════════════════════════════════════════════════════════
 *
 * Le client annonce « lavage et repassage : 4 kg ». À la remise, le prestataire
 * constate (par une pesée pour un pressing, une durée pour des soins, un comptage
 * pour une réparation…) : 5,2 kg. C'est cette quantité qui est facturée, donc
 * c'est elle que la base doit contenir dans la ligne de commande.
 *
 *   quantite          → quantité CONSTATÉE (celle qui est facturée)
 *   quantiteDeclaree  → quantité ANNONCÉE par le client, conservée seulement
 *                       quand la ligne a été corrigée (null = jamais corrigée)
 *   montantLigne      → quantite × prixUnitaire (recalculé par la ligne)
 *
 * Ce qui change selon le service n'est PAS ici. C'est lu dans la Couche 2 :
 * la commande porte une copie de ConfigurationService.constatQuantite
 * (Commande.constatQuantite, figée à la création, comme etapesEffectives).
 * ConstatConfig en extrait les règles dont le serveur a besoin :
 *
 *   • "actif": false            → le service ne fait pas de constat : rien n'est appliqué
 *   • unité de nature FORFAIT   → jamais constatée (la ligne garde sa quantité)
 *   • décimales de l'unité      → la quantité constatée est arrondie en conséquence
 *                                 (kg : 2, pièce : 0…) ; arrondie à 0 → ignorée
 *
 * Source des quantités : le paramètre detailPrix de PUT /commande/{id}/fixer-prix
 * (celui que l'application envoie déjà, enregistré dans Commande.detailPrixReel) :
 *
 *   {"motif":"Après pesée — lavage et repassage : 5,2 kg (annoncé : 4 kg).",
 *    "montantInitial":1400, "montantFacture":1820,
 *    "lignes":[{"typePrestation":"lavage et repassage","unite":"kg",
 *               "quantiteDeclaree":4.0,"quantiteReelle":5.2,"prixUnitaire":350.0}]}
 *
 *   • ligne citée dans "lignes"         → quantite = quantiteReelle
 *   • ligne corrigée avant et non citée → retour à la quantité annoncée
 *     (le prestataire a rouvert le bilan et est revenu à l'annoncé)
 *   • toute autre ligne                  → inchangée
 *
 * Aucune méthode ne regarde le type de service : ZÉRO if(typeService).
 * Classe volontairement sans Spring : un JSON absent, mal formé ou sans « lignes »
 * ne change rien et ne fait jamais échouer la fixation du prix.
 */
public final class ConstatLignes {

    private static final ObjectMapper MAPPER = new ObjectMapper();

    /** En dessous de cet écart (en unités), deux quantités sont considérées égales. */
    private static final double EPSILON = 0.0005;

    private ConstatLignes() {
    }

    /**
     * Applique les quantités constatées aux lignes de la commande.
     *
     * @param commande       commande dont on corrige les lignes (modifiée en place) ;
     *                       ses règles de constat sont lues dans commande.getConstatQuantite()
     * @param detailPrixJson valeur de detailPrix reçue par /fixer-prix (peut être null)
     * @return nombre de lignes dont la quantité a changé
     */
    public static int appliquer(Commande commande, String detailPrixJson) {
        if (commande == null || commande.getLignesCommande() == null) {
            return 0;
        }

        ConstatConfig regles = ConstatConfig.depuisJson(commande.getConstatQuantite());
        if (!regles.actif()) {
            return 0; // service sans constat : les lignes restent telles que commandées
        }

        List<Constatee> constatees = lireConstatees(detailPrixJson);
        int modifiees = 0;

        for (LigneCommande ligne : commande.getLignesCommande()) {
            if (ligne == null || ligne.getQuantite() == null) {
                continue;
            }

            // Quantité annoncée : la colonne si la ligne a déjà été corrigée,
            // sinon la quantité actuelle (jamais corrigée = annoncée).
            double annoncee = ligne.getQuantiteDeclaree() != null
                    ? ligne.getQuantiteDeclaree()
                    : ligne.getQuantite();

            Double constatee = retenir(regles, prendre(constatees, ligne.getTypePrestation()), ligne);
            double cible = constatee != null ? constatee : annoncee;

            if (!memeQuantite(ligne.getQuantite(), cible)) {
                ligne.setQuantite(cible);
                ligne.calculerMontant();
                modifiees++;
            }
            // Renseignée seulement tant que la ligne diffère de ce qui était annoncé.
            ligne.setQuantiteDeclaree(memeQuantite(cible, annoncee) ? null : annoncee);
        }
        return modifiees;
    }

    /**
     * Passe la quantité citée par les règles de la Couche 2.
     * null = rien à appliquer pour cette ligne (non citée, forfait, ou quantité nulle une fois arrondie).
     */
    private static Double retenir(ConstatConfig regles, Constatee citee, LigneCommande ligne) {
        if (citee == null) {
            return null;
        }
        String unite = (citee.unite() != null && !citee.unite().isBlank())
                ? citee.unite()
                : ligne.getUnite();
        if (!regles.constatable(unite)) {
            return null;
        }
        double q = regles.arrondir(unite, citee.quantite());
        return q > 0 ? q : null;
    }

    // ── Lecture du JSON ─────────────────────────────────────────

    /** Une prestation constatée : nom normalisé, quantité constatée (> 0), unité choisie (peut être vide). */
    private record Constatee(String nom, double quantite, String unite) {
    }

    private static List<Constatee> lireConstatees(String json) {
        List<Constatee> resultat = new ArrayList<>();
        if (json == null || json.isBlank()) {
            return resultat;
        }

        JsonNode racine;
        try {
            racine = MAPPER.readTree(json);
        } catch (Exception e) {
            return resultat; // texte libre (ancien format) : rien à appliquer
        }
        if (racine == null || !racine.isObject()) {
            return resultat;
        }

        JsonNode lignes = racine.get("lignes");
        if (lignes == null || !lignes.isArray()) {
            return resultat;
        }

        for (JsonNode n : lignes) {
            if (n == null || !n.isObject()) {
                continue;
            }
            String nom = normaliser(texte(n.get("typePrestation")));
            Double quantite = nombre(n.get("quantiteReelle"));
            if (nom.isEmpty() || quantite == null || !(quantite > 0)) {
                continue;
            }
            resultat.add(new Constatee(nom, quantite, texte(n.get("unite")).trim()));
        }
        return resultat;
    }

    /** Retire et renvoie la première quantité constatée pour ce service (null si aucune). */
    private static Constatee prendre(List<Constatee> constatees, String typePrestation) {
        String nom = normaliser(typePrestation);
        for (int i = 0; i < constatees.size(); i++) {
            if (constatees.get(i).nom().equals(nom)) {
                return constatees.remove(i);
            }
        }
        return null;
    }

    // ── Outils ──────────────────────────────────────────────────

    private static boolean memeQuantite(double a, double b) {
        return Math.abs(a - b) < EPSILON;
    }

    private static String texte(JsonNode n) {
        return (n == null || n.isNull()) ? "" : n.asText("");
    }

    /** Nombre JSON, ou texte « 5,2 » / « 5.2 » ; null si illisible ou non fini. */
    private static Double nombre(JsonNode n) {
        if (n == null || n.isNull()) {
            return null;
        }
        double v;
        if (n.isNumber()) {
            v = n.asDouble();
        } else if (n.isTextual()) {
            try {
                v = Double.parseDouble(n.asText().trim().replace(',', '.'));
            } catch (NumberFormatException e) {
                return null;
            }
        } else {
            return null;
        }
        return Double.isFinite(v) ? v : null;
    }

    private static String normaliser(String s) {
        return s == null ? "" : s.trim().toLowerCase(Locale.ROOT).replaceAll("\\s+", " ");
    }
}