package com.serviprox.serviprox_backend.service;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;

/**
 * RegleCompte — les règles du compte d'un utilisateur (prénom, nom, téléphone, mot de passe)
 * et la règle « qui a le droit de gérer ce profil ».
 *
 * Fonctions pures : aucun accès à la base, aucun Spring. Elles servent à tous les rôles
 * (client, prestataire, agent, administrateur) : c'est la Couche 1 du modèle, sans
 * aucun « si c'est un pressing… ».
 *
 * Les messages d'erreur sont en français ; ce sont les mêmes que ceux des écrans de
 * l'application, qui les traduisent avec leur dictionnaire.
 */
public final class RegleCompte {

    public static final int NOM_MIN = 2;
    public static final int NOM_MAX = 50;
    public static final int MOT_DE_PASSE_MIN = 8;
    // BCrypt ne lit que les 72 premiers octets d'un mot de passe : au-delà, on refuse.
    public static final int MOT_DE_PASSE_MAX_OCTETS = 72;
    public static final String INDICATIF_SENEGAL = "+221";

    private static final Pattern MAJUSCULE = Pattern.compile("[A-Z]");
    private static final Pattern CHIFFRE = Pattern.compile("[0-9]");

    private RegleCompte() {
    }

    // ═══════════════════════════════════════
    // Prénom et nom
    // ═══════════════════════════════════════

    // Espaces de début et de fin retirés, espaces multiples réduits à un seul.
    // Un texte vide (ou null) donne null : « ne pas changer ».
    public static String nettoyer(String texte) {
        if (texte == null) {
            return null;
        }
        String propre = texte.trim().replaceAll("\\s+", " ");
        return propre.isEmpty() ? null : propre;
    }

    // Message d'erreur d'un prénom ou d'un nom déjà nettoyé, ou null s'il est valide.
    public static String erreurNom(String nettoye) {
        if (nettoye == null) {
            return "Obligatoire";
        }
        if (nettoye.length() < NOM_MIN) {
            return "Minimum 2 caractères";
        }
        if (nettoye.length() > NOM_MAX) {
            return "Maximum 50 caractères";
        }
        return null;
    }

    // ============================================
    // Téléphone
    // ===========================================

    // Le numéro tel qu'il est enregistré à l'inscription : indicatif + chiffres, sans espace.
    //   « +221 77 111 00 01 », « 77 111 00 01 », « 00221771110001 » → « +221771110001 »
    //   « +33 6 12 34 56 78 »                                       → « +33612345678 »
    // Renvoie null si le numéro n'est pas valide.
    // Sans indicatif, 9 chiffres = un numéro sénégalais. Un numéro « 221… » doit avoir 12 chiffres.
    public static String normaliserTelephone(String brut) {
        if (brut == null) {
            return null;
        }
        String t = brut.trim().replaceAll("[\\s.\\-]", "");
        if (t.isEmpty()) {
            return null;
        }
        boolean international = false;
        if (t.startsWith("+")) {
            international = true;
            t = t.substring(1);
        } else if (t.startsWith("00")) {
            international = true;
            t = t.substring(2);
        }
        if (!t.matches("[0-9]+")) {
            return null;
        }
        if (t.length() < 8 || t.length() > 15) {
            return null;
        }
        if (international) {
            if (t.startsWith("221") && t.length() != 12) {
                return null;
            }
            return "+" + t;
        }
        if (t.length() == 9) {
            return INDICATIF_SENEGAL + t;
        }
        if (t.length() == 12 && t.startsWith("221")) {
            return "+" + t;
        }
        return null;
    }

    // Message d'erreur d'un numéro saisi, ou null s'il est valide.
    // Les messages sont ceux de l'écran « Mon profil » du client.
    public static String erreurTelephone(String brut) {
        String t = brut == null ? "" : brut.trim();
        if (t.isEmpty()) {
            return "Obligatoire";
        }
        if (!t.matches("[0-9+\\s.\\-]+")) {
            return "Chiffres uniquement";
        }
        String chiffres = t.replaceAll("[^0-9]", "");
        if (chiffres.length() < 8) {
            return "Numéro trop court";
        }
        if (chiffres.length() > 15) {
            return "Numéro trop long";
        }
        if (normaliserTelephone(t) == null) {
            return "Format invalide (ex: +221 77 000 00 00)";
        }
        return null;
    }

    // Les écritures sous lesquelles le même numéro peut déjà être enregistré :
    // « +221771110001 », « 771110001 » et « 221771110001 ».
    public static List<String> variantesTelephone(String normalise) {
        List<String> variantes = new ArrayList<>();
        if (normalise == null) {
            return variantes;
        }
        variantes.add(normalise);
        if (normalise.startsWith(INDICATIF_SENEGAL) && normalise.length() == 13) {
            variantes.add(normalise.substring(4));
            variantes.add(normalise.substring(1));
        }
        return variantes;
    }

    // Deux écritures du même numéro ? (« 771110001 » et « +221 77 111 00 01 » : oui.)
    // Un numéro ancien qui ne se normalise pas est comparé tel quel.
    public static boolean memeNumero(String a, String b) {
        String na = normaliserTelephone(a);
        String nb = normaliserTelephone(b);
        if (na != null && nb != null) {
            return na.equals(nb);
        }
        String ta = a == null ? "" : a.trim();
        String tb = b == null ? "" : b.trim();
        return ta.equals(tb);
    }

    // ===========================================================
    // Mot de passe
    // ===========================================================

    // Plus de 72 octets : BCrypt ne pourrait pas le lire en entier.
    public static boolean tropLong(String motDePasse) {
        return motDePasse != null
                && motDePasse.getBytes(StandardCharsets.UTF_8).length > MOT_DE_PASSE_MAX_OCTETS;
    }

    // Mêmes règles que l'inscription : 8 caractères, 1 majuscule, 1 chiffre.
    // Message d'erreur du nouveau mot de passe, ou null s'il est valide.
    public static String erreurNouveauMotDePasse(String nouveau, String ancien) {
        if (nouveau == null || nouveau.isEmpty()) {
            return "Mot de passe requis";
        }
        if (nouveau.length() < MOT_DE_PASSE_MIN) {
            return "Minimum 8 caractères";
        }
        if (!MAJUSCULE.matcher(nouveau).find()) {
            return "Au moins 1 majuscule";
        }
        if (!CHIFFRE.matcher(nouveau).find()) {
            return "Au moins 1 chiffre";
        }
        if (tropLong(nouveau)) {
            return "Mot de passe trop long";
        }
        if (ancien != null && nouveau.equals(ancien)) {
            return "Le nouveau mot de passe doit être différent de l'ancien.";
        }
        return null;
    }

    // ========================================================
    // Qui peut gérer ce profil ?
    // ========================================================

    // L'administrateur, ou le titulaire du compte : il a le bon rôle ET son identifiant
    // (celui du jeton) est celui du profil demandé. Un autre prestataire n'a aucun droit.
    public static boolean peutGererProfil(boolean admin, boolean roleAttendu, String principal, Long profilId) {
        if (principal == null || profilId == null) {
            return false;
        }
        return admin || (roleAttendu && principal.equals(String.valueOf(profilId)));
    }
}