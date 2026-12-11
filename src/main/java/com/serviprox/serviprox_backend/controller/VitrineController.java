package com.serviprox.serviprox_backend.controller;

import com.serviprox.serviprox_backend.dto.ProfilVitrineDTO;
import com.serviprox.serviprox_backend.dto.VitrinePrestataireDTO;
import com.serviprox.serviprox_backend.service.VitrineService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;

/**
 * Vitrine des prestataires.
 *
 * Sécurité : /api/vitrine/** n'a pas de règle dédiée dans SecurityConfig, donc
 * il tombe dans « anyRequest().authenticated() » : tout utilisateur connecté
 * peut LIRE la liste. La lecture/écriture du profil est réservée au prestataire
 * concerné (ou à un admin), vérifiée ci-dessous à partir du JWT.
 */
@RestController
@RequestMapping("/api/vitrine")
@RequiredArgsConstructor
public class VitrineController {

    private final VitrineService vitrineService;

    // ═══ Liste pour le client : GET /api/vitrine/prestataires?typeService=PRESSING ═══
    @GetMapping("/prestataires")
    public ResponseEntity<List<VitrinePrestataireDTO>> lister(
            @RequestParam(required = false) String typeService) {

        return ResponseEntity.ok(vitrineService.lister(typeService));
    }

    // ═══ Profil du prestataire : GET /api/vitrine/prestataires/{id}/profil ═══
    @GetMapping("/prestataires/{id}/profil")
    public ResponseEntity<ProfilVitrineDTO> lireProfil(
            @PathVariable Long id,
            Authentication auth) {

        if (!peutGererProfil(auth, id)) {
            return ResponseEntity.status(HttpStatus.FORBIDDEN).build();
        }
        return ResponseEntity.ok(vitrineService.lireProfil(id));
    }

    // ═══ Enregistrement : PUT /api/vitrine/prestataires/{id}/profil ═══
    // Corps : {"description": "...", "delaiHeures": 48}  (vide / 0 = effacer)
    @PutMapping("/prestataires/{id}/profil")
    public ResponseEntity<?> enregistrerProfil(
            @PathVariable Long id,
            @RequestBody ProfilVitrineDTO demande,
            Authentication auth) {

        if (!peutGererProfil(auth, id)) {
            return ResponseEntity.status(HttpStatus.FORBIDDEN).build();
        }
        try {
            return ResponseEntity.ok(vitrineService.enregistrerProfil(id, demande));
        } catch (IllegalArgumentException e) {
            return ResponseEntity.badRequest().body(Map.of("error", e.getMessage()));
        }
    }

    // Seul le prestataire concerné (ou un admin) lit / modifie son profil.
    // Le JwtAuthFilter place l'identifiant de l'utilisateur dans le « principal »
    // et son rôle dans les autorités (ROLE_PRESTATAIRE, ROLE_ADMIN…).
    private boolean peutGererProfil(Authentication auth, Long prestataireId) {
        if (auth == null || auth.getPrincipal() == null) {
            return false;
        }
        boolean admin = auth.getAuthorities().stream()
                .anyMatch(a -> "ROLE_ADMIN".equals(a.getAuthority()));
        boolean prestataire = auth.getAuthorities().stream()
                .anyMatch(a -> "ROLE_PRESTATAIRE".equals(a.getAuthority()));
        boolean memeIdentifiant =
                String.valueOf(auth.getPrincipal()).equals(String.valueOf(prestataireId));

        return admin || (prestataire && memeIdentifiant);
    }
}
