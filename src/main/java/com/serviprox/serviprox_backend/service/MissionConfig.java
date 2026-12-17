package com.serviprox.serviprox_backend.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.serviprox.serviprox_backend.enums.TypePreuve;

import java.text.Normalizer;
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
 * COUCHE 2 → COUCHE 1 : les missions de terrain, telles que le noyau les LIT
 * ═══════════════════════════════════════════════════════════════════
 *
 * Une MISSION est un mécanisme de Couche 1 : un exécutant (agent, technicien,
 * intervenant) se déplace, valide des étapes, fournit des preuves. Ce qui CHANGE
 * d'un service à l'autre est décrit en Couche 2, dans ConfigurationService.missionsAgent :
 *
 *   pressing   : « Collecte chez le client » (client → atelier), « Livraison au client »
 *   réparation : « Prise en charge », « Intervention sur site », « Restitution »
 *   soins      : « Intervention à domicile » (avec durée de la prestation)
 *
 * Format du JSON :
 *
 *   { "missions": [ {
 *       "code": "COLLECTE",                 identifiant stocké dans Affectation.typeAffectation
 *       "libelle": "Collecte chez le client",
 *       "icone": "domicile", "couleur": "vert",   clés d'apparence (l'application les traduit)
 *       "consignes": "…", "etapeCommande": "collecte",
 *       "etapes": [ {
 *           "code": "EN_ROUTE", "libelle": "Je pars chez le client",
 *           "cible": "CLIENT" | "PRESTATAIRE",   vers où va l'agent pour valider cette étape
 *           "arrivee": true,                     étape « je suis arrivé » (suggérée près du but)
 *           "preuve": "COLLECTE_CLIENT",         un TypePreuve existant
 *           "preuveObligatoire": true,
 *           "chrono": true,                      la durée jusqu'à l'étape suivante est mesurée
 *           "notifie": "CLIENT" | "PRESTATAIRE", qui est prévenu quand l'étape est validée
 *           "message": "…" } ] } ] }
 *
 * Le serveur ne devine RIEN d'après le type de service : il ne connaît que ces
 * champs. Un code de mission absent de la configuration (ancienne affectation,
 * service sans configuration) reçoit une mission NEUTRE : « Je pars » → « Je suis
 * arrivé » → « Mission terminée », vers le client.
 *
 * Configuration absente, vide ou illisible → aucune mission configurée (jamais d'exception).
 * Éléments invalides ignorés un par un. Classe sans Spring ni base : testable seule.
 */
public final class MissionConfig {

    public static final String CIBLE_CLIENT = "CLIENT";
    public static final String CIBLE_PRESTATAIRE = "PRESTATAIRE";

    static final int MAX_TYPES = 12;
    static final int MAX_ETAPES = 12;
    private static final int MAX_CODE = 50;
    private static final int MAX_LIBELLE = 100;
    private static final int MAX_TEXTE = 400;

    private static final ObjectMapper MAPPER = new ObjectMapper();
    private static final Pattern NON_ALPHANUMERIQUE = Pattern.compile("[^A-Z0-9]+");
    private static final Pattern CLE_VALIDE = Pattern.compile("[a-z0-9_]{1,30}");
    private static final MissionConfig VIDE = new MissionConfig(List.of());

    /** Une étape d'une mission. Les champs facultatifs valent null (texte) ou false (indicateur). */
    public record Etape(String code, String libelle, String cible, boolean arrivee,
                        String preuve, boolean preuveObligatoire, boolean chrono,
                        String notifie, String message) {
    }

    /** Un type de mission : son identifiant, son vocabulaire et ses étapes dans l'ordre. */
    public record TypeMission(String code, String libelle, String icone, String couleur,
                              String consignes, String etapeCommande, List<Etape> etapes,
                              boolean avantBilan, List<String> modesDepot) {

        /** Forme sans règle « avant le bilan » (missions neutres, anciennes configurations). */
        public TypeMission(String code, String libelle, String icone, String couleur,
                           String consignes, String etapeCommande, List<Etape> etapes) {
            this(code, libelle, icone, couleur, consignes, etapeCommande, etapes, false, List.of());
        }

        /** Une liste absente devient une liste vide : jamais de null. */
        public TypeMission {
            modesDepot = modesDepot == null ? List.of() : List.copyOf(modesDepot);
        }

        /** Position de l'étape (0 = première) ; −1 si absente. La casse est ignorée. */
        public int indexDe(String codeEtape) {
            if (codeEtape == null) {
                return -1;
            }
            for (int i = 0; i < etapes.size(); i++) {
                if (etapes.get(i).code().equalsIgnoreCase(codeEtape.trim())) {
                    return i;
                }
            }
            return -1;
        }
    }

    private final List<TypeMission> types;

    private MissionConfig(List<TypeMission> types) {
        this.types = types;
    }

    /** Aucune mission configurée. */
    public static MissionConfig parDefaut() {
        return VIDE;
    }

    /** Lit le JSON de ConfigurationService.missionsAgent ; ne lève jamais d'exception. */
    public static MissionConfig depuisJson(String json) {
        if (json == null || json.isBlank()) {
            return VIDE;
        }
        try {
            JsonNode racine = MAPPER.readTree(json);
            JsonNode liste = racine.isArray() ? racine : racine.path("missions");
            if (!liste.isArray()) {
                return VIDE;
            }
            Map<String, TypeMission> parCode = new LinkedHashMap<>();
            for (JsonNode noeud : liste) {
                if (parCode.size() >= MAX_TYPES) {
                    break;
                }
                TypeMission type = lireType(noeud);
                if (type != null) {
                    parCode.putIfAbsent(type.code(), type);
                }
            }
            return parCode.isEmpty() ? VIDE : new MissionConfig(List.copyOf(parCode.values()));
        } catch (Exception e) {
            return VIDE;
        }
    }

    public List<TypeMission> types() {
        return types;
    }

    public boolean estVide() {
        return types.isEmpty();
    }

    /** Le type de mission de ce code (casse ignorée), s'il est configuré. */
    public Optional<TypeMission> type(String code) {
        if (code == null) {
            return Optional.empty();
        }
        String cherche = code.trim();
        for (TypeMission t : types) {
            if (t.code().equalsIgnoreCase(cherche)) {
                return Optional.of(t);
            }
        }
        return Optional.empty();
    }

    /** Le type configuré, ou une mission neutre portant ce code. */
    public TypeMission typeOuNeutre(String code) {
        return type(code).orElseGet(() -> neutre(code));
    }

    /** Mission neutre : aller chez le client, arriver, terminer. Aucun vocabulaire métier. */
    public static TypeMission neutre(String code) {
        String nom = normaliserCode(code);
        if (nom == null) {
            nom = "MISSION";
        }
        return new TypeMission(nom, joli(nom), "mission", null, null, null, List.of(
                new Etape("EN_ROUTE", "Je pars", CIBLE_CLIENT, false, null, false, false, CIBLE_CLIENT, null),
                new Etape("SUR_PLACE", "Je suis arrivé", CIBLE_CLIENT, true, null, false, false, null, null),
                new Etape("TERMINE", "Mission terminée", CIBLE_CLIENT, false, null, false, false,
                        CIBLE_PRESTATAIRE, null)));
    }

    // ── Lecture du JSON ───────────────────────────────────────────

    private static TypeMission lireType(JsonNode n) {
        if (n == null || !n.isObject()) {
            return null;
        }
        String code = normaliserCode(texte(n, "code"));
        if (code == null) {
            return null;
        }
        List<Etape> etapes = new ArrayList<>();
        Set<String> vus = new HashSet<>();
        JsonNode liste = n.path("etapes");
        if (liste.isArray()) {
            for (JsonNode e : liste) {
                if (etapes.size() >= MAX_ETAPES) {
                    break;
                }
                Etape etape = lireEtape(e);
                if (etape != null && vus.add(etape.code())) {
                    etapes.add(etape);
                }
            }
        }
        if (etapes.isEmpty()) {
            return null; // une mission sans étape n'a pas de sens : ignorée
        }
        String etapeCommande = tronque(texte(n, "etapeCommande"), MAX_CODE);
        return new TypeMission(
                code,
                libelle(n, joli(code)),
                cle(n, "icone"),
                cle(n, "couleur"),
                vide(tronque(texte(n, "consignes"), MAX_TEXTE)),
                vide(etapeCommande),
                List.copyOf(etapes),
                n.path("avantBilan").asBoolean(false),
                lireModes(n.path("modesDepot")));
    }

    private static final int MAX_MODES = 10;

    /** Modes de dépôt listés (« Collecte domicile »…), nettoyés ; absents ou abîmés, ils donnent une liste vide. */
    private static List<String> lireModes(JsonNode liste) {
        List<String> modes = new ArrayList<>();
        if (liste != null && liste.isArray()) {
            for (JsonNode m : liste) {
                if (modes.size() >= MAX_MODES) {
                    break;
                }
                if (m == null || !m.isTextual()) {
                    continue;
                }
                String mode = tronque(m.asText("").trim(), MAX_LIBELLE);
                if (!mode.isEmpty() && !modes.contains(mode)) {
                    modes.add(mode);
                }
            }
        }
        return List.copyOf(modes);
    }

    private static Etape lireEtape(JsonNode e) {
        if (e == null || !e.isObject()) {
            return null;
        }
        String code = normaliserCode(texte(e, "code"));
        if (code == null) {
            return null;
        }
        String preuve = preuve(texte(e, "preuve"));
        return new Etape(
                code,
                libelle(e, joli(code)),
                cible(texte(e, "cible")),
                e.path("arrivee").asBoolean(false),
                preuve,
                preuve != null && e.path("preuveObligatoire").asBoolean(false),
                e.path("chrono").asBoolean(false),
                cible(texte(e, "notifie")),
                vide(tronque(texte(e, "message"), MAX_TEXTE)));
    }

    // ── Petits outils de nettoyage ────────────────────────────────

    private static String texte(JsonNode n, String cle) {
        JsonNode v = n.path(cle);
        if (v.isMissingNode() || v.isNull() || v.isContainerNode()) {
            return "";
        }
        return v.asText("").trim();
    }

    private static String tronque(String texte, int max) {
        return texte.length() > max ? texte.substring(0, max).trim() : texte;
    }

    private static String vide(String texte) {
        return texte.isEmpty() ? null : texte;
    }

    private static String libelle(JsonNode n, String parDefaut) {
        String v = tronque(texte(n, "libelle"), MAX_LIBELLE);
        return v.isEmpty() ? parDefaut : v;
    }

    /** Clé d'apparence : minuscules, chiffres et « _ », 30 caractères au plus ; sinon null. */
    private static String cle(JsonNode n, String cle) {
        String v = texte(n, cle).toLowerCase(Locale.ROOT);
        return CLE_VALIDE.matcher(v).matches() ? v : null;
    }

    private static String cible(String brut) {
        String c = normaliserCode(brut);
        return (CIBLE_CLIENT.equals(c) || CIBLE_PRESTATAIRE.equals(c)) ? c : null;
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

    /** « EN_ROUTE_ATELIER » → « En route atelier » */
    static String joli(String code) {
        String mots = code.toLowerCase(Locale.ROOT).replace('_', ' ').trim();
        return mots.isEmpty() ? code : Character.toUpperCase(mots.charAt(0)) + mots.substring(1);
    }
}