package com.serviprox.serviprox_backend.controller;

import com.serviprox.serviprox_backend.dto.PrestataireDTO;
import com.serviprox.serviprox_backend.service.PrestataireService;
import com.serviprox.serviprox_backend.service.RegleCompte;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("api/prestataire")
@CrossOrigin(origins ="*" )
@RequiredArgsConstructor
public class PrestataireController {
    private final PrestataireService prestataireService;

    // GET /api/prestataire
    // Flutter — liste prestataires actifs
    // Client cherche un pressing ou technicien

    @GetMapping
    public ResponseEntity<List<PrestataireDTO>> getAllPrestatairesActiffs(){

        return ResponseEntity.ok(prestataireService.getAllActifs());
    }

    // GET /api/prestataire/tous
    // Admin React — tous les prestataires
    @GetMapping("/tous")
    public ResponseEntity<List<PrestataireDTO>>getAll(){

        return ResponseEntity.ok(prestataireService.getAll());
    }

    // GET /api/prestataire/{id}
    // Flutter — détail d'un prestataire
    @GetMapping("/{id}")
    public ResponseEntity<PrestataireDTO>getById(@PathVariable Long id){

        return ResponseEntity.ok(prestataireService.getById(id));
    }



    // GET /api/prestataire/zone?zone=Médina
    // Flutter — prestataires par zone
    // Client cherche dans son quartier
    @GetMapping("/zone")
    public ResponseEntity<List<PrestataireDTO>>getByZone(@RequestParam String zone ){

        return ResponseEntity.ok(prestataireService.getByZone(zone));
    }
    // PUT /api/prestataire/{id}
    // Prestataire modifie son profil
    // Un prestataire modifie SON profil ; l'administrateur peut modifier tous les profils.
    // (Avant : n'importe quel prestataire connecté pouvait modifier le profil d'un autre.)
    @PutMapping("/{id}")
    public ResponseEntity<PrestataireDTO>modifier(@PathVariable Long id, @RequestBody PrestataireDTO dto,
                                                  Authentication auth){

        if (!peutGererProfil(auth, id)) {
            return ResponseEntity.status(HttpStatus.FORBIDDEN).build();
        }
        return ResponseEntity.ok(prestataireService.modifier(id,dto));
    }

    // PUT /api/prestataire/{id}/desactiver
    // Admin désactive un prestataire
    // Réservé à l'administrateur (avant : n'importe quel prestataire connecté pouvait l'appeler).
    @PutMapping("/{id}/desactiver")
    public ResponseEntity<PrestataireDTO> desactiver(@PathVariable Long id, @RequestParam String motif,
                                                     Authentication auth){

        if (!estAdmin(auth)) {
            return ResponseEntity.status(HttpStatus.FORBIDDEN).build();
        }
        return ResponseEntity.ok(prestataireService.desactiver(id, motif));
    }

    // PUT /api/prestataire/{id}/suspendre
    // Admin suspend temporairement
    // Réservé à l'administrateur. (L'adresse garde sa graphie « susprendre » pour ne casser aucun appelant existant.)
    @PutMapping("/{id}/susprendre")
    public ResponseEntity<PrestataireDTO>susprendre(@PathVariable Long id, Authentication auth){

        if (!estAdmin(auth)) {
            return ResponseEntity.status(HttpStatus.FORBIDDEN).build();
        }
        return ResponseEntity.ok(prestataireService.suspendre(id));
    }

    // PUT /api/prestataire/{id}/reactiver
    // Admin réactive après suspension
    // Réservé à l'administrateur : sinon un prestataire suspendu pourrait se réactiver lui-même.
    @PutMapping("/{id}/reactiver")
    public ResponseEntity<PrestataireDTO> reactiver(@PathVariable Long id, Authentication auth){

        if (!estAdmin(auth)) {
            return ResponseEntity.status(HttpStatus.FORBIDDEN).build();
        }
        return ResponseEntity.ok(prestataireService.reactiver(id));
    }

    // ─── Qui appelle ? ──────────────────────────────────────────────
    // Le JwtAuthFilter place l'identifiant de l'utilisateur dans le « principal »
    // et son rôle dans les autorités (ROLE_PRESTATAIRE, ROLE_ADMIN…).
    // Même règle que pour le profil du client : soi-même, ou l'administrateur.

    private boolean aLeRole(Authentication auth, String role) {
        if (auth == null || auth.getPrincipal() == null) {
            return false;
        }
        return auth.getAuthorities().stream()
                .anyMatch(a -> role.equals(a.getAuthority()));
    }

    private boolean estAdmin(Authentication auth) {
        return aLeRole(auth, "ROLE_ADMIN");
    }

    private boolean peutGererProfil(Authentication auth, Long prestataireId) {
        if (auth == null || auth.getPrincipal() == null) {
            return false;
        }
        return RegleCompte.peutGererProfil(
                estAdmin(auth),
                aLeRole(auth, "ROLE_PRESTATAIRE"),
                String.valueOf(auth.getPrincipal()),
                prestataireId);
    }

}