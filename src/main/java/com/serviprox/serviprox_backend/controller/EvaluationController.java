package com.serviprox.serviprox_backend.controller;

import com.serviprox.serviprox_backend.dto.EvaluationDTO;
import com.serviprox.serviprox_backend.service.EvaluationService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/evaluation")
@CrossOrigin(origins = "*")
@RequiredArgsConstructor
public class EvaluationController {

    private final EvaluationService evaluationService;

    // POST /api/evaluation
    // Client laisse une note après prestation
    // Note de 1 à 5 + commentaire
    //
    // L'auteur de l'avis est le client du jeton (jamais celui du corps de la requête) :
    // personne ne peut noter au nom d'un autre. Un client doit indiquer la commande évaluée.
    // Refus métier → 400 {"error": "..."} ; Flutter affiche le message.

    @PostMapping
    public ResponseEntity<?> creer(@RequestBody EvaluationDTO dto, Authentication auth){

        if (estClient(auth)) {
            Long moi = identifiant(auth);
            if (moi == null) {
                return ResponseEntity.status(HttpStatus.FORBIDDEN).build();
            }
            dto.setClientId(moi);
            if (dto.getCommandeId() == null) {
                return ResponseEntity.badRequest()
                        .body(Map.of("error", "Indiquez la commande à évaluer"));
            }
        } else if (!estAdmin(auth)) {
            return ResponseEntity.status(HttpStatus.FORBIDDEN).build();
        }

        try {
            return ResponseEntity.ok(evaluationService.creerEvaluation(dto));
        } catch (IllegalArgumentException e) {
            return ResponseEntity.badRequest().body(Map.of("error", e.getMessage()));
        }
    }

    //Get By id
    @GetMapping("/{id}")
    public ResponseEntity<EvaluationDTO>getById(@PathVariable("id") Long id){

        return ResponseEntity.ok(evaluationService.getById(id));

    }

    // GET /api/evaluation/prestataire/{id}
    // Notes d'un prestataire
    // Flutter affiche les étoiles
    @GetMapping("/prestataire/{prestataireId}")
    public ResponseEntity<List<EvaluationDTO>>getByPrestataire(
            @PathVariable("prestataireId") Long prestataireId){

        return ResponseEntity.ok(evaluationService.getByPrestataire(prestataireId));
    }

    // GET /api/evaluation/client/{id}
    // Évaluations laissées par un client
    // (corrigé : le nom de la variable d'URL et celui du paramètre étaient différents → erreur 500)
    // Un client ne lit que les siennes ; l'administrateur lit toutes.
    @GetMapping("/client/{clientId}")
    public ResponseEntity<List<EvaluationDTO>> getByClient(
            @PathVariable("clientId") Long clientId, Authentication auth){

        boolean sienne = estClient(auth) && clientId != null && clientId.equals(identifiant(auth));
        if (!sienne && !estAdmin(auth)) {
            return ResponseEntity.status(HttpStatus.FORBIDDEN).build();
        }
        return  ResponseEntity.ok(evaluationService.getByClient(clientId));
    }

    //Dellete Evalution
    // Réservé à l'administrateur (modération) : un client ne supprime pas un avis.
    @DeleteMapping("/{id}")
    public ResponseEntity<Void>supprimer(@PathVariable("id") Long id, Authentication auth){

        if (!estAdmin(auth)) {
            return ResponseEntity.status(HttpStatus.FORBIDDEN).build();
        }
        evaluationService.supprimer(id);
        return ResponseEntity.ok().build();
    }

    // ─── Qui appelle ? ─────────────────────────────────────────────────────
    // Le JwtAuthFilter place l'identifiant de l'utilisateur dans le « principal »
    // et son rôle dans les autorités (ROLE_CLIENT, ROLE_ADMIN…).

    private boolean estAdmin(Authentication auth) {
        return aLeRole(auth, "ROLE_ADMIN");
    }

    private boolean estClient(Authentication auth) {
        return aLeRole(auth, "ROLE_CLIENT");
    }

    private boolean aLeRole(Authentication auth, String role) {
        if (auth == null || auth.getPrincipal() == null) {
            return false;
        }
        return auth.getAuthorities().stream()
                .anyMatch(a -> role.equals(a.getAuthority()));
    }

    // Identifiant de l'utilisateur connecté, ou null s'il est illisible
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
}