package com.serviprox.serviprox_backend.controller;

import com.serviprox.serviprox_backend.dto.LieuCommandeDTO;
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
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.Supplier;
import java.util.stream.Collectors;

/**
 * Le travail de terrain d'un agent — le même pour tous les services (pressing, réparation, soins…).
 *
 * Qui appelle ? Le serveur le lit dans le jeton (JWT) : l'application n'envoie jamais son rôle.
 * Réponses d'erreur : 400 (demande invalide, message en français), 403 (pas votre mission),
 * 404 (introuvable) — toujours sous la forme {"error": "message"}.
 *
 *   GET  /api/mission-agent/agent/{agentId}                         les missions d'un agent
 *   GET  /api/mission-agent/{affectationId}                         une mission
 *   PUT  /api/mission-agent/{affectationId}/reponse?decision=       CONFIRMER | REFUSER
 *   PUT  /api/mission-agent/{affectationId}/etape?code=             valider l'étape suivante
 *   POST /api/mission-agent/{affectationId}/incident?motif=&details=
 *   GET  /api/mission-agent/commande/{commandeId}                   les missions d'une commande
 *   GET  /api/mission-agent/commande/{commandeId}/lieu              le lieu du client (204 si inconnu)
 *   PUT  /api/mission-agent/commande/{commandeId}/lieu              enregistrer le lieu (corps JSON)
 *   GET  /api/mission-agent/commande/{commandeId}/types             les missions possibles (prestataire)
 *   POST /api/mission-agent/commande/{commandeId}/assigner?agentId=&typeMission=
 *   PUT  /api/mission-agent/agent/{agentId}/position?latitude=&longitude=
 *   PUT  /api/mission-agent/agent/{agentId}/disponibilite?disponible=
 */
@RestController
@RequestMapping("/api/mission-agent")
@CrossOrigin(origins = "*")
@RequiredArgsConstructor
public class MissionAgentController {

    private final MissionAgent missionAgentService;

    // ═══ Lectures ═══

    @GetMapping("/agent/{agentId}")
    public ResponseEntity<?> missionsDeLAgent(@PathVariable Long agentId, Authentication auth) {
        return executer(() -> missionAgentService.missionsDeLAgent(agentId, acces(auth)));
    }

    @GetMapping("/{affectationId}")
    public ResponseEntity<?> mission(@PathVariable Long affectationId, Authentication auth) {
        return executer(() -> missionAgentService.mission(affectationId, acces(auth)));
    }

    @GetMapping("/commande/{commandeId}")
    public ResponseEntity<?> missionsDeLaCommande(@PathVariable Long commandeId, Authentication auth) {
        return executer(() -> missionAgentService.missionsDeLaCommande(commandeId, acces(auth)));
    }

    // ═══ L'agent répond, avance, signale ═══

    @PutMapping("/{affectationId}/reponse")
    public ResponseEntity<?> repondre(@PathVariable Long affectationId,
                                      @RequestParam String decision,
                                      Authentication auth) {
        return executer(() -> missionAgentService.repondre(affectationId, decision, acces(auth)));
    }

    @PutMapping("/{affectationId}/etape")
    public ResponseEntity<?> validerEtape(@PathVariable Long affectationId,
                                          @RequestParam String code,
                                          Authentication auth) {
        return executer(() -> missionAgentService.validerEtape(affectationId, code, acces(auth)));
    }

    @PostMapping("/{affectationId}/incident")
    public ResponseEntity<?> signalerIncident(@PathVariable Long affectationId,
                                              @RequestParam String motif,
                                              @RequestParam(required = false) String details,
                                              Authentication auth) {
        return executer(() -> missionAgentService.signalerIncident(affectationId, motif, details, acces(auth)));
    }

    // ═══ Le lieu du client ═══

    @GetMapping("/commande/{commandeId}/lieu")
    public ResponseEntity<?> lieu(@PathVariable Long commandeId, Authentication auth) {
        try {
            Optional<LieuCommandeDTO> lieu = missionAgentService.lieu(commandeId, acces(auth));
            return lieu.isPresent() ? ResponseEntity.ok(lieu.get()) : ResponseEntity.noContent().build();
        } catch (RuntimeException e) {
            return erreur(e);
        }
    }

    @PutMapping("/commande/{commandeId}/lieu")
    public ResponseEntity<?> enregistrerLieu(@PathVariable Long commandeId,
                                             @RequestBody LieuCommandeDTO lieu,
                                             Authentication auth) {
        return executer(() -> missionAgentService.enregistrerLieu(commandeId, lieu, acces(auth)));
    }

    // ═══ Le prestataire confie une mission ═══

    @GetMapping("/commande/{commandeId}/types")
    public ResponseEntity<?> types(@PathVariable Long commandeId, Authentication auth) {
        return executer(() -> missionAgentService.typesPourCommande(commandeId, acces(auth)));
    }

    @PostMapping("/commande/{commandeId}/assigner")
    public ResponseEntity<?> assigner(@PathVariable Long commandeId,
                                      @RequestParam Long agentId,
                                      @RequestParam String typeMission,
                                      Authentication auth) {
        return executer(() -> missionAgentService.assigner(commandeId, agentId, typeMission, acces(auth)));
    }

    // ═══ Position et disponibilité de l'agent ═══

    @PutMapping("/agent/{agentId}/position")
    public ResponseEntity<?> position(@PathVariable Long agentId,
                                      @RequestParam Double latitude,
                                      @RequestParam Double longitude,
                                      Authentication auth) {
        return executer(() -> {
            missionAgentService.actualiserPosition(agentId, latitude, longitude, acces(auth));
            return Map.of("ok", true);
        });
    }

    @PutMapping("/agent/{agentId}/disponibilite")
    public ResponseEntity<?> disponibilite(@PathVariable Long agentId,
                                           @RequestParam boolean disponible,
                                           Authentication auth) {
        return executer(() -> Map.of("disponible",
                missionAgentService.changerDisponibilite(agentId, disponible, acces(auth))));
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

    // ═══ Mission à terminer avant le bilan (règle lue dans la configuration : voir PrealableBilan) ═══

    private final com.serviprox.serviprox_backend.service.PrealableBilanService prealableBilanService;

    /** GET /api/mission-agent/commande/{id}/prealable — requis, statut, agent, bloque, message. */
    @GetMapping("/commande/{commandeId}/prealable")
    public ResponseEntity<?> prealableBilan(@PathVariable Long commandeId, Authentication auth) {
        return executer(() -> prealableBilanService.etat(commandeId, acces(auth)));
    }
}