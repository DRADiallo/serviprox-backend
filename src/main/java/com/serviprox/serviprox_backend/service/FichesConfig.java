package com.serviprox.serviprox_backend.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.serviprox.serviprox_backend.enums.TypePreuve;

import java.text.Normalizer;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * ═══════════════════════════════════════════════════════════════════
 * COUCHE 2 → COUCHE 1 : les fiches d'étape, telles que le noyau les LIT
 * ═══════════════════════════════════════════════════════════════════
 *
 * Une FICHE est un mécanisme de Couche 1 : à un moment du déroulement d'une commande
 * (une « étape »), une personne (client, prestataire, agent) remplit un petit formulaire.
 * Ce qui CHANGE d'un service à l'autre est décrit en Couche 2, dans
 * ConfigurationService.fichesEtapes :
 *
 *   réparation : « Votre demande » (appareil, panne, urgence), « Diagnostic », « Compte rendu »,
 *                « Réception de l'appareil » (validée par le client)
 *   soins      : « Votre demande » (soin, date, heure, durée, lieu), « Rendez-vous »,
 *                « Compte rendu de la prestation », « Validation de la fin de prestation »
 *   pressing   : aucune fiche (le constat de quantité et le bilan suffisent)
 *
 * Comme pour les archétypes d'openEHR, la DÉFINITION (les champs, leurs types, leurs bornes)
 * est séparée de la DONNÉE saisie (FicheEtape) : ajouter un service ou un champ = modifier ce
 * JSON, sans toucher au Java ni à Flutter.
 *
 * Format du JSON :
 *
 *   { "fiches": [ {
 *       "code": "DIAGNOSTIC",               identifiant (clé de la fiche pour la commande)
 *       "etape": "diagnostic",              étape du déroulement (« CREE » = à la commande), ou une LISTE
 *                                           de noms équivalents : ["reparation", "EN_REPARATION"]. Casse,
 *                                           accents et séparateurs sont ignorés. Le prestataire choisit
 *                                           librement le nom de ses étapes ; la première de la liste que la
 *                                           commande possède est celle de la fiche.
 *       "titre": "Diagnostic", "description": "…", "icone": "outil", "couleur": "ambre",
 *       "acteur": "PRESTATAIRE",            qui la remplit : CLIENT | PRESTATAIRE | AGENT
 *       "visiblePar": ["CLIENT","PRESTATAIRE"],   qui la voit (l'acteur la voit toujours)
 *       "bloquante": true,                  doit être remplie avant de quitter l'étape
 *       "notifie": "CLIENT", "message": "…",      qui prévenir quand elle est remplie
 *       "preuve": "AVANT_INTERVENTION", "preuveObligatoire": false,   photo associée (TypePreuve)
 *       "agenda": { "date": "dateRdv", "heure": "heureRdv", "duree": "dureeMinutes" },
 *       "champs": [ {
 *           "code": "descriptionPanne",     nom du champ (lettres, chiffres, « _ » ; la casse est gardée)
 *           "label": "Description de la panne",
 *           "type": "TEXT",                 TEXT | NUMBER | LIST | BOOL | DATE | TIME | DUREE | NOTE
 *           "requis": true,
 *           "valeurs": ["Oui", "Non"],      LIST : les choix proposés
 *           "adresseSi": ["Sur site"],      LIST : les choix qui obligent à donner une adresse
 *           "unite": "jours", "min": 0, "max": 365, "entier": true,       NUMBER
 *           "lignes": 3, "aide": "…",       TEXT : hauteur de la zone, texte d'aide
 *           "futur": true,                  DATE : pas de date passée
 *           "pas": 30,                      DUREE : pas du sélecteur, en minutes
 *           "copieDe": "DEMANDE.dateRdv"    valeur de départ reprise d'une autre fiche
 *       } ] } ] }
 *
 * Cette classe est PURE : elle ne dépend ni de Spring ni de la base de données. Elle lit le JSON sans
 * jamais lever d'exception (une configuration abîmée donne « pas de fiche », pas une erreur 500),
 * contrôle les saisies champ par champ et répond aux questions de déroulement (où en est la commande
 * par rapport à l'étape d'une fiche ?).
 */
public final class FichesConfig {

    public static final String ACTEUR_CLIENT = "CLIENT";
    public static final String ACTEUR_PRESTATAIRE = "PRESTATAIRE";
    public static final String ACTEUR_AGENT = "AGENT";

    public static final String ETAPE_CREATION = "CREE";

    public static final int DUREE_PAR_DEFAUT = 60;

    static final int MAX_FICHES = 20;
    static final int MAX_CHAMPS = 25;
    static final int MAX_VALEURS = 40;
    static final int MAX_ETAPES_PAR_FICHE = 6;
    private static final int MAX_CODE = 40;
    private static final int MAX_LIBELLE = 80;
    private static final int MAX_TEXTE = 300;
    private static final int LONGUEUR_LIGNE = 200;
    private static final int LONGUEUR_MULTILIGNE = 1000;
    private static final int LONGUEUR_VALEUR = 80;

    private static final ObjectMapper MAPPER = new ObjectMapper();
    private static final Pattern NON_ALPHANUMERIQUE = Pattern.compile("[^A-Z0-9]+");
    private static final Pattern CLE_VALIDE = Pattern.compile("[a-z0-9_]{1,30}");
    private static final Pattern CODE_CHAMP = Pattern.compile("[A-Za-z][A-Za-z0-9_]{0,39}");
    private static final Pattern ESPACES = Pattern.compile("[ \\t\\u00A0]+");
    private static final Pattern CARACTERES_DE_CONTROLE = Pattern.compile("[\\p{Cntrl}&&[^\\n]]");
    private static final FichesConfig VIDE = new FichesConfig(List.of());

    /** Les types de champ. */
    public enum Type {
        TEXT, NUMBER, LIST, BOOL, DATE, TIME, DUREE, NOTE
    }

    /** Un champ d'une fiche. Les indicateurs facultatifs valent false, les nombres null. */
    public record Champ(String code, String label, Type type, boolean requis, List<String> valeurs,
                        String unite, Double min, Double max, boolean entier, int lignes, String aide,
                        List<String> adresseSi, boolean futur, int pas, String copieDe) {
    }

    /** Où la fiche range une date, une heure et une durée : elle devient un rendez-vous de l'agenda. */
    public record Agenda(String date, String heure, String duree) {
    }

    /** Une fiche : son identité, qui la remplit et la voit, et ses champs dans l'ordre. */
    public record Fiche(String code, List<String> etapes, String titre, String description, String icone,
                        String couleur, String acteur, List<String> visiblePar, boolean bloquante,
                        String notifie, String message, String preuve, boolean preuveObligatoire,
                        Agenda agenda, List<Champ> champs) {

        /** L'étape principale (la première de la liste). */
        public String etape() {
            return etapes.get(0);
        }

        /**
         * L'étape de CETTE commande à laquelle la fiche se rattache : la première des étapes de la fiche
         * (dans l'ordre où elle les cite) que la commande possède. Vide si la commande n'en a aucune :
         * la fiche ne s'applique pas à cette commande.
         */
        public Optional<String> etapeDans(List<String> etapesDeLaCommande) {
            if (etapesDeLaCommande == null) {
                return Optional.empty();
            }
            for (String voulue : etapes) {
                String cle = cle(voulue);
                for (String possedee : etapesDeLaCommande) {
                    if (!cle.isEmpty() && cle.equals(cle(possedee))) {
                        return Optional.of(possedee.trim());
                    }
                }
            }
            return Optional.empty();
        }

        /** Cette personne (CLIENT, PRESTATAIRE, AGENT) voit-elle la fiche ? L'acteur la voit toujours. */
        public boolean visiblePar(String role) {
            return role != null && (acteur.equals(role) || visiblePar.contains(role));
        }

        public Optional<Champ> champ(String codeChamp) {
            if (codeChamp == null) {
                return Optional.empty();
            }
            for (Champ c : champs) {
                if (c.code().equals(codeChamp)) {
                    return Optional.of(c);
                }
            }
            return Optional.empty();
        }
    }

    /** Un créneau : une date, une heure de début et une durée. */
    public record Creneau(LocalDate date, LocalTime debut, int dureeMinutes) {

        public LocalDateTime debutComplet() {
            return LocalDateTime.of(date, debut);
        }

        public LocalDateTime fin() {
            return debutComplet().plusMinutes(dureeMinutes);
        }

        /** Deux créneaux se chevauchent si l'un commence avant que l'autre finisse (fins exclues). */
        public boolean chevauche(Creneau autre) {
            return debutComplet().isBefore(autre.fin()) && autre.debutComplet().isBefore(fin());
        }
    }

    /** Où en est la commande par rapport à l'étape d'une fiche. */
    public record Situation(boolean applicable, boolean atteinte, boolean passee) {
    }

    private final List<Fiche> fiches;

    private FichesConfig(List<Fiche> fiches) {
        this.fiches = fiches;
    }

    /** Aucune fiche configurée. */
    public static FichesConfig parDefaut() {
        return VIDE;
    }

    /** Lit le JSON de ConfigurationService.fichesEtapes ; ne lève jamais d'exception. */
    public static FichesConfig depuisJson(String json) {
        if (json == null || json.isBlank()) {
            return VIDE;
        }
        try {
            JsonNode racine = MAPPER.readTree(json);
            JsonNode liste = racine.isArray() ? racine : racine.path("fiches");
            if (!liste.isArray()) {
                return VIDE;
            }
            Map<String, Fiche> parCode = new LinkedHashMap<>();
            for (JsonNode noeud : liste) {
                if (parCode.size() >= MAX_FICHES) {
                    break;
                }
                Fiche fiche = lireFiche(noeud);
                if (fiche != null) {
                    parCode.putIfAbsent(fiche.code(), fiche);
                }
            }
            return parCode.isEmpty() ? VIDE : new FichesConfig(List.copyOf(parCode.values()));
        } catch (Exception e) {
            return VIDE;
        }
    }

    /** Lit UNE fiche (définition gardée avec une saisie) ; null si elle est inutilisable. */
    public static Fiche depuisJsonUneFiche(String json) {
        if (json == null || json.isBlank()) {
            return null;
        }
        try {
            return lireFiche(MAPPER.readTree(json));
        } catch (Exception e) {
            return null;
        }
    }

    public List<Fiche> fiches() {
        return fiches;
    }

    public boolean estVide() {
        return fiches.isEmpty();
    }

    /** La fiche de ce code (casse ignorée), si elle est configurée. */
    public Optional<Fiche> fiche(String code) {
        String cherche = normaliserCode(code);
        if (cherche == null) {
            return Optional.empty();
        }
        for (Fiche f : fiches) {
            if (f.code().equals(cherche)) {
                return Optional.of(f);
            }
        }
        return Optional.empty();
    }

    /** Les fiches rattachées à cette étape (sous l'un de leurs noms), dans l'ordre de la configuration. */
    public List<Fiche> deLEtape(String etape) {
        List<Fiche> r = new ArrayList<>();
        String cherche = cle(etape);
        if (cherche.isEmpty()) {
            return r;
        }
        for (Fiche f : fiches) {
            for (String nom : f.etapes()) {
                if (cle(nom).equals(cherche)) {
                    r.add(f);
                    break;
                }
            }
        }
        return r;
    }

    // ═══════════════════════════════════════════════════════════════
    // Où en est la commande ?
    // ═══════════════════════════════════════════════════════════════

    /**
     * Position de la commande dans ses étapes : l'étape métier en cours si la commande est
     * EN_COURS, sinon son statut. Même règle que CommandeService.avancer().
     */
    public static String position(String statut, String etapeCourante) {
        boolean enCours = "EN_COURS".equalsIgnoreCase(statut == null ? "" : statut.trim());
        if (enCours && etapeCourante != null && !etapeCourante.isBlank()) {
            return etapeCourante.trim();
        }
        return statut == null ? "" : statut.trim();
    }

    /** Index de l'étape dans la liste (casse, accents et séparateurs ignorés) ; −1 si absente. */
    public static int indexEtape(List<String> etapes, String code) {
        String cherche = cle(code);
        if (etapes == null || cherche.isEmpty()) {
            return -1;
        }
        for (int i = 0; i < etapes.size(); i++) {
            if (cherche.equals(cle(etapes.get(i)))) {
                return i;
            }
        }
        return -1;
    }

    /**
     * La fiche s'applique-t-elle à cette commande (l'une de ses étapes fait partie de celles de la
     * commande) et la commande a-t-elle atteint, ou dépassé, cette étape ?
     */
    public static Situation situation(List<String> etapesDeLaCommande, String position, Fiche fiche) {
        Optional<String> etape = fiche.etapeDans(etapesDeLaCommande);
        if (etape.isEmpty()) {
            return new Situation(false, false, false);
        }
        int iFiche = indexEtape(etapesDeLaCommande, etape.get());
        int iPosition = indexEtape(etapesDeLaCommande, position);
        if (iPosition < 0) {
            return new Situation(true, false, false);
        }
        return new Situation(true, iPosition >= iFiche, iPosition > iFiche);
    }

    // ═══════════════════════════════════════════════════════════════
    // Contrôle d'une saisie
    // ═══════════════════════════════════════════════════════════════

    /**
     * Contrôle et nettoie ce que la personne a saisi. Ne retient que les champs définis ; un champ
     * facultatif vide est simplement absent du résultat.
     *
     * @throws IllegalArgumentException avec un message en français prêt à afficher
     */
    public static Map<String, Object> valider(Fiche fiche, Map<String, Object> saisie, LocalDate aujourdhui) {
        Map<String, Object> brut = saisie != null ? saisie : Map.of();
        Map<String, Object> propre = new LinkedHashMap<>();
        for (Champ c : fiche.champs()) {
            Object valeur = brut.get(c.code());
            Object v = nettoyer(c, valeur, aujourdhui);
            if (v == null) {
                if (c.requis()) {
                    throw new IllegalArgumentException("« " + c.label() + " » est obligatoire");
                }
                continue;
            }
            propre.put(c.code(), v);
        }
        return propre;
    }

    /** Une valeur propre du bon type, ou null si le champ est vide. */
    private static Object nettoyer(Champ c, Object brut, LocalDate aujourdhui) {
        if (brut == null) {
            return null;
        }
        switch (c.type()) {
            case TEXT:
                return nettoyerTexte(c, brut);
            case NUMBER:
                return nettoyerNombre(c, brut);
            case LIST:
                return nettoyerListe(c, brut);
            case BOOL:
                return nettoyerBooleen(c, brut);
            case DATE:
                return nettoyerDate(c, brut, aujourdhui);
            case TIME:
                return nettoyerHeure(c, brut);
            case DUREE:
                return nettoyerDuree(c, brut);
            case NOTE:
                return nettoyerNote(c, brut);
            default:
                return null;
        }
    }

    private static Object nettoyerTexte(Champ c, Object brut) {
        if (brut instanceof Map || brut instanceof Iterable) {
            throw invalide(c);
        }
        String s = CARACTERES_DE_CONTROLE.matcher(brut.toString().replace("\r\n", "\n").replace('\r', '\n'))
                .replaceAll("");
        s = c.lignes() > 1 ? nettoyerLignes(s) : ESPACES.matcher(s.replace('\n', ' ')).replaceAll(" ").trim();
        if (s.isEmpty()) {
            return null;
        }
        int max = c.max() != null ? (int) Math.min(c.max(), LONGUEUR_MULTILIGNE)
                : (c.lignes() > 1 ? LONGUEUR_MULTILIGNE : LONGUEUR_LIGNE);
        if (s.length() > max) {
            throw new IllegalArgumentException("« " + c.label() + " » est trop long (" + max + " caractères au plus)");
        }
        return s;
    }

    private static String nettoyerLignes(String s) {
        StringBuilder sb = new StringBuilder();
        int vides = 0;
        for (String ligne : s.split("\n", -1)) {
            String l = ESPACES.matcher(ligne).replaceAll(" ").trim();
            if (l.isEmpty()) {
                vides++;
                if (vides > 1) {
                    continue;
                }
            } else {
                vides = 0;
            }
            if (sb.length() > 0) {
                sb.append('\n');
            }
            sb.append(l);
        }
        return sb.toString().trim();
    }

    private static Object nettoyerNombre(Champ c, Object brut) {
        Double d = lireNombre(brut);
        if (d == null) {
            if (brut instanceof String && ((String) brut).trim().isEmpty()) {
                return null;
            }
            throw invalide(c);
        }
        if (c.entier() && d != Math.rint(d)) {
            throw new IllegalArgumentException("« " + c.label() + " » doit être un nombre entier");
        }
        verifierBornes(c, d);
        if (d == Math.rint(d) && Math.abs(d) < 1e15) {
            return (long) (double) d;
        }
        return d;
    }

    private static Object nettoyerListe(Champ c, Object brut) {
        if (brut instanceof Map || brut instanceof Iterable) {
            throw invalide(c);
        }
        String s = ESPACES.matcher(brut.toString()).replaceAll(" ").trim();
        if (s.isEmpty()) {
            return null;
        }
        for (String v : c.valeurs()) {
            if (v.equalsIgnoreCase(s)) {
                return v;
            }
        }
        throw new IllegalArgumentException("« " + c.label() + " » : choisissez une des valeurs proposées");
    }

    private static Object nettoyerBooleen(Champ c, Object brut) {
        if (brut instanceof Boolean) {
            return brut;
        }
        String s = brut.toString().trim().toLowerCase(Locale.ROOT);
        if (s.isEmpty()) {
            return null;
        }
        if (s.equals("true") || s.equals("oui") || s.equals("1")) {
            return Boolean.TRUE;
        }
        if (s.equals("false") || s.equals("non") || s.equals("0")) {
            return Boolean.FALSE;
        }
        throw invalide(c);
    }

    private static Object nettoyerDate(Champ c, Object brut, LocalDate aujourdhui) {
        String s = brut.toString().trim();
        if (s.isEmpty()) {
            return null;
        }
        LocalDate date;
        try {
            date = LocalDate.parse(s.length() > 10 ? s.substring(0, 10) : s);
        } catch (DateTimeParseException e) {
            throw new IllegalArgumentException("« " + c.label() + " » : date invalide (jj/mm/aaaa)");
        }
        // Un jour de tolérance : le téléphone et le serveur ne sont pas forcément au même fuseau.
        if (c.futur() && aujourdhui != null && date.isBefore(aujourdhui.minusDays(1))) {
            throw new IllegalArgumentException("« " + c.label() + " » ne peut pas être dans le passé");
        }
        return date.toString();
    }

    private static Object nettoyerHeure(Champ c, Object brut) {
        String s = brut.toString().trim();
        if (s.isEmpty()) {
            return null;
        }
        try {
            String[] morceaux = s.split(":");
            if (morceaux.length < 2 || morceaux.length > 3) {
                throw new DateTimeParseException("heure", s, 0);
            }
            int h = Integer.parseInt(morceaux[0].trim());
            int m = Integer.parseInt(morceaux[1].trim());
            return LocalTime.of(h, m).toString();
        } catch (RuntimeException e) {
            throw new IllegalArgumentException("« " + c.label() + " » : heure invalide (hh:mm)");
        }
    }

    private static Object nettoyerDuree(Champ c, Object brut) {
        Double d = lireNombre(brut);
        if (d == null) {
            if (brut instanceof String && ((String) brut).trim().isEmpty()) {
                return null;
            }
            throw invalide(c);
        }
        if (d != Math.rint(d)) {
            throw new IllegalArgumentException("« " + c.label() + " » doit être un nombre entier de minutes");
        }
        double min = c.min() != null ? c.min() : 5.0;
        double max = c.max() != null ? c.max() : 1440.0;
        if (d < min || d > max) {
            throw new IllegalArgumentException("« " + c.label() + " » doit être entre " + (long) min + " et "
                    + (long) max + " minutes");
        }
        return (long) (double) d;
    }

    private static Object nettoyerNote(Champ c, Object brut) {
        Double d = lireNombre(brut);
        if (d == null) {
            if (brut instanceof String && ((String) brut).trim().isEmpty()) {
                return null;
            }
            throw invalide(c);
        }
        double max = c.max() != null ? c.max() : 5.0;
        if (d != Math.rint(d) || d < 1 || d > max) {
            throw new IllegalArgumentException("« " + c.label() + " » : une note de 1 à " + (long) max);
        }
        return (long) (double) d;
    }

    private static void verifierBornes(Champ c, double d) {
        if (c.min() != null && d < c.min()) {
            throw new IllegalArgumentException("« " + c.label() + " » ne peut pas être inférieur à " + joliNombre(c.min()));
        }
        if (c.max() != null && d > c.max()) {
            throw new IllegalArgumentException("« " + c.label() + " » ne peut pas dépasser " + joliNombre(c.max()));
        }
    }

    private static String joliNombre(double d) {
        return d == Math.rint(d) ? String.valueOf((long) d) : String.valueOf(d);
    }

    private static IllegalArgumentException invalide(Champ c) {
        return new IllegalArgumentException("« " + c.label() + " » : valeur invalide");
    }

    /** Un nombre lu dans un nombre ou un texte (« 12,5 » et « 1 200 » acceptés) ; null si impossible ou non fini. */
    static Double lireNombre(Object brut) {
        Double d = null;
        if (brut instanceof Number) {
            d = ((Number) brut).doubleValue();
        } else if (brut instanceof String) {
            String s = ((String) brut).replace(" ", "").replace(" ", "").replace(" ", "")
                    .replace(',', '.');
            if (s.isEmpty()) {
                return null;
            }
            try {
                d = Double.parseDouble(s);
            } catch (NumberFormatException e) {
                return null;
            }
        }
        return d != null && Double.isFinite(d) ? d : null;
    }

    // ═══════════════════════════════════════════════════════════════
    // Blocage et agenda
    // ═══════════════════════════════════════════════════════════════

    /**
     * Les fiches qui empêchent de QUITTER l'étape où en est la commande : bloquantes, de cette
     * étape, pas encore complètes. Les fiches d'autres étapes ne comptent pas.
     */
    public static List<Fiche> bloquantes(List<Fiche> candidates, Set<String> codesComplets,
                                         List<String> etapesDeLaCommande, String position) {
        List<Fiche> r = new ArrayList<>();
        if (position == null || position.isBlank()) {
            return r;
        }
        for (Fiche f : candidates) {
            if (!f.bloquante() || codesComplets.contains(f.code())) {
                continue;
            }
            Optional<String> etape = f.etapeDans(etapesDeLaCommande);
            if (etape.isPresent() && cle(etape.get()).equals(cle(position))) {
                r.add(f);
            }
        }
        return r;
    }

    /** Le créneau de cette saisie : date et heure obligatoires ; durée par défaut si absente. */
    public static Optional<Creneau> creneau(Agenda agenda, Map<String, Object> valeurs) {
        if (agenda == null || valeurs == null || agenda.date() == null || agenda.heure() == null) {
            return Optional.empty();
        }
        try {
            Object d = valeurs.get(agenda.date());
            Object h = valeurs.get(agenda.heure());
            if (d == null || h == null) {
                return Optional.empty();
            }
            LocalDate date = LocalDate.parse(d.toString());
            LocalTime heure = LocalTime.parse(h.toString());
            int duree = DUREE_PAR_DEFAUT;
            if (agenda.duree() != null) {
                Double m = lireNombre(valeurs.get(agenda.duree()));
                if (m != null && m >= 1) {
                    duree = (int) Math.min(m, 1440);
                }
            }
            return Optional.of(new Creneau(date, heure, duree));
        } catch (RuntimeException e) {
            return Optional.empty();
        }
    }

    // ═══════════════════════════════════════════════════════════════
    // Écriture : la définition gardée avec chaque saisie
    // ═══════════════════════════════════════════════════════════════

    /** Écrit la fiche au même format que la configuration (relisible par depuisJsonUneFiche). */
    public static String versJson(Fiche f) {
        ObjectNode n = MAPPER.createObjectNode();
        n.put("code", f.code());
        if (f.etapes().size() == 1) {
            n.put("etape", f.etape());
        } else {
            n.set("etape", tableau(f.etapes()));
        }
        n.put("titre", f.titre());
        if (f.description() != null) {
            n.put("description", f.description());
        }
        if (f.icone() != null) {
            n.put("icone", f.icone());
        }
        if (f.couleur() != null) {
            n.put("couleur", f.couleur());
        }
        n.put("acteur", f.acteur());
        n.set("visiblePar", tableau(f.visiblePar()));
        n.put("bloquante", f.bloquante());
        if (f.notifie() != null) {
            n.put("notifie", f.notifie());
        }
        if (f.message() != null) {
            n.put("message", f.message());
        }
        if (f.preuve() != null) {
            n.put("preuve", f.preuve());
            n.put("preuveObligatoire", f.preuveObligatoire());
        }
        if (f.agenda() != null) {
            ObjectNode a = n.putObject("agenda");
            if (f.agenda().date() != null) {
                a.put("date", f.agenda().date());
            }
            if (f.agenda().heure() != null) {
                a.put("heure", f.agenda().heure());
            }
            if (f.agenda().duree() != null) {
                a.put("duree", f.agenda().duree());
            }
        }
        ArrayNode champs = n.putArray("champs");
        for (Champ c : f.champs()) {
            ObjectNode o = champs.addObject();
            o.put("code", c.code());
            o.put("label", c.label());
            o.put("type", c.type().name());
            o.put("requis", c.requis());
            if (!c.valeurs().isEmpty()) {
                o.set("valeurs", tableau(c.valeurs()));
            }
            if (c.unite() != null) {
                o.put("unite", c.unite());
            }
            if (c.min() != null) {
                o.put("min", c.min());
            }
            if (c.max() != null) {
                o.put("max", c.max());
            }
            if (c.entier()) {
                o.put("entier", true);
            }
            if (c.lignes() > 1) {
                o.put("lignes", c.lignes());
            }
            if (c.aide() != null) {
                o.put("aide", c.aide());
            }
            if (!c.adresseSi().isEmpty()) {
                o.set("adresseSi", tableau(c.adresseSi()));
            }
            if (c.futur()) {
                o.put("futur", true);
            }
            o.put("pas", c.pas());
            if (c.copieDe() != null) {
                o.put("copieDe", c.copieDe());
            }
        }
        return n.toString();
    }

    private static ArrayNode tableau(List<String> valeurs) {
        ArrayNode a = MAPPER.createArrayNode();
        valeurs.forEach(a::add);
        return a;
    }

    // ═══════════════════════════════════════════════════════════════
    // Lecture du JSON
    // ═══════════════════════════════════════════════════════════════

    private static Fiche lireFiche(JsonNode n) {
        if (n == null || !n.isObject()) {
            return null;
        }
        String code = normaliserCode(texte(n, "code"));
        List<String> etapes = lireEtapes(n.path("etape"));
        if (code == null || etapes.isEmpty()) {
            return null;
        }
        String acteur = acteur(texte(n, "acteur"));
        if (acteur == null) {
            return null;
        }
        List<Champ> champs = new ArrayList<>();
        Set<String> vus = new HashSet<>();
        JsonNode liste = n.path("champs");
        if (liste.isArray()) {
            for (JsonNode c : liste) {
                if (champs.size() >= MAX_CHAMPS) {
                    break;
                }
                Champ champ = lireChamp(c);
                if (champ != null && vus.add(champ.code())) {
                    champs.add(champ);
                }
            }
        }
        if (champs.isEmpty()) {
            return null; // une fiche sans champ n'a pas de sens : ignorée
        }
        List<String> visibles = new ArrayList<>();
        JsonNode vp = n.path("visiblePar");
        if (vp.isArray()) {
            for (JsonNode r : vp) {
                String role = acteur(r.asText(""));
                if (role != null && !visibles.contains(role)) {
                    visibles.add(role);
                }
            }
        } else {
            visibles.addAll(List.of(ACTEUR_CLIENT, ACTEUR_PRESTATAIRE, ACTEUR_AGENT));
        }
        if (!visibles.contains(acteur)) {
            visibles.add(acteur);
        }
        String preuve = preuve(texte(n, "preuve"));
        return new Fiche(
                code,
                etapes,
                libelle(n, "titre", joli(code)),
                vide(tronque(texte(n, "description"), MAX_TEXTE)),
                cle(n, "icone"),
                cle(n, "couleur"),
                acteur,
                List.copyOf(visibles),
                n.path("bloquante").asBoolean(false),
                notifie(texte(n, "notifie")),
                vide(tronque(texte(n, "message"), MAX_TEXTE)),
                preuve,
                preuve != null && n.path("preuveObligatoire").asBoolean(false),
                lireAgenda(n.path("agenda"), champs),
                List.copyOf(champs));
    }

    /** « diagnostic » ou ["reparation","EN_REPARATION"] → liste sans doublon (casse et accents ignorés). */
    private static List<String> lireEtapes(JsonNode n) {
        List<String> etapes = new ArrayList<>();
        Set<String> vues = new HashSet<>();
        List<JsonNode> noms = new ArrayList<>();
        if (n.isArray()) {
            n.forEach(noms::add);
        } else {
            noms.add(n);
        }
        for (JsonNode nom : noms) {
            if (etapes.size() >= MAX_ETAPES_PAR_FICHE) {
                break;
            }
            if (nom == null || !nom.isTextual()) {
                continue;
            }
            String etape = tronque(nom.asText("").trim(), MAX_CODE);
            String cle = cle(etape);
            if (!cle.isEmpty() && vues.add(cle)) {
                etapes.add(etape);
            }
        }
        return List.copyOf(etapes);
    }

    /** L'agenda n'est retenu que si la date ET l'heure désignent de vrais champs DATE et TIME. */
    private static Agenda lireAgenda(JsonNode n, List<Champ> champs) {
        if (n == null || !n.isObject()) {
            return null;
        }
        String date = texte(n, "date");
        String heure = texte(n, "heure");
        String duree = texte(n, "duree");
        if (!champDeType(champs, date, Type.DATE) || !champDeType(champs, heure, Type.TIME)) {
            return null;
        }
        return new Agenda(date, heure, champDeType(champs, duree, Type.DUREE) ? duree : null);
    }

    private static boolean champDeType(List<Champ> champs, String code, Type type) {
        for (Champ c : champs) {
            if (c.code().equals(code) && c.type() == type) {
                return true;
            }
        }
        return false;
    }

    private static Champ lireChamp(JsonNode n) {
        if (n == null || !n.isObject()) {
            return null;
        }
        String code = texte(n, "code");
        if (!CODE_CHAMP.matcher(code).matches()) {
            return null;
        }
        Type type = type(texte(n, "type"));
        List<String> valeurs = new ArrayList<>();
        JsonNode vs = n.path("valeurs");
        if (vs.isArray()) {
            for (JsonNode v : vs) {
                if (valeurs.size() >= MAX_VALEURS) {
                    break;
                }
                String valeur = tronque(v.isContainerNode() ? "" : v.asText("").trim(), LONGUEUR_VALEUR);
                if (!valeur.isEmpty() && !contientIgnoreCase(valeurs, valeur)) {
                    valeurs.add(valeur);
                }
            }
        }
        if (type == Type.LIST && valeurs.isEmpty()) {
            type = Type.TEXT; // une liste sans choix est inutilisable : champ texte
        }
        List<String> adresseSi = new ArrayList<>();
        JsonNode as = n.path("adresseSi");
        if (type == Type.LIST && as.isArray()) {
            for (JsonNode v : as) {
                String choisie = v.asText("").trim();
                for (String valeur : valeurs) {
                    if (valeur.equalsIgnoreCase(choisie) && !adresseSi.contains(valeur)) {
                        adresseSi.add(valeur);
                    }
                }
            }
        }
        Double min = nombre(n, "min");
        Double max = nombre(n, "max");
        if (min != null && max != null && min > max) {
            min = null;
            max = null;
        }
        int lignes = type == Type.TEXT ? Math.max(1, Math.min(6, n.path("lignes").asInt(1))) : 1;
        int pas = Math.max(1, Math.min(240, n.path("pas").asInt(15)));
        String copieDe = copieDe(texte(n, "copieDe"));
        return new Champ(
                code,
                libelle(n, "label", code),
                type,
                n.path("requis").asBoolean(false),
                List.copyOf(valeurs),
                vide(tronque(texte(n, "unite"), 20)),
                min,
                max,
                type == Type.NUMBER && n.path("entier").asBoolean(false),
                lignes,
                vide(tronque(texte(n, "aide"), MAX_TEXTE)),
                List.copyOf(adresseSi),
                type == Type.DATE && n.path("futur").asBoolean(false),
                pas,
                copieDe);
    }

    /** « DEMANDE.dateRdv » → « DEMANDE.dateRdv » (code de fiche normalisé) ; null si mal formé. */
    private static String copieDe(String brut) {
        int point = brut.indexOf('.');
        if (point <= 0 || point == brut.length() - 1) {
            return null;
        }
        String fiche = normaliserCode(brut.substring(0, point));
        String champ = brut.substring(point + 1).trim();
        return fiche != null && CODE_CHAMP.matcher(champ).matches() ? fiche + "." + champ : null;
    }

    private static Type type(String brut) {
        switch (brut.toUpperCase(Locale.ROOT)) {
            case "NUMBER":
            case "NOMBRE":
            case "NUMERIC":
                return Type.NUMBER;
            case "LIST":
            case "LISTE":
            case "CHOIX":
                return Type.LIST;
            case "BOOL":
            case "BOOLEAN":
            case "BOOLEEN":
                return Type.BOOL;
            case "DATE":
                return Type.DATE;
            case "TIME":
            case "HEURE":
                return Type.TIME;
            case "DUREE":
            case "DURATION":
                return Type.DUREE;
            case "NOTE":
            case "RATING":
                return Type.NOTE;
            default:
                return Type.TEXT;
        }
    }

    // ── Petits outils de nettoyage ────────────────────────────────

    private static String texte(JsonNode n, String cle) {
        JsonNode v = n.path(cle);
        if (v.isMissingNode() || v.isNull() || v.isContainerNode()) {
            return "";
        }
        return v.asText("").trim();
    }

    private static Double nombre(JsonNode n, String cle) {
        JsonNode v = n.path(cle);
        if (v.isNumber()) {
            return v.asDouble();
        }
        return null;
    }

    private static String tronque(String texte, int max) {
        return texte.length() > max ? texte.substring(0, max).trim() : texte;
    }

    private static String vide(String texte) {
        return texte.isEmpty() ? null : texte;
    }

    private static boolean contientIgnoreCase(List<String> liste, String valeur) {
        for (String v : liste) {
            if (v.equalsIgnoreCase(valeur)) {
                return true;
            }
        }
        return false;
    }

    private static String libelle(JsonNode n, String cle, String parDefaut) {
        String v = tronque(texte(n, cle), MAX_LIBELLE);
        return v.isEmpty() ? parDefaut : v;
    }

    /** Clé d'apparence : minuscules, chiffres et « _ », 30 caractères au plus ; sinon null. */
    private static String cle(JsonNode n, String cle) {
        String v = texte(n, cle).toLowerCase(Locale.ROOT);
        return CLE_VALIDE.matcher(v).matches() ? v : null;
    }

    private static String acteur(String brut) {
        String c = normaliserCode(brut);
        return (ACTEUR_CLIENT.equals(c) || ACTEUR_PRESTATAIRE.equals(c) || ACTEUR_AGENT.equals(c)) ? c : null;
    }

    private static String notifie(String brut) {
        String c = normaliserCode(brut);
        return (ACTEUR_CLIENT.equals(c) || ACTEUR_PRESTATAIRE.equals(c)) ? c : null;
    }

    private static String preuve(String brut) {
        String c = normaliserCode(brut);
        if (c == null) {
            return null;
        }
        try {
            TypePreuve.valueOf(c);
            return c;
        } catch (IllegalArgumentException e) {
            return null;
        }
    }

    /**
     * Clé de comparaison de deux noms d'étape : « En réparation », « EN_REPARATION » et « en-reparation »
     * donnent la même clé. Vide si le nom est absent ou sans lettre ni chiffre.
     */
    public static String cle(String nom) {
        String c = normaliserCode(nom);
        return c == null ? "" : c;
    }

    /** « Prise en charge » → « PRISE_EN_CHARGE » ; sans accent, majuscules, « _ » ; null si rien ne reste. */
    static String normaliserCode(String brut) {
        if (brut == null) {
            return null;
        }
        String sansAccent = Normalizer.normalize(brut, Normalizer.Form.NFD).replaceAll("\\p{M}+", "");
        String code = NON_ALPHANUMERIQUE.matcher(sansAccent.toUpperCase(Locale.ROOT)).replaceAll("_");
        code = code.replaceAll("^_+|_+$", "");
        if (code.isEmpty()) {
            return null;
        }
        if (code.length() > MAX_CODE) {
            code = code.substring(0, MAX_CODE).replaceAll("_+$", "");
        }
        return code.isEmpty() ? null : code;
    }

    /** « COMPTE_RENDU » → « Compte rendu » */
    static String joli(String code) {
        String mots = code.toLowerCase(Locale.ROOT).replace('_', ' ').trim();
        return mots.isEmpty() ? code : Character.toUpperCase(mots.charAt(0)) + mots.substring(1);
    }
}