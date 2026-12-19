package com.serviprox.serviprox_backend.service;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

import java.util.List;
import java.util.Locale;
import java.util.Optional;

/**
 * ════════════════════════════════════════════════════════════
 * COUCHE 1 — « le client choisit la livraison AVANT de payer »
 * ════════════════════════════════════════════════════════════
 *
 * Le déroulé, pour un service qui propose la livraison à domicile :
 *
 *   1. la commande arrive au paiement (ATTENTE_PAIEMENT) ;
 *   2. le client choisit : être livré à domicile, ou venir récupérer sa commande ;
 *   3. il paie ;
 *        • livraison choisie → la commande passe à l'étape qui suit le paiement (la livraison) ;
 *          le prestataire confie la livraison à un agent, l'agent livre ;
 *        • retrait choisi → la commande est clôturée, comme avant ;
 *   4. une fois la commande remise, le CLIENT vérifie : « tout est conforme » confirme la réception
 *      (la commande n'est pas encore clôturée), « un problème » ouvre un litige ;
 *   5. le PRESTATAIRE clôture ensuite la commande, une fois son paiement reçu ET la réception confirmée par le
 *      client (bouton « Clôturer la commande » : LivraisonClientService.cloturerParLePrestataire).
 *      Les routes générales d'avancement (avancer, statut) restent fermées à cette clôture : il n'y a qu'une porte,
 *      et elle vérifie qui appelle, que le paiement est encaissé et que le client a confirmé.
 *
 * Cette classe ne connaît AUCUN service (ni pressing, ni réparation, ni soins) :
 *   • quelle mission est « au choix du client », et avec quelles phrases, c'est la CONFIGURATION du service
 *     (ConfigurationService.missionsAgent : "optionClient": true, "questionClient", "reponseOui", "reponseNon") ;
 *   • quelle étape suit le paiement, c'est le SNAPSHOT des étapes de la commande (Commande.etapesEffectives) :
 *     un service dont aucune étape ne suit le paiement n'a simplement pas ce choix.
 * Ici, on lit seulement ces deux informations et on applique les règles.
 *
 * Classe sans Spring ni base de données : testable seule.
 */
public final class LivraisonClient {

    public static final String ATTENTE_PAIEMENT = "ATTENTE_PAIEMENT";
    public static final String CLOTUREE = "CLOTUREE";

    /** Aucune mission de livraison n'a encore été confiée à un agent. */
    public static final String AUCUNE = "AUCUNE";

    /**
     * Dit pourquoi les routes générales (avancer, statut) refusent de clôturer une commande à livrer, et où aller :
     * le client confirme d'abord la réception, puis le prestataire utilise « Clôturer la commande ».
     */
    public static final String MESSAGE_CLOTURE_RESERVEE =
            "Livraison à domicile demandée : la commande se clôture une fois que le client a confirmé la réception,"
                    + " avec le bouton « Clôturer la commande » du prestataire.";

    /** Dit pourquoi le prestataire ne peut pas encore clôturer : rien n'est encaissé. */
    public static final String MESSAGE_PAIEMENT_NON_RECU =
            "Le paiement n'est pas encore reçu : la commande ne peut être clôturée qu'après le paiement.";

    /** Dit pourquoi le prestataire ne peut pas encore clôturer : le client n'a pas confirmé avoir reçu sa commande. */
    public static final String MESSAGE_RECEPTION_NON_CONFIRMEE =
            "Le client n'a pas encore confirmé avoir reçu sa commande : vous pourrez la clôturer dès qu'il l'aura fait.";

    /** Dit pourquoi on ne peut pas repasser une commande en livraison au paiement. */
    public static final String MESSAGE_DEJA_PAYEE =
            "Le paiement de cette commande est déjà enregistré : elle est en cours de livraison.";

    private static final int MAX_TEXTE = 200;
    private static final ObjectMapper MAPPER = new ObjectMapper();

    /** Les états universels (Couche 1) : ce ne sont jamais des étapes de livraison. */
    private static final List<String> UNIVERSELS =
            List.of("CREE", "CONFIRMEE", "EN_COURS", "ATTENTE_PAIEMENT", "CLOTUREE", "ANNULEE", "LITIGE");

