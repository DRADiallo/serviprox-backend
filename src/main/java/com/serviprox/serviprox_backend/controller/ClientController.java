package com.serviprox.serviprox_backend.controller;

import com.serviprox.serviprox_backend.dto.ClientDTO;
import com.serviprox.serviprox_backend.service.ClientService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/client")
@CrossOrigin(origins = "*")
@RequiredArgsConstructor
public class ClientController {
    // injection ClientService
    private final ClientService clientService;

    // ═══════════════════════════════════════
    // GET /api/client
    // Admin React — liste tous les clients
    // ═══════════════════════════════════════
    // Réservé à l'administrateur : un client ne doit pas voir
    // les noms, e-mails et téléphones des autres clients.

    @GetMapping
    public ResponseEntity<List<ClientDTO>>getAll(Authentication auth){

        if (!estAdmin(auth)) {
            return ResponseEntity.status(HttpStatus.FORBIDDEN).build();
        }
        return ResponseEntity.ok(clientService.getAll());
    }

    // ═══════════════════════════════════════
    // GET /api/client/{id}
    // Flutter — voir mon profil
    // ═══════════════════════════════════════
    // @PathVariable → valeur dans l'URL
    // Ex: GET /api/client/1
    // → id = 1
    // Un client lit SON profil ; l'administrateur lit tous les profils.
    @GetMapping("/{id}")
    public ResponseEntity<ClientDTO> getById(@PathVariable("id") Long id, Authentication auth){

        if (!peutGererProfil(auth, id)) {
            return ResponseEntity.status(HttpStatus.FORBIDDEN).build();
        }
        return ResponseEntity.ok(clientService.getById(id));
    }

    // ═══════════════════════════════════════
    // PUT /api/client/{id}
    // Flutter — modifier mon profil
    // ═══════════════════════════════════════
    // @PutMapping → requête HTTP PUT
    // Utilisé pour MODIFIER une ressource
    // Un client modifie SON profil ; l'administrateur peut modifier tous les profils.
    // Un nom, un prénom ou un téléphone vide est ignoré (le champ reste inchangé).
    @PutMapping("/{id}")
    public ResponseEntity<ClientDTO>modifier(@PathVariable("id") Long id, @RequestBody ClientDTO dto,
                                             Authentication auth){

        if (!peutGererProfil(auth, id)) {
            return ResponseEntity.status(HttpStatus.FORBIDDEN).build();
        }
        dto.setNom(videEnNull(dto.getNom()));
        dto.setPrenom(videEnNull(dto.getPrenom()));
        dto.setTelephone(videEnNull(dto.getTelephone()));
        return ResponseEntity.ok(clientService.modifier(id,dto));
    }


    // ═══════════════════════════════════════
    // PUT /api/client/{id}/desactiver
    // Admin — désactiver un client abusif
    // ═══════════════════════════════════════
    // On ne SUPPRIME jamais un client
    // On le désactive uniquement
    // Ses commandes historiques sont conservées

    @PutMapping("/{id}/desactiver")
    public ResponseEntity<ClientDTO>desactiver(@PathVariable("id") Long id, Authentication auth){

        if (!estAdmin(auth)) {
            return ResponseEntity.status(HttpStatus.FORBIDDEN).build();
        }
        return ResponseEntity.ok(clientService.desactiver(id));
    }

    // ═══════════════════════════════════════
    // PUT /api/client/{id}/reactiver
    // Admin — réactiver un client
    // ═══════════════════════════════════════
    @PutMapping("/{id}/reactiver")
    public ResponseEntity<ClientDTO> reactiver(@PathVariable("id") Long id, Authentication auth){

        if (!estAdmin(auth)) {
            return ResponseEntity.status(HttpStatus.FORBIDDEN).build();
        }
        return ResponseEntity.ok(clientService.reactiver(id));
    }

    // ─── Qui appelle ? ─────────────────────────────────────────────────────
    // Le JwtAuthFilter place l'identifiant de l'utilisateur dans le « principal »
    // et son rôle dans les autorités (ROLE_CLIENT, ROLE_ADMIN…).
    // Même règle que la vitrine du prestataire : soi-même, ou l'administrateur.

    private boolean estAdmin(Authentication auth) {
        if (auth == null || auth.getPrincipal() == null) {
            return false;
        }
        return auth.getAuthorities().stream()
                .anyMatch(a -> "ROLE_ADMIN".equals(a.getAuthority()));
    }

    private boolean peutGererProfil(Authentication auth, Long clientId) {
        if (auth == null || auth.getPrincipal() == null || clientId == null) {
            return false;
        }
        boolean client = auth.getAuthorities().stream()
                .anyMatch(a -> "ROLE_CLIENT".equals(a.getAuthority()));
        boolean memeIdentifiant =
                String.valueOf(auth.getPrincipal()).equals(String.valueOf(clientId));

        return estAdmin(auth) || (client && memeIdentifiant);
    }

    // Texte vide ou fait d'espaces → null (= « ne pas changer »)
    private String videEnNull(String texte) {
        if (texte == null || texte.isBlank()) {
            return null;
        }
        return texte.trim();
    }

}