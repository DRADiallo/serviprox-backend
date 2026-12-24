package com.serviprox.serviprox_backend.controller;

import com.serviprox.serviprox_backend.dto.ReinitialisationRequest;
import com.serviprox.serviprox_backend.service.ReinitialisationService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.Map;

/**
 * « Mot de passe oublié » — appelé AVANT la connexion, donc sans jeton.
 * /api/auth/** est déjà public dans SecurityConfig : rien à y changer.
 *
 *   POST /api/auth/mot-de-passe-oublie          {"email": "...", "telephone": "..."}
 *        → un code à 6 chiffres est envoyé par SMS (dans le journal du serveur, pour l'instant)
 *
 *   POST /api/auth/reinitialiser-mot-de-passe   {"email": "...", "telephone": "...", "code": "123456",
 *                                                "nouveauMotDePasse": "..."}
 *        → le nouveau mot de passe est enregistré
 *
 * Toute réponse est {"message": "..."} : 200 si c'est réussi, 400 sinon.
 * La réponse de la première étape est la même que le compte existe ou non.
 */
@RestController
@RequestMapping("/api/auth")
@CrossOrigin(origins = "*")
@RequiredArgsConstructor
public class ReinitialisationController {

    private final ReinitialisationService reinitialisationService;

    // POST /api/auth/mot-de-passe-oublie
    @PostMapping("/mot-de-passe-oublie")
    public ResponseEntity<Map<String, String>> demander(@RequestBody ReinitialisationRequest req) {
        return reponse(reinitialisationService.demander(req));
    }

    // POST /api/auth/reinitialiser-mot-de-passe
    @PostMapping("/reinitialiser-mot-de-passe")
    public ResponseEntity<Map<String, String>> reinitialiser(@RequestBody ReinitialisationRequest req) {
        return reponse(reinitialisationService.reinitialiser(req));
    }

    private ResponseEntity<Map<String, String>> reponse(ReinitialisationService.Resultat resultat) {
        return ResponseEntity.status(resultat.getStatutHttp())
                .body(Map.of("message", resultat.getMessage()));
    }
}