    // Phrases de secours : utilisées seulement si la configuration n'en donne pas
    private static final String QUESTION_DEFAUT = "Souhaitez-vous être livré à domicile ?";
    private static final String OUI_DEFAUT = "Oui, livrez-moi";
    private static final String NON_DEFAUT = "Non, je viendrai récupérer ma commande";

    private LivraisonClient() {
    }

    /** La mission « au choix du client » et les phrases à lui montrer. */
    public record Option(String code, String question, String reponseOui, String reponseNon) {
    }

    /** Ce qui s'est passé jusqu'ici ; sert à écrire la phrase à afficher. */
    public record Situation(String statutCommande, boolean paiementEnregistre, Boolean livraisonDemandee,
                            boolean enLivraison, String statutMission, String nomAgent,
                            boolean receptionConfirmee) {

        /** Le client n'a pas confirmé la réception (la forme d'origine, et le cas le plus courant). */
        public Situation(String statutCommande, boolean paiementEnregistre, Boolean livraisonDemandee,
                         boolean enLivraison, String statutMission, String nomAgent) {
            this(statutCommande, paiementEnregistre, livraisonDemandee, enLivraison, statutMission, nomAgent, false);
        }
    }

    // ═══════════════════════════════════════════════════════════
    // Ce que la configuration et la commande disent
    // ═══════════════════════════════════════════════════════════

    /**
     * La mission que le client peut choisir (ou non), lue dans ConfigurationService.missionsAgent ;
     * vide si aucune mission n'a "optionClient": true. Ne lève jamais d'exception.
     */
    public static Optional<Option> option(String missionsAgentJson) {
        if (missionsAgentJson == null || missionsAgentJson.isBlank()) {
            return Optional.empty();
        }
        try {
            JsonNode racine = MAPPER.readTree(missionsAgentJson);
            JsonNode liste = racine.isArray() ? racine : racine.path("missions");
            if (!liste.isArray()) {
                return Optional.empty();
            }
            for (JsonNode n : liste) {
                if (n == null || !n.isObject() || !n.path("optionClient").asBoolean(false)) {
                    continue;
                }
                String code = MissionConfig.normaliserCode(texte(n, "code"));
                if (code == null) {
                    continue;
                }
                return Optional.of(new Option(
                        code,
                        ou(texte(n, "questionClient"), QUESTION_DEFAUT),
                        ou(texte(n, "reponseOui"), OUI_DEFAUT),
                        ou(texte(n, "reponseNon"), NON_DEFAUT)));
            }
            return Optional.empty();
        } catch (Exception e) {
            return Optional.empty();
        }
    }

    /**
     * L'étape métier qui suit ATTENTE_PAIEMENT dans les étapes de la commande (ex. « livraison ») ;
     * null si rien ne suit le paiement (la commande est clôturée dès qu'il est fait) ou si la liste est illisible.
     */
    public static String etapeApresPaiement(String etapesEffectivesJson) {
        if (etapesEffectivesJson == null || etapesEffectivesJson.isBlank()) {
            return null;
        }
        try {
            return etapeApresPaiement(MAPPER.readValue(etapesEffectivesJson, new TypeReference<List<String>>() {
            }));
        } catch (Exception e) {
            return null;
        }
    }

    public static String etapeApresPaiement(List<String> etapes) {
        if (etapes == null) {
            return null;
        }
        int i = etapes.indexOf(ATTENTE_PAIEMENT);
        if (i < 0 || i + 1 >= etapes.size()) {
            return null;
        }
        String suivante = etapes.get(i + 1);
        if (suivante == null || suivante.isBlank() || estUniversel(suivante)) {
            return null;
        }
        return suivante.trim();
    }

    /**
     * Le choix existe-t-il pour cette commande ?
     * Oui si le service le propose (option), si une étape suit le paiement, et si le prestataire ne travaille pas
     * explicitement « sans agent » (avecAgent = false). avecAgent null : on ne s'oppose pas.
     */
    public static boolean possible(Option option, String etapeApresPaiement, Boolean avecAgent) {
        return option != null
                && etapeApresPaiement != null && !etapeApresPaiement.isBlank()
                && !Boolean.FALSE.equals(avecAgent);
    }

