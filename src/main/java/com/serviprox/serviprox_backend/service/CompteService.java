package com.serviprox.serviprox_backend.service;

import com.serviprox.serviprox_backend.dto.ChangerMotDePasseRequest;
import com.serviprox.serviprox_backend.dto.CompteDTO;
import com.serviprox.serviprox_backend.dto.ModifierCompteRequest;
import com.serviprox.serviprox_backend.entity.Acteur;
import com.serviprox.serviprox_backend.repository.ActeurRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * CompteService — « Mon compte » : lire ses coordonnées, les modifier, changer son mot de passe.
 *
 * Un seul service pour tous les rôles (client, prestataire, agent, administrateur) :
 * un compte est un compte, quel que soit le service. Les règles sont dans RegleCompte.
 *
 * Le service ne sait pas qui appelle : le contrôleur lui donne l'identifiant lu dans le jeton.
 */
@Service
@RequiredArgsConstructor
public class CompteService {

    private final ActeurRepository acteurRepository;
    private final PasswordEncoder passwordEncoder;

    /**
     * Refus du serveur : un code HTTP (400, 404, 409…) et un message que l'application
     * peut afficher tel quel.
     */
    public static class RefusCompte extends RuntimeException {
        private static final long serialVersionUID = 1L;

        private final int statutHttp;

        public RefusCompte(int statutHttp, String message) {
            super(message);
            this.statutHttp = statutHttp;
        }

        public int getStatutHttp() {
            return statutHttp;
        }
    }

    // ═══ READ ═══
    @Transactional(readOnly = true)
    public CompteDTO lire(Long id) {
        return toDTO(charger(id));
    }

    // ═══ UPDATE coordonnées ═══
    // Tout est vérifié AVANT de rien enregistrer : un refus ne laisse aucune modification à moitié faite.
    // Le téléphone sert à se connecter (code SMS) : le changer demande le mot de passe actuel.
    // L'e-mail est l'identifiant de connexion : il ne se modifie pas ici.
    @Transactional
    public CompteDTO modifier(Long id, ModifierCompteRequest req) {
        Acteur acteur = charger(id);

        String prenom = RegleCompte.nettoyer(req.getPrenom());
        String nom = RegleCompte.nettoyer(req.getNom());
        String telephoneSaisi = RegleCompte.nettoyer(req.getTelephone());

        // Un nom resté identique n'est pas revérifié : un ancien compte garde son nom tel quel.
        if (prenom != null && !prenom.equals(acteur.getPrenom())) {
            refuserSiErreur(RegleCompte.erreurNom(prenom));
        }
        if (nom != null && !nom.equals(acteur.getNom())) {
            refuserSiErreur(RegleCompte.erreurNom(nom));
        }

        String telephoneNormalise = null;
        boolean telephoneChange = false;
        if (telephoneSaisi != null) {
            refuserSiErreur(RegleCompte.erreurTelephone(telephoneSaisi));
            telephoneNormalise = RegleCompte.normaliserTelephone(telephoneSaisi);
            telephoneChange = !RegleCompte.memeNumero(acteur.getTelephone(), telephoneNormalise);
        }

        if (telephoneChange) {
            String motDePasse = req.getMotDePasse();
            if (motDePasse == null || motDePasse.isEmpty()) {
                throw new RefusCompte(400, "Votre mot de passe est nécessaire pour changer de numéro.");
            }
            if (!motDePasseCorrect(motDePasse, acteur)) {
                throw new RefusCompte(400, "Mot de passe incorrect.");
            }
            for (String variante : RegleCompte.variantesTelephone(telephoneNormalise)) {
                if (acteurRepository.existsByTelephoneAndIdNot(variante, id)) {
                    throw new RefusCompte(409, "Ce numéro de téléphone est déjà utilisé.");
                }
            }
        }

        if (prenom != null) {
            acteur.setPrenom(prenom);
        }
        if (nom != null) {
            acteur.setNom(nom);
        }
        if (telephoneChange) {
            acteur.setTelephone(telephoneNormalise);
        }
        return toDTO(acteurRepository.save(acteur));
    }

    // ═══ CHANGER LE MOT DE PASSE ═══
    // 1. l'ancien mot de passe doit être le bon ; 2. le nouveau respecte les règles de l'inscription.
    // Les jetons déjà émis (JWT) restent valables jusqu'à leur expiration : le changement ne déconnecte
    // pas les autres appareils.
    @Transactional
    public void changerMotDePasse(Long id, ChangerMotDePasseRequest req) {
        Acteur acteur = charger(id);

        String ancien = req.getAncienMotDePasse();
        String nouveau = req.getNouveauMotDePasse();

        if (ancien == null || ancien.isEmpty()) {
            throw new RefusCompte(400, "Mot de passe actuel requis.");
        }
        if (!motDePasseCorrect(ancien, acteur)) {
            throw new RefusCompte(400, "Mot de passe actuel incorrect.");
        }
        refuserSiErreur(RegleCompte.erreurNouveauMotDePasse(nouveau, ancien));

        acteur.setMotDePasse(passwordEncoder.encode(nouveau));
        acteurRepository.save(acteur);
    }

    // ═══ MAPPER entité → DTO ═══
    public CompteDTO toDTO(Acteur a) {
        CompteDTO dto = new CompteDTO();
        dto.setId(a.getId());
        dto.setPrenom(a.getPrenom());
        dto.setNom(a.getNom());
        dto.setEmail(a.getEmail());
        dto.setTelephone(a.getTelephone());
        dto.setRole(a.getRole() != null ? a.getRole().name() : null);
        dto.setStatut(a.getStatut() != null ? a.getStatut().name() : null);
        dto.setDateCreation(a.getDateCreation());
        return dto;
    }

    // ─── Petits outils ──────────────────────────────────────────────

    private Acteur charger(Long id) {
        if (id == null) {
            throw new RefusCompte(404, "Compte introuvable.");
        }
        return acteurRepository.findById(id)
                .orElseThrow(() -> new RefusCompte(404, "Compte introuvable."));
    }

    private void refuserSiErreur(String erreur) {
        if (erreur != null) {
            throw new RefusCompte(400, erreur);
        }
    }

    // Un mot de passe de plus de 72 octets ne peut pas être le bon : on évite de le donner à BCrypt.
    private boolean motDePasseCorrect(String saisi, Acteur acteur) {
        if (RegleCompte.tropLong(saisi)) {
            return false;
        }
        return passwordEncoder.matches(saisi, acteur.getMotDePasse());
    }
}