package com.serviprox.serviprox_backend.config;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.serviprox.serviprox_backend.service.FichesConfig;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * ═══════════════════════════════════════════════════════════════════
 * COUCHE 2 — les étapes de départ de la réparation : le retour de l'appareil est une étape « livraison »
 * ═══════════════════════════════════════════════════════════════════
 *
 * Quand une commande est créée, ses étapes sont : CREE, CONFIRMEE, les étapes du prestataire (sinon celles du
 * service), puis CLOTUREE ; ATTENTE_PAIEMENT s'y insère AVANT la première étape dont le nom contient « livraison »,
 * sinon à la fin (voir CommandeService). C'est ce qui fait de la livraison du pressing une étape APRÈS le paiement :
 * le client choisit « livraison » ou « retrait », paie, puis l'agent livre.
 *
 * Pour que la réparation fasse de même (« on me rapporte l'appareil » ou « je viens le chercher »), sa dernière
 * étape doit donc s'appeler « livraison ». Avant le 24/12 elle s'appelait « restitution » : le paiement venait après
 * la restitution, sans choix ni frais de retour.
 *
 *   étapes du service      ["diagnostic","reparation","restitution"]  →  ["diagnostic","reparation","livraison"]
 *   étapes du prestataire  ["DIAGNOSTIC","DEVIS_ENVOYE","EN_REPARATION"]  (proposées par l'écran « Configurer mon service »)
 *                          →  ["DIAGNOSTIC","DEVIS_ENVOYE","EN_REPARATION","EN_LIVRAISON"]
 *
 * Seules ces anciennes listes de départ sont remplacées. Une liste que le prestataire ou l'administrateur a écrite
 * autrement n'est JAMAIS modifiée (il peut ajouter lui-même « EN_LIVRAISON » dans « Configurer mon service »), et
 * une liste qui a déjà une étape de livraison est laissée telle quelle. Les commandes déjà créées gardent leurs étapes.
 *
 * Classe sans Spring ni base de données : testable seule. La mise à jour au démarrage est faite par
 * EtapesRetourInitialiseur.
 */
public final class EtapesDefauts {

    /** Les étapes de départ de la réparation, depuis le 24/12. */
    public static final String REPARATION = "[\"diagnostic\",\"reparation\",\"livraison\"]";

    /** Nom de l'étape de retour dans la liste du SERVICE (minuscules, comme les autres étapes du service). */
    static final String LIVRAISON_SERVICE = "livraison";

    /** Nom de l'étape de retour dans la liste du PRESTATAIRE (majuscules, comme l'écran « Configurer mon service »). */
    static final String LIVRAISON_PRESTATAIRE = "EN_LIVRAISON";

    private static final String SERVICE_REPARATION = "REPARATION";

    /** Les mots qui font d'une étape une étape de livraison (même règle que CommandeService). */
    private static final String MOT_LIVRAISON = "LIVRAISON";

    private static final List<String> ANCIENNES_DU_SERVICE = List.of("DIAGNOSTIC", "REPARATION", "RESTITUTION");
    private static final List<String> ANCIENNES_DE_L_ECRAN = List.of("DIAGNOSTIC", "DEVIS_ENVOYE", "EN_REPARATION");

    private static final ObjectMapper MAPPER = new ObjectMapper();
    private static final TypeReference<List<String>> LISTE_DE_TEXTES = new TypeReference<>() {
    };

    private EtapesDefauts() {
    }

    /**
     * La liste d'étapes à écrire à la place de celle-ci, ou null s'il n'y a rien à changer :
     *   • le service n'est pas la réparation, ou la liste est illisible → null ;
     *   • c'est exactement l'ancienne liste du service (diagnostic, reparation, restitution), en minuscules ou en
     *     majuscules → la restitution devient « livraison » (« EN_LIVRAISON » si la liste est en majuscules) ;
     *   • c'est exactement l'ancienne liste de l'écran (DIAGNOSTIC, DEVIS_ENVOYE, EN_REPARATION) → on y ajoute
     *     « EN_LIVRAISON » ;
     *   • toute autre liste → null : on n'y touche JAMAIS. C'est le cas d'une liste vide, d'une liste qui a déjà une
     *     étape de livraison (donc deuxième appel : rien à faire), et de toute liste écrite par le prestataire ou
     *     l'administrateur.
     */
    public static String aCompleter(String typeService, String etapesJson) {
        List<String> etapes = lire(typeService, etapesJson);
        if (etapes == null) {
            return null;
        }
        List<String> cles = new ArrayList<>();
        for (String e : etapes) {
            cles.add(FichesConfig.cle(e));
        }
        List<String> nouvelle = new ArrayList<>(etapes);
        if (cles.equals(ANCIENNES_DU_SERVICE)) {
            String derniere = etapes.get(etapes.size() - 1);
            nouvelle.set(nouvelle.size() - 1, enMajuscules(derniere) ? LIVRAISON_PRESTATAIRE : LIVRAISON_SERVICE);
        } else if (cles.equals(ANCIENNES_DE_L_ECRAN)) {
            nouvelle.add(LIVRAISON_PRESTATAIRE);
        } else {
            return null;   // aucune des deux anciennes listes : vide, déjà livrée ou écrite à la main
        }
        try {
            return MAPPER.writeValueAsString(nouvelle);
        } catch (com.fasterxml.jackson.core.JsonProcessingException e) {
            return null;
        }
    }

    /**
     * Vrai si c'est une liste de RÉPARATION, lisible, avec au moins une étape, et SANS étape de livraison : le client
     * ne pourra pas choisir qu'on lui rapporte l'appareil. Sert à le dire dans le journal du serveur, pour les listes
     * que la mise à jour n'a pas le droit de modifier.
     */
    public static boolean sansEtapeDeRetour(String typeService, String etapesJson) {
        List<String> etapes = lire(typeService, etapesJson);
        return etapes != null && !etapes.isEmpty() && !aUneEtapeDeLivraison(etapes);
    }

    /** La liste d'étapes si le service est la réparation et si le texte est une liste de textes ; sinon null. */
    private static List<String> lire(String typeService, String etapesJson) {
        if (typeService == null || etapesJson == null || etapesJson.isBlank()) {
            return null;
        }
        if (!SERVICE_REPARATION.equals(FichesConfig.cle(typeService))) {
            return null;
        }
        try {
            List<String> brut = MAPPER.readValue(etapesJson, LISTE_DE_TEXTES);
            if (brut == null) {
                return null;
            }
            List<String> propre = new ArrayList<>();
            for (String e : brut) {
                if (e == null) {
                    return null;
                }
                propre.add(e.trim());
            }
            return propre;
        } catch (java.io.IOException | RuntimeException e) {
            return null;
        }
    }

    private static boolean aUneEtapeDeLivraison(List<String> etapes) {
        for (String e : etapes) {
            if (e.toUpperCase(Locale.ROOT).contains(MOT_LIVRAISON)) {
                return true;
            }
        }
        return false;
    }

    /** « RESTITUTION » : vrai ; « restitution » ou « Restitution » : faux. */
    private static boolean enMajuscules(String texte) {
        return !texte.isEmpty() && texte.equals(texte.toUpperCase(Locale.ROOT));
    }
}