    /** Le client a-t-il demandé la livraison, et y a-t-il une étape de livraison à atteindre après le paiement ? */
    public static boolean livraisonPrevue(Boolean livraisonDemandee, String etapesEffectivesJson) {
        return Boolean.TRUE.equals(livraisonDemandee) && etapeApresPaiement(etapesEffectivesJson) != null;
    }

    /**
     * Vrai si passer à « prochaine » reviendrait à clôturer une commande dont le client attend sa livraison :
     * les routes générales la refusent ; elle se clôture avec la route dédiée du prestataire, une fois que le
     * client a confirmé la réception (voir refusCloturePrestataire).
     */
    public static boolean clotureReserveeAuClient(Boolean livraisonDemandee, String prochaine) {
        return Boolean.TRUE.equals(livraisonDemandee) && CLOTUREE.equalsIgnoreCase(prochaine == null ? "" : prochaine.trim());
    }

    /**
     * Vrai si repasser au paiement n'a plus de sens : le client a demandé la livraison et la commande est déjà
     * payée (EN_COURS). Une commande qui part en livraison ne retourne jamais à ATTENTE_PAIEMENT.
     */
    public static boolean retourAuPaiementInterdit(Boolean livraisonDemandee, String statutActuel, String nouveauStatut) {
        return Boolean.TRUE.equals(livraisonDemandee)
                && "EN_COURS".equalsIgnoreCase(statutActuel == null ? "" : statutActuel.trim())
                && ATTENTE_PAIEMENT.equalsIgnoreCase(nouveauStatut == null ? "" : nouveauStatut.trim());
    }

    // ═══════════════════════════════════════════════════════════
    // La clôture par le prestataire, après la confirmation du client
    // ═══════════════════════════════════════════════════════════

    /**
     * Pourquoi le prestataire ne peut PAS clôturer cette commande maintenant ; null s'il le peut.
     *
     * Règle : une commande en livraison à domicile se clôture en deux temps. Le client vérifie sa commande et
     * confirme la réception (« tout est conforme ») ; le prestataire, son paiement reçu, la clôture ensuite. Le
     * prestataire ne peut donc PAS clôturer avant que le client ait confirmé.
     *
     * @param statutCommande     statut universel de la commande (CLOTUREE, ANNULEE, LITIGE, EN_COURS…)
     * @param enLivraison        la commande est en cours de livraison à domicile (EN_COURS, étape de livraison)
     * @param paiementRecu       le paiement est encaissé (en ligne, ou espèces confirmées par le prestataire)
     * @param receptionConfirmee le client a confirmé avoir reçu et vérifié sa commande
     */
    public static String refusCloturePrestataire(String statutCommande, boolean enLivraison, boolean paiementRecu,
                                                 boolean receptionConfirmee) {
        String statut = statutCommande == null ? "" : statutCommande.trim().toUpperCase(Locale.ROOT);
        if (CLOTUREE.equals(statut)) {
            return "La commande est déjà clôturée.";
        }
        if ("ANNULEE".equals(statut)) {
            return "La commande est annulée : elle ne peut pas être clôturée.";
        }
        if ("LITIGE".equals(statut)) {
            return "Un litige est ouvert sur cette commande : il se règle depuis le litige.";
        }
        if (ATTENTE_PAIEMENT.equals(statut)) {
            return MESSAGE_PAIEMENT_NON_RECU;
        }
        if (!enLivraison || !"EN_COURS".equals(statut)) {
            return "Cette commande n'est pas en cours de livraison à domicile.";
        }
        if (!paiementRecu) {
            return MESSAGE_PAIEMENT_NON_RECU;
        }
        if (!receptionConfirmee) {
            return MESSAGE_RECEPTION_NON_CONFIRMEE;
        }
        return null;
    }

    // ═══════════════════════════════════════════════════════════
    // Les phrases
    // ═══════════════════════════════════════════════════════════

    /**
     * La phrase à afficher, en français, pour le client (pourLeClient = true) ou pour le prestataire.
     * null quand il n'y a rien à dire.
     */
    public static String message(Situation s, boolean pourLeClient) {
        if (s == null) {
            return null;
        }
        if (ATTENTE_PAIEMENT.equals(s.statutCommande())) {
            return messageAvantPaiement(s, pourLeClient);
        }
        if (s.enLivraison()) {
            return messagePendantLivraison(s, pourLeClient);
        }
        return null;
    }

