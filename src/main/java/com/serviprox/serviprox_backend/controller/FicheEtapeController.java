package com.serviprox.serviprox_backend.controller;

import com.serviprox.serviprox_backend.service.FicheEtapeService;
import com.serviprox.serviprox_backend.service.FicheEtapeService.Acces;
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

import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import java.util.function.Supplier;
import java.util.stream.Collectors;

/**
 * Les fiches d'étape d'une commande — les mêmes pour tous les services (réparation, soins…).
 *
 * Qui appelle ? Le serveur le lit dans le jeton (JWT) : l'application n'envoie jamais son rôle.
 * Réponses d'erreur : 400 (saisie invalide, message en français), 403 (pas votre fiche),
 * 404 (introuvable), 409 (créneau déjà pris) — toujours sous la forme {"error": "message"}
 * (avec "conflit": true pour le 409).
 *
 *   GET  /api/fiches/commande/{commandeId}                        les fiches de la commande (selon l'appelant)
 *   GET  /api/fiches/commande/{commandeId}/blocage                peut-on quitter l'étape en cours ?
 *   PUT  /api/fiches/commande/{commandeId}/{code}?forcer=         remplir ou corriger une fiche
 *                                                                  corps : {"valeurs": {"champ": valeur}}
 *   GET  /api/fiches/prestataire/{prestataireId}/creation         les fiches à remplir en commandant
 *   POST /api/fiches/prestataire/{prestataireId}/creation/verifier  contrôle avant la création de la commande
 *                                                                  corps : {"fiches": {"CODE": {"champ": valeur}}}
 *   GET  /api/fiches/prestataire/{prestataireId}/agenda?du=&au=   les rendez-vous (aaaa-mm-jj)
 */
@RestController
@RequestMapping("/api/fiches")
@CrossOrigin(origins = "*")
@RequiredArgsConstructor
public class FicheEtapeController {

    private final FicheEtapeService ficheEtapeService;

    // ═══ Les fiches d'une commande ═══

    @GetMapping("/commande/{commandeId}")
    public ResponseEntity<?> fiches(@PathVariable Long commandeId, Authentication auth) {
        return executer(() -> ficheEtapeService.fichesDeLaCommande(commandeId, acces(auth)));
    }

    @GetMapping("/commande/{commandeId}/blocage")
    public ResponseEntity<?> blocage(@PathVariable Long commandeId, Authentication auth) {
        return executer(() -> ficheEtapeService.blocage(commandeId, acces(auth)));
    }

    @PutMapping("/commande/{commandeId}/{code}")
    public ResponseEntity<?> enregistrer(@PathVariable Long commandeId,
                                         @PathVariable String code,
                                         @RequestParam(defaultValue = "false") boolean forcer,
                                         @RequestBody Map<String, Object> corps,
                                         Authentication auth) {
        return executer(() -> {
            Acces acces = acces(auth);
            return ficheEtapeService.enregistrer(commandeId, code, table(corps.get("valeurs")), forcer, acces);
        });
    }

    // ═══ À la commande ═══

    @GetMapping("/prestataire/{prestataireId}/creation")
    public ResponseEntity<?> creation(@PathVariable Long prestataireId, Authentication auth) {
        return executer(() -> {
            acces(auth);
            return ficheEtapeService.fichesDeCreation(prestataireId);
        });
    }

    @PostMapping("/prestataire/{prestataireId}/creation/verifier")
    public ResponseEntity<?> verifierCreation(@PathVariable Long prestataireId,
                                              @RequestBody Map<String, Object> corps,
                                              Authentication auth) {
        return executer(() -> {
            acces(auth);
            Map<String, Map<String, Object>> saisies = new LinkedHashMap<>();
            for (Map.Entry<String, Object> e : table(corps.get("fiches")).entrySet()) {
                saisies.put(e.getKey(), table(e.getValue()));
            }
            ficheEtapeService.verifierCreation(prestataireId, saisies);
            return Map.of("ok", true);
        });
    }

    // ═══ L'agenda du prestataire ═══

    @GetMapping("/prestataire/{prestataireId}/agenda")
    public ResponseEntity<?> agenda(@PathVariable Long prestataireId,
                                    @RequestParam(required = false) String du,
                                    @RequestParam(required = false) String au,
                                    Authentication auth) {
        return executer(() -> ficheEtapeService.agenda(prestataireId, date(du), date(au), acces(auth)));
    }

    // ═══ Outils ═══

    /** Qui appelle : son numéro et son rôle, lus dans le jeton. */
    private static Acces acces(Authentication auth) {
        if (auth == null || auth.getPrincipal() == null) {
            throw new FicheEtapeService.AccesRefuse("Connexion requise");
        }
        Long id;
        try {
            id = Long.valueOf(String.valueOf(auth.getPrincipal()));
        } catch (NumberFormatException e) {
            throw new FicheEtapeService.AccesRefuse("Identité invalide");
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

    /** Un objet JSON {"clé": valeur} ; absent ou null donne un objet vide ; tout autre type est refusé. */
    private static Map<String, Object> table(Object brut) {
        if (brut == null) {
            return new LinkedHashMap<>();
        }
        if (!(brut instanceof Map)) {
            throw new IllegalArgumentException("Corps de la requête invalide");
        }
        Map<String, Object> r = new LinkedHashMap<>();
        for (Map.Entry<?, ?> e : ((Map<?, ?>) brut).entrySet()) {
            r.put(String.valueOf(e.getKey()), e.getValue());
        }
        return r;
    }

    /** « 2026-12-14 » ; vide ou absent donne null. */
    private static LocalDate date(String texte) {
        if (texte == null || texte.isBlank()) {
            return null;
        }
        try {
            return LocalDate.parse(texte.trim());
        } catch (DateTimeParseException e) {
            throw new IllegalArgumentException("Date invalide (aaaa-mm-jj)");
        }
    }

    private ResponseEntity<?> executer(Supplier<Object> action) {
        try {
            return ResponseEntity.ok(action.get());
        } catch (RuntimeException e) {
            return erreur(e);
        }
    }

    /** 403, 404, 409 ou 400 avec le message en français ; toute autre erreur reste une erreur serveur (500). */
    private ResponseEntity<?> erreur(RuntimeException e) {
        if (e instanceof FicheEtapeService.AccesRefuse) {
            return reponseErreur(HttpStatus.FORBIDDEN, e.getMessage(), false);
        }
        if (e instanceof FicheEtapeService.Introuvable) {
            return reponseErreur(HttpStatus.NOT_FOUND, e.getMessage(), false);
        }
        if (e instanceof FicheEtapeService.ConflitAgenda) {
            return reponseErreur(HttpStatus.CONFLICT, e.getMessage(), true);
        }
        if (e instanceof IllegalArgumentException) {
            return reponseErreur(HttpStatus.BAD_REQUEST, e.getMessage(), false);
        }
        throw e;
    }

    private static ResponseEntity<Map<String, Object>> reponseErreur(HttpStatus statut, String message,
                                                                     boolean conflit) {
        Map<String, Object> corps = new LinkedHashMap<>();
        corps.put("error", message != null ? message : "Erreur");
        if (conflit) {
            corps.put("conflit", true);
        }
        return ResponseEntity.status(statut).body(corps);
    }
}