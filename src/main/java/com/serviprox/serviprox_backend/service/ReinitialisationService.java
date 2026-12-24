package com.serviprox.serviprox_backend.service;

import com.serviprox.serviprox_backend.dto.ReinitialisationRequest;
import com.serviprox.serviprox_backend.entity.Acteur;
import com.serviprox.serviprox_backend.entity.CodeReinitialisation;
import com.serviprox.serviprox_backend.repository.ActeurRepository;
import com.serviprox.serviprox_backend.repository.CodeReinitialisationRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.security.SecureRandom;
import java.time.LocalDateTime;
import java.util.Optional;

/**
 * ReinitialisationService — « Mot de passe oublié ».
 *
 * Deux étapes, sans jeton (la personne ne peut pas se connecter) :
 *
 *   1. demander(email, telephone)
 *        Le compte est retrouvé par son e-mail ET son téléphone (comme à la connexion).
 *        Un code à 6 chiffres est envoyé par SMS au numéro enregistré (SmsService).
 *
 *   2. reinitialiser(email, telephone, code, nouveauMotDePasse)
 *        Le code est vérifié (10 minutes, 5 essais, une seule utilisation),
 *        puis le nouveau mot de passe est enregistré.
 *
 * Sécurité :
 *   - La réponse est la MÊME que le compte existe ou non (aucune fuite d'information) :
 *     un message unique pour la demande, un message unique pour tous les refus de code.
 *   - Le temps de réponse aussi se ressemble : chaque chemin fait une opération BCrypt.
 *   - Le code n'est enregistré qu'en empreinte BCrypt, comme un mot de passe.
 *   - 60 secondes entre deux demandes, 5 demandes par heure, 5 essais par code.
 *   - Seuls les clients et les prestataires peuvent réinitialiser (RegleReinitialisation).
 *
 * IMPORTANT — un refus est un RÉSULTAT, pas une exception : une exception annulerait la transaction
 * et effacerait le compte des essais faux (on pourrait alors deviner le code sans limite).
 *
 * Un seul service pour tous les services de l'application (pressing, réparation, soins…) : Couche 1.
 */
@Service
@Slf4j
@RequiredArgsConstructor
public class ReinitialisationService {

    private final ActeurRepository acteurRepository;
    private final CodeReinitialisationRepository codeRepository;
    private final PasswordEncoder passwordEncoder;
    private final SmsService smsService;

    private final SecureRandom hasard = new SecureRandom();

    /** La réponse du service : un code HTTP et un message que l'application peut afficher. */
    public static final class Resultat {
        private final int statutHttp;
        private final String message;

        private Resultat(int statutHttp, String message) {
            this.statutHttp = statutHttp;
            this.message = message;
        }

        public static Resultat ok(String message) {
            return new Resultat(200, message);
        }

        public static Resultat refus(int statutHttp, String message) {
            return new Resultat(statutHttp, message);
        }

        public int getStatutHttp() {
            return statutHttp;
        }

        public String getMessage() {
            return message;
        }

        public boolean estOk() {
            return statutHttp == 200;
        }
    }

    // L'heure et le tirage sont des méthodes à part : les tests peuvent les remplacer.
    protected LocalDateTime maintenant() {
        return LocalDateTime.now();
    }

    protected int tirage() {
        return hasard.nextInt(1_000_000);
    }

    // ═══════════════════════════════════════
    // ÉTAPE 1 — demander le code
    // ═══════════════════════════════════════
    // 200 avec le même message dans tous les cas (compte inconnu, mauvais numéro, trop tôt, plafond…).
    // 400 seulement si l'e-mail ou le téléphone n'a pas une forme correcte (cela ne dit rien d'un compte).
    @Transactional
    public Resultat demander(ReinitialisationRequest req) {
        String email = req == null ? null : RegleCompte.nettoyer(req.getEmail());
        String telephone = req == null ? null : RegleCompte.nettoyer(req.getTelephone());

        String erreur = RegleReinitialisation.erreurDemande(email, telephone);
        if (erreur != null) {
            return Resultat.refus(400, erreur);
        }

        Acteur acteur = trouverCompte(email, telephone);
        if (acteur == null) {
            leurrerLeTemps();
            log.info("Mot de passe oublié pour {} : aucun compte client ou prestataire avec cet e-mail et ce numéro. "
                    + "Rien n'est envoyé (la réponse reste la même pour l'application).", email);
            return Resultat.ok(RegleReinitialisation.MESSAGE_DEMANDE);
        }

        LocalDateTime maintenant = maintenant();

        // Ménage : les codes de plus d'une journée
        codeRepository.deleteByCreeLeBefore(maintenant.minusDays(1));

        Optional<CodeReinitialisation> dernier =
                codeRepository.findFirstByActeurIdOrderByCreeLeDesc(acteur.getId());
        if (dernier.isPresent() && RegleReinitialisation.tropRecent(dernier.get().getCreeLe(), maintenant)) {
            leurrerLeTemps();
            log.info("Mot de passe oublié pour {} : un code vient d'être envoyé, le précédent reste valable.", email);
            return Resultat.ok(RegleReinitialisation.MESSAGE_DEMANDE);
        }

        long demandesDeLHeure = codeRepository.countByActeurIdAndCreeLeAfter(
                acteur.getId(), maintenant.minusHours(1));
        if (RegleReinitialisation.plafondAtteint(demandesDeLHeure)) {
            leurrerLeTemps();
            log.warn("Mot de passe oublié pour {} : trop de demandes dans l'heure, aucun nouveau code.", email);
            return Resultat.ok(RegleReinitialisation.MESSAGE_DEMANDE);
        }

        String code = RegleReinitialisation.formaterCode(tirage());

        CodeReinitialisation enregistre = new CodeReinitialisation();
        enregistre.setActeurId(acteur.getId());
        enregistre.setCodeHache(passwordEncoder.encode(code));
        enregistre.setCreeLe(maintenant);
        enregistre.setExpireAt(RegleReinitialisation.expirationDepuis(maintenant));
        enregistre.setTentatives(0);
        codeRepository.save(enregistre);

        // Toujours le numéro ENREGISTRÉ sur le compte, pas celui qui a été tapé.
        smsService.envoyerCodeReinitialisation(
                acteur.getTelephone(), code, RegleReinitialisation.VALIDITE_MINUTES);

        return Resultat.ok(RegleReinitialisation.MESSAGE_DEMANDE);
    }