    private static String messageAvantPaiement(Situation s, boolean pourLeClient) {
        Boolean demandee = s.livraisonDemandee();
        if (s.paiementEnregistre()) {
            if (pourLeClient) {
                return Boolean.TRUE.equals(demandee)
                        ? "Votre paiement attend la confirmation du prestataire. Ensuite, votre commande sera livrée."
                        : "Votre paiement attend la confirmation du prestataire.";
            }
            return Boolean.TRUE.equals(demandee)
                    ? "Le client a choisi la livraison à domicile. Confirmez le paiement : la livraison pourra alors commencer."
                    : null;
        }
        if (demandee == null) {
            return pourLeClient
                    ? "Avant de payer, dites-nous comment vous voulez recevoir votre commande."
                    : "Le client n'a pas encore choisi entre la livraison à domicile et le retrait.";
        }
        if (demandee) {
            return pourLeClient
                    ? "Livraison à domicile choisie : elle aura lieu après votre paiement."
                    : "Le client a choisi la livraison à domicile : confiez-la à un agent après son paiement.";
        }
        return pourLeClient
                ? "Vous viendrez récupérer votre commande : pas de livraison."
                : "Le client viendra récupérer sa commande : pas de livraison.";
    }

    private static String messagePendantLivraison(Situation s, boolean pourLeClient) {
        if (s.receptionConfirmee()) {
            return pourLeClient
                    ? "Vous avez confirmé la réception de votre commande. Le prestataire va la clôturer. Merci !"
                    : "Le client a confirmé avoir bien reçu sa commande : tout est conforme. Vous pouvez la clôturer.";
        }
        String statut = s.statutMission() == null ? AUCUNE : s.statutMission();
        String agent = s.nomAgent() == null || s.nomAgent().isBlank() ? "L'agent" : s.nomAgent().trim();
        switch (statut) {
            case MissionProgression.EN_ATTENTE:
                return pourLeClient
                        ? "La livraison est confiée à " + agent + ". En attente de sa réponse."
                        : agent + " n'a pas encore répondu à la mission de livraison.";
            case MissionProgression.CONFIRMEE:
                return pourLeClient
                        ? agent + " a accepté la livraison de votre commande."
                        : agent + " a accepté la mission de livraison.";
            case MissionProgression.EN_COURS:
                return pourLeClient
                        ? agent + " est en train de livrer votre commande."
                        : agent + " est en train de livrer la commande.";
            case MissionProgression.TERMINEE:
                return pourLeClient
                        ? agent + " indique avoir remis votre commande. Vérifiez qu'elle est complète et en bon état,"
                        + " puis confirmez la réception."
                        : "Livraison terminée par " + agent + ". Vous pourrez clôturer la commande quand le client"
                        + " aura confirmé la réception.";
            case MissionProgression.REFUSEE:
                return pourLeClient
                        ? "L'agent n'a pas pu prendre la livraison. Le prestataire va en confier une autre."
                        : "L'agent a refusé la livraison : confiez-la à un autre agent.";
            default:
                return pourLeClient
                        ? "Paiement reçu. Le prestataire va confier la livraison à un agent."
                        : "Paiement reçu. Confiez la livraison à un agent.";
        }
    }

    // ═══════════════════════════════════════════════════════════
    // Petits outils
    // ═══════════════════════════════════════════════════════════

    private static boolean estUniversel(String etape) {
        return UNIVERSELS.contains(etape.trim().toUpperCase(Locale.ROOT));
    }

    private static String texte(JsonNode n, String cle) {
        JsonNode v = n.path(cle);
        if (v.isMissingNode() || v.isNull() || v.isContainerNode()) {
            return "";
        }
        String t = v.asText("").trim();
        return t.length() > MAX_TEXTE ? t.substring(0, MAX_TEXTE).trim() : t;
    }

    private static String ou(String valeur, String defaut) {
        return valeur == null || valeur.isBlank() ? defaut : valeur;
    }
}