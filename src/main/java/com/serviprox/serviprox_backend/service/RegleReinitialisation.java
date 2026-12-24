package com.serviprox.serviprox_backend.service;

import com.serviprox.serviprox_backend.enums.RoleUtilisateur;

import java.time.LocalDateTime;
import java.util.Locale;

/**
 * RegleReinitialisation — les règles du « mot de passe oublié » : le code à 6 chiffres envoyé par SMS,
 * sa durée de vie, le nombre d'essais, le délai entre deux demandes, et qui a le droit de réinitialiser.
 *
 * Fonctions pures : aucun accès à la base, aucun Spring, l'heure est toujours passée en paramètre.
 * Elles servent à tous les services (pressing, réparation, soins…) : c'est la Couche 1 du modèle,
 * sans aucun « si c'est un pressing… ».
 *
 * Les messages sont en français ; ce sont les mêmes que ceux des écrans de l'application,
 * qui les traduisent avec leur dictionnaire.
 */
public final class RegleReinitialisation {

    // Le code envoyé par SMS : 6 chiffres.
    public static final int LONGUEUR_CODE = 6;

    // Il est valable 10 minutes (le temps de lire le SMS, de revenir dans l'application et de saisir).
    public static final int VALIDITE_MINUTES = 10;

    // Un code est refusé après 5 essais faux : il faut en demander un nouveau.
    public static final int ESSAIS_MAX = 5;

    // Entre deux demandes pour le même compte : 60 secondes d'attente.
    public static final int ATTENTE_SECONDES = 60;

    // Et au plus 5 demandes par heure pour le même compte :
    // sans cette limite, on pourrait redemander un code toutes les minutes pour deviner le bon.
    public static final int DEMANDES_MAX_PAR_HEURE = 5;

    // Les mêmes mots pour tous les cas d'échec : on ne dit jamais si le compte existe.
    public static final String MESSAGE_DEMANDE =
            "Si ces informations correspondent à un compte, un code vient d'être envoyé par SMS.";
    public static final String MESSAGE_CODE_REFUSE =
            "Code incorrect ou expiré. Vérifiez le code ou demandez-en un nouveau.";
    public static final String MESSAGE_SUCCES =
            "Mot de passe modifié. Vous pouvez vous connecter.";

    private RegleReinitialisation() {
    }

    // ═══════════════════════════════════════
    // Le code
    // ═══════════════════════════════════════

    // Le code avec ses zéros de tête : 42 → « 000042 ». Le tirage est compris entre 0 et 999 999.
    // Locale.ROOT : toujours les chiffres 0 à 9, quelle que soit la langue de la machine.
    public static String formaterCode(int tirage) {
        return String.format(Locale.ROOT, "%0" + LONGUEUR_CODE + "d", tirage);
    }

    // Exactement 6 chiffres (0 à 9), rien d'autre.
    public static boolean codeAuBonFormat(String code) {
        if (code == null || code.length() != LONGUEUR_CODE) {
            return false;
        }
        for (int i = 0; i < code.length(); i++) {
            char c = code.charAt(i);
            if (c < '0' || c > '9') {
                return false;
            }
        }
        return true;
    }

    // ═══════════════════════════════════════
    // Le temps et les essais
    // ═══════════════════════════════════════

    public static LocalDateTime expirationDepuis(LocalDateTime maintenant) {
        return maintenant.plusMinutes(VALIDITE_MINUTES);
    }

    // Périmé seulement APRÈS l'heure d'expiration : à la seconde exacte, il est encore bon.
    public static boolean expire(LocalDateTime expireAt, LocalDateTime maintenant) {
        return maintenant.isAfter(expireAt);
    }

    // Le dernier code date de moins de 60 secondes : on n'en envoie pas un nouveau.
    public static boolean tropRecent(LocalDateTime creeLe, LocalDateTime maintenant) {
        return creeLe.plusSeconds(ATTENTE_SECONDES).isAfter(maintenant);
    }

    public static boolean essaisEpuises(int tentatives) {
        return tentatives >= ESSAIS_MAX;
    }

    // Nombre de codes déjà demandés pour ce compte dans la dernière heure.
    public static boolean plafondAtteint(long demandesDepuisUneHeure) {
        return demandesDepuisUneHeure >= DEMANDES_MAX_PAR_HEURE;
    }

    // ═══════════════════════════════════════
    // Qui peut réinitialiser ?
    // ═══════════════════════════════════════

    // Les clients et les prestataires, qui se connectent avec e-mail + mot de passe.
    // Les agents (téléphone + code SMS) n'ont pas de mot de passe à retrouver ;
    // l'administrateur ne réinitialise pas son mot de passe depuis l'application.
    public static boolean roleAutorise(RoleUtilisateur role) {
        return role == RoleUtilisateur.CLIENT || role == RoleUtilisateur.PRESTATAIRE;
    }

    // ============================================
    // La forme de la demande
    // =============================================

    // Message d'erreur de l'adresse e-mail (déjà nettoyée), ou null si elle a une forme correcte.
    // Ces messages existent déjà dans les écrans d'inscription.
    public static String erreurEmail(String email) {
        if (email == null) {
            return "Email requis";
        }
        int arobase = email.indexOf('@');
        if (email.length() > 254 || arobase < 1 || arobase != email.lastIndexOf('@')
                || arobase == email.length() - 1 || email.indexOf(' ') >= 0) {
            return "Email invalide";
        }
        return null;
    }

    // E-mail et téléphone saisis (déjà nettoyés) : leur forme seulement. Aucune information sur un compte.
    public static String erreurDemande(String email, String telephone) {
        String erreur = erreurEmail(email);
        if (erreur != null) {
            return erreur;
        }
        return RegleCompte.erreurTelephone(telephone);
    }
}