    // ═══════════════════════════════════════
    // ÉTAPE 2 — code + nouveau mot de passe
    // ═══════════════════════════════════════
    // 200 : mot de passe changé (le code est effacé : il ne sert qu'une fois).
    // 400 : nouveau mot de passe refusé (aucun essai n'est compté), ou code refusé (même message pour tout).
    @Transactional
    public Resultat reinitialiser(ReinitialisationRequest req) {
        String email = req == null ? null : RegleCompte.nettoyer(req.getEmail());
        String telephone = req == null ? null : RegleCompte.nettoyer(req.getTelephone());
        String code = (req == null || req.getCode() == null) ? "" : req.getCode().trim();
        String nouveau = req == null ? null : req.getNouveauMotDePasse();

        // 1. La forme de la demande, puis les règles du mot de passe : AVANT de toucher au code,
        //    pour qu'une faute de frappe dans le mot de passe ne coûte pas un essai.
        String erreur = RegleReinitialisation.erreurDemande(email, telephone);
        if (erreur != null) {
            return Resultat.refus(400, erreur);
        }
        erreur = RegleCompte.erreurNouveauMotDePasse(nouveau, null);
        if (erreur != null) {
            return Resultat.refus(400, erreur);
        }

        // 2. Un code qui n'a pas 6 chiffres ne peut pas être le bon : refus sans compter d'essai.
        if (!RegleReinitialisation.codeAuBonFormat(code)) {
            return codeRefuse();
        }

        // 3. Le compte, puis son dernier code
        Acteur acteur = trouverCompte(email, telephone);
        if (acteur == null) {
            leurrerLeTemps();
            return codeRefuse();
        }

        LocalDateTime maintenant = maintenant();
        CodeReinitialisation enregistre =
                codeRepository.findFirstByActeurIdOrderByCreeLeDesc(acteur.getId()).orElse(null);
        if (enregistre == null
                || RegleReinitialisation.expire(enregistre.getExpireAt(), maintenant)
                || RegleReinitialisation.essaisEpuises(enregistre.getTentatives())) {
            leurrerLeTemps();
            return codeRefuse();
        }

        // 4. Le code : un essai faux est compté, et enregistré (la transaction n'est pas annulée).
        if (!passwordEncoder.matches(code, enregistre.getCodeHache())) {
            enregistre.setTentatives(enregistre.getTentatives() + 1);
            codeRepository.save(enregistre);
            return codeRefuse();
        }

        // 5. Code bon : nouveau mot de passe, et le code ne servira plus.
        acteur.setMotDePasse(passwordEncoder.encode(nouveau));
        acteurRepository.save(acteur);
        codeRepository.deleteByActeurId(acteur.getId());

        smsService.envoyerAvisMotDePasseModifie(acteur.getTelephone());
        log.info("Mot de passe réinitialisé pour le compte {}.", acteur.getId());

        return Resultat.ok(RegleReinitialisation.MESSAGE_SUCCES);
    }

    // ─── Petits outils ──────────────────────────────────────────────

    // Le compte à qui il faut envoyer le code : e-mail connu, rôle autorisé, numéro enregistré
    // identique à celui qui est saisi. Sinon null (et l'appelant répond comme si de rien n'était).
    private Acteur trouverCompte(String email, String telephoneSaisi) {
        return acteurRepository.findByEmail(email)
                .filter(a -> RegleReinitialisation.roleAutorise(a.getRole()))
                .filter(a -> a.getTelephone() != null && !a.getTelephone().trim().isEmpty())
                .filter(a -> RegleCompte.memeNumero(telephoneSaisi, a.getTelephone()))
                .orElse(null);
    }

    private Resultat codeRefuse() {
        return Resultat.refus(400, RegleReinitialisation.MESSAGE_CODE_REFUSE);
    }

    // Une opération BCrypt « pour rien » : sans elle, un compte inconnu répondrait beaucoup plus vite
    // qu'un compte existant (BCrypt est volontairement lent), et le temps de réponse trahirait le compte.
    private void leurrerLeTemps() {
        passwordEncoder.encode("000000");
    }
}