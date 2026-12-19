package com.serviprox.serviprox_backend.controller;

import com.serviprox.serviprox_backend.service.LivraisonClientService;
import com.serviprox.serviprox_backend.service.MissionAgent;
import com.serviprox.serviprox_backend.service.MissionAgent.Acces;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.web.bind.annotation.CrossOrigin;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;
import java.util.Set;
import java.util.function.Supplier;
import java.util.stream.Collectors;

/**
 * La livraison à domicile choisie par le client avant de payer — la même pour tous les services qui la proposent.
 *
 * Qui appelle ? Le serveur le lit dans le jeton (JWT) : l'application n'envoie jamais son rôle.
 * Réponses d'erreur : 400 (demande invalide, message en français), 403 (pas votre commande),
 * 404 (introuvable) — toujours sous la forme {"error": "message"}.
 *
 *   GET /api/livraison-client/commande/{commandeId}                    où en est la livraison (client ou prestataire)
 *   PUT /api/livraison-client/commande/{commandeId}/frais?montant=     le prestataire fixe le frais de livraison (0 = gratuite)
 *   PUT /api/livraison-client/commande/{commandeId}/choix?livraison=   le client choisit : true = livraison, false = retrait
 *   PUT /api/livraison-client/commande/{commandeId}/reception          le client confirme avoir reçu sa commande
 *                                                                      (le prestataire est prévenu ; elle n'est pas encore clôturée)
 *   PUT /api/livraison-client/commande/{commandeId}/cloture            le prestataire clôture, une fois la réception confirmée
 *
 * Pour signaler un problème à la réception, l'application utilise le litige existant :
 *   POST /api/litige/{commandeId}/signaler?motif=&clientId=
 */
@RestController
@RequestMapping("/api/livraison-client")
@CrossOrigin(origins = "*")
@RequiredArgsConstructor
public class LivraisonClientController {

    private final LivraisonClientService livraisonClientService;

    @GetMapping("/commande/{commandeId}")
    public ResponseEntity<?> etat(@PathVariable Long commandeId, Authentication auth) {
        return executer(() -> livraisonClientService.etat(commandeId, acces(auth)));
    }

    @PutMapping("/commande/{commandeId}/frais")
    public ResponseEntity<?> fixerFrais(@PathVariable Long commandeId,
                                        @RequestParam Double montant,
                                        Authentication auth) {
        return executer(() -> livraisonClientService.fixerFrais(commandeId, montant, acces(auth)));
    }

    @PutMapping("/commande/{commandeId}/choix")
    public ResponseEntity<?> choisir(@PathVariable Long commandeId,
                                     @RequestParam boolean livraison,
                                     Authentication auth) {
        return executer(() -> livraisonClientService.choisir(commandeId, livraison, acces(auth)));
    }

    @PutMapping("/commande/{commandeId}/reception")
    public ResponseEntity<?> confirmerReception(@PathVariable Long commandeId, Authentication auth) {
        return executer(() -> livraisonClientService.confirmerReception(commandeId, acces(auth)));
    }

    @PutMapping("/commande/{commandeId}/cloture")
    public ResponseEntity<?> cloturer(@PathVariable Long commandeId, Authentication auth) {
        return executer(() -> livraisonClientService.cloturerParLePrestataire(commandeId, acces(auth)));
    }

    // ═══ Outils ═══

    /** Qui appelle : son numéro et son rôle, lus dans le jeton. */
    private static Acces acces(Authentication auth) {
        if (auth == null || auth.getPrincipal() == null) {
            throw new MissionAgent.AccesRefuse("Connexion requise");
        }
        Long id;
        try {
            id = Long.valueOf(String.valueOf(auth.getPrincipal()));
        } catch (NumberFormatException e) {
            throw new MissionAgent.AccesRefuse("Identité invalide");
        }
        Set<String> roles = auth.getAuthorities().stream()
                .map(GrantedAuthority::getAuthority)
                .collect(Collectors.toSet());
        return new Acces(
                id,
                roles.contains("ROLE_ADMIN"),
                roles.contains("ROLE_CLIENT"),
                roles.contains("ROLE_PRESTATAIRE"),
                roles.contains("ROLE_LIVREUR") || roles.contains("ROLE_AGENT"));
    }

    private ResponseEntity<?> executer(Supplier<Object> action) {
        try {
            return ResponseEntity.ok(action.get());
        } catch (RuntimeException e) {
            return erreur(e);
        }
    }

    /** 403, 404 ou 400 avec le message en français ; toute autre erreur reste une erreur serveur (500). */
    private ResponseEntity<?> erreur(RuntimeException e) {
        if (e instanceof MissionAgent.AccesRefuse) {
            return reponseErreur(HttpStatus.FORBIDDEN, e.getMessage());
        }
        if (e instanceof MissionAgent.Introuvable) {
            return reponseErreur(HttpStatus.NOT_FOUND, e.getMessage());
        }
        if (e instanceof IllegalArgumentException) {
            return reponseErreur(HttpStatus.BAD_REQUEST, e.getMessage());
        }
        throw e;
    }

    private static ResponseEntity<Map<String, String>> reponseErreur(HttpStatus statut, String message) {
        return ResponseEntity.status(statut).body(Map.of("error", message != null ? message : "Erreur"));
    }
}