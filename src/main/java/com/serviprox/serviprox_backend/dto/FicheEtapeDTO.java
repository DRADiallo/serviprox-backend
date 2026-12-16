package com.serviprox.serviprox_backend.dto;

import lombok.Data;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Une fiche d'étape telle que l'application la reçoit : sa définition (champs, libellés,
 * bornes — Couche 2), ce qui a été saisi, et ce que l'appelant a le droit d'en faire.
 *
 *   atteinte / passee   où en est la commande par rapport à l'étape de la fiche
 *   remplie             une saisie existe
 *   modifiable          l'appelant peut la remplir ou la corriger maintenant
 *   bloqueMaintenant    la fiche est obligatoire et empêche de quitter l'étape en cours
 *   valeursInitiales    valeurs proposées d'avance (reprises d'une autre fiche), jamais enregistrées
 */
@Data
public class FicheEtapeDTO {

    private Long commandeId;
    private String code;
    private String etape;
    private String titre;
    private String description;
    private String icone;
    private String couleur;
    /** Qui doit la remplir : CLIENT, PRESTATAIRE ou AGENT. */
    private String acteur;
    private boolean bloquante;
    /** Type de la photo associée (TypePreuve) ou null. */
    private String preuve;
    private boolean preuveObligatoire;
    private boolean preuveFournie;

    private List<ChampDTO> champs = new ArrayList<>();
    private Map<String, Object> valeurs = new LinkedHashMap<>();
    private Map<String, Object> valeursInitiales = new LinkedHashMap<>();

    private boolean remplie;
    private boolean atteinte;
    private boolean passee;
    private boolean modifiable;
    private boolean bloqueMaintenant;

    /** Qui a rempli la fiche : rôle et numéro. */
    private String auteurRole;
    private Long auteurId;
    private LocalDateTime dateMiseAJour;

    /** Un champ de la fiche. */
    @Data
    public static class ChampDTO {
        private String code;
        private String label;
        /** TEXT, NUMBER, LIST, BOOL, DATE, TIME, DUREE ou NOTE. */
        private String type;
        private boolean requis;
        private List<String> valeurs = new ArrayList<>();
        private String unite;
        private Double min;
        private Double max;
        private boolean entier;
        private int lignes;
        private String aide;
        private List<String> adresseSi = new ArrayList<>();
        private boolean futur;
        private int pas;
    }

    /** Une fiche qui empêche de quitter l'étape. */
    @Data
    public static class FicheRefDTO {
        private String code;
        private String titre;
        private String acteur;
    }

    /**
     * Peut-on quitter l'étape en cours ?
     *   bloque  au moins une fiche obligatoire manque
     *   dur     l'appelant doit la remplir lui-même : l'application l'arrête
     *           (sinon elle demande seulement « Continuer quand même ? »)
     */
    @Data
    public static class BlocageDTO {
        private boolean bloque;
        private boolean dur;
        private String message;
        private List<FicheRefDTO> fiches = new ArrayList<>();
    }

    /** Un créneau de l'agenda du prestataire. */
    @Data
    public static class RendezVousDTO {
        private Long commandeId;
        private String ficheCode;
        private String titre;
        /** CONFIRME (saisi par le prestataire) ou DEMANDE (souhait du client, pas encore confirmé). */
        private String statut;
        /** aaaa-mm-jj */
        private String date;
        /** hh:mm */
        private String debut;
        /** hh:mm (peut être le lendemain : voir dureeMinutes) */
        private String fin;
        private int dureeMinutes;
        private String client;
        private String statutCommande;
    }
}