package com.serviprox.serviprox_backend.controller;

import com.serviprox.serviprox_backend.dto.ChangerMotDePasseRequest;
import com.serviprox.serviprox_backend.dto.ModifierCompteRequest;
import com.serviprox.serviprox_backend.service.CompteService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

import java.util.Map;

/**
 * « Mon compte » — pour TOUS les rôles (client, prestataire, agent, administrateur).
 *
 *   GET  /api/compte/moi            mes coordonnées
 *   PUT  /api/compte/moi            modifier prénom, nom, téléphone
 *   POST /api/compte/mot-de-passe   changer mon mot de passe
 *
 * Il n'y a PAS d'identifiant dans l'adresse : le compte concerné est TOUJOURS celui du jeton.
 * Personne ne peut donc lire ni modifier le compte d'un autre.
 * Le jeton est exigé par SecurityConfig (anyRequest().authenticated()).
 *
 * Un refus est renvoyé avec son code HTTP et {"message": "..."}, que l'application affiche.
 */
@RestController
@RequestMapping("/api/compte")
@CrossOrigin(origins = "*")
@RequiredArgsConstructor
public class CompteController {

    private final CompteService compteService;

    // GET /api/compte/moi
    @GetMapping("/moi")
    public ResponseEntity<?> moi(Authentication auth) {
        Long id = identifiant(auth);
        if (id == null) {
            return refus(HttpStatus.UNAUTHORIZED.value(), "Session invalide. Reconnectez-vous.");
        }
        try {
            return ResponseEntity.ok(compteService.lire(id));
        } catch (CompteService.RefusCompte e) {
            return refus(e.getStatutHttp(), e.getMessage());
        }
    }

    // PUT /api/compte/moi
    // Corps : {"prenom": "...", "nom": "...", "telephone": "...", "motDePasse": "..."}
    // Un champ absent ou vide ne change pas. motDePasse : seulement si le téléphone change.
    @PutMapping("/moi")
    public ResponseEntity<?> modifier(@RequestBody ModifierCompteRequest req, Authentication auth) {
        Long id = identifiant(auth);
        if (id == null) {
            return refus(HttpStatus.UNAUTHORIZED.value(), "Session invalide. Reconnectez-vous.");
        }
        try {
            return ResponseEntity.ok(compteService.modifier(id, req));
        } catch (CompteService.RefusCompte e) {
            return refus(e.getStatutHttp(), e.getMessage());
        }
    }

    // POST /api/compte/mot-de-passe
    // Corps : {"ancienMotDePasse": "...", "nouveauMotDePasse": "..."}
    @PostMapping("/mot-de-passe")
    public ResponseEntity<?> changerMotDePasse(@RequestBody ChangerMotDePasseRequest req, Authentication auth) {
        Long id = identifiant(auth);
        if (id == null) {
            return refus(HttpStatus.UNAUTHORIZED.value(), "Session invalide. Reconnectez-vous.");
        }
        try {
            compteService.changerMotDePasse(id, req);
            return ResponseEntity.ok(Map.of("message", "Mot de passe modifié."));
        } catch (CompteService.RefusCompte e) {
            return refus(e.getStatutHttp(), e.getMessage());
        }
    }

    // ─── Qui appelle ? ──────────────────────────────────────────────
    // Le JwtAuthFilter place l'identifiant de l'utilisateur dans le « principal ».
    private Long identifiant(Authentication auth) {
        if (auth == null || auth.getPrincipal() == null) {
            return null;
        }
        try {
            return Long.valueOf(String.valueOf(auth.getPrincipal()));
        } catch (NumberFormatException e) {
            return null;
        }
    }

    private ResponseEntity<Map<String, String>> refus(int statut, String message) {
        return ResponseEntity.status(statut).body(Map.of("message", message));
    }
}