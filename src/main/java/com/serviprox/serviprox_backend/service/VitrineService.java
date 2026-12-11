package com.serviprox.serviprox_backend.service;

import com.serviprox.serviprox_backend.dto.HoraireJourDTO;
import com.serviprox.serviprox_backend.dto.ProfilVitrineDTO;
import com.serviprox.serviprox_backend.dto.VitrinePrestataireDTO;
import com.serviprox.serviprox_backend.entity.ConfigPrestataire;
import com.serviprox.serviprox_backend.entity.Prestataire;
import com.serviprox.serviprox_backend.entity.ProfilVitrine;
import com.serviprox.serviprox_backend.enums.StatutActeur;
import com.serviprox.serviprox_backend.repository.PrestataireRepository;
import com.serviprox.serviprox_backend.repository.ProfilVitrineRepository;
import com.serviprox.serviprox_backend.repository.VitrineAvisRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.DateTimeException;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * Liste « vitrine » des prestataires + gestion du profil public.
 *
 * Tout ce que voit le client est DÉRIVÉ de la base :
 *   - saisi par le prestataire : prestations et prix, options (Express, collecte,
 *     livraison), disponibilité, description, délai, horaires d'ouverture, position ;
 *   - calculé : nombre d'avis, prix minimum, étiquettes, « ouvert maintenant ».
 * Aucun if(typeService) : le type n'est qu'un filtre sur la liste.
 */
@Service
@RequiredArgsConstructor
public class VitrineService {

    private static final int DESCRIPTION_MAX = 80;
    private static final int DELAI_MAX_HEURES = 999;
    private static final String FUSEAU_PAR_DEFAUT = "Africa/Dakar";

    private final PrestataireRepository prestataireRepository;
    private final ProfilVitrineRepository profilVitrineRepository;
    private final VitrineAvisRepository avisRepository;

    // Fuseau horaire des horaires d'ouverture. Dakar = UTC+0 toute l'année.
    // Pour un autre pays, sans toucher au code : serviprox.fuseau=Africa/Abidjan
    // (ou la variable d'environnement SERVIPROX_FUSEAU dans docker-compose.yml).
    @Value("${serviprox.fuseau:Africa/Dakar}")
    private String fuseau = FUSEAU_PAR_DEFAUT;

    // ═══════════════════════════════════════════════════════════
    // LISTE CÔTÉ CLIENT
    // ═══════════════════════════════════════════════════════════

    /**
     * @param typeService filtre facultatif (insensible à la casse : PRESSING = pressing)
     *
     * Ne sont listés que les prestataires ACTIFS qui ont configuré leur service :
     * sans configuration ils ne proposent aucune prestation, donc rien à commander.
     */
    @Transactional(readOnly = true)
    public List<VitrinePrestataireDTO> lister(String typeService) {

        List<Prestataire> visibles = prestataireRepository
                .findByStatut(StatutActeur.ACTIF)
                .stream()
                .filter(p -> p.getConfigPrestataire() != null)
                .filter(p -> typeService == null || typeService.isBlank()
                        || typeService.equalsIgnoreCase(typeDe(p)))
                .collect(Collectors.toList());

        if (visibles.isEmpty()) {
            return List.of();
        }

        // Deux requêtes pour TOUTE la liste (et non une par carte)
        Map<Long, Long> avis = compterAvis();
        Map<Long, ProfilVitrine> profils = profilVitrineRepository
                .findAllById(visibles.stream()
                        .map(Prestataire::getId)
                        .collect(Collectors.toList()))
                .stream()
                .collect(Collectors.toMap(ProfilVitrine::getPrestataireId, pv -> pv));

        LocalDateTime maintenant = maintenant();    // une seule lecture de l'heure pour toute la liste

        return visibles.stream()
                .map(p -> construire(p,
                        avis.getOrDefault(p.getId(), 0L),
                        profils.get(p.getId()),
                        maintenant))
                .collect(Collectors.toList());
    }

    private VitrinePrestataireDTO construire(Prestataire p, long nombreAvis,
                                             ProfilVitrine profil, LocalDateTime maintenant) {
        ConfigPrestataire c = p.getConfigPrestataire();

        VitrinePrestataireDTO dto = new VitrinePrestataireDTO();

        // Clés historiques (mêmes noms que PrestataireDTO)
        dto.setId(p.getId());
        // Nom commercial vide → « prénom nom » du compte (plus de « ? »)
        dto.setNomCommercial(VitrinePrestataireService.nomAffichable(
                p.getNomCommercial(), p.getPrenom(), p.getNom()));
        dto.setZone(p.getZoneCouverture());
        dto.setAdresse(p.getZoneCouverture());
        dto.setNoteMoyenne(p.getNoteMoyenne());
        dto.setTypeService(p.getTypeService() != null ? p.getTypeService() : typeDe(p));

        // Vitrine : dérivée de ce que le prestataire a lui-même saisi
        boolean disponible = !Boolean.FALSE.equals(c.getDisponible());
        dto.setNombreAvis((int) nombreAvis);
        dto.setDisponible(disponible);
        dto.setPrixMinimal(VitrinePrestataireService.prixMinimal(c.getPrestationsAjoutees()));
        dto.setCategoriesTags(VitrinePrestataireService.tags(c.getOptionsActives()));
        dto.setTelephone(p.getTelephone());

        // « Ouvert maintenant » : l'interrupteur du prestataire ET ses horaires s'il en a
        List<HoraireJourDTO> horaires = profil == null ? null : VitrineHorairesService.lire(profil.getHoraires());
        VitrineHorairesService.Statut statut = VitrineHorairesService.statut(horaires, maintenant);
        if (statut == null) {
            dto.setOuvert(disponible);                         // pas d'horaires : seul l'interrupteur compte
        } else {
            dto.setOuvert(disponible && statut.ouvert());
            dto.setHoraireLibelle(statut.libelle());
            dto.setHorairesResume(VitrineHorairesService.resume(horaires));
        }

        if (profil != null) {
            dto.setDescription(profil.getDescription());
            dto.setDelaiHeures(profil.getDelaiHeures());
            dto.setLatitude(profil.getLatitude());
            dto.setLongitude(profil.getLongitude());
        }
        return dto;
    }

    // Type de service : la configuration (Couche 2) fait foi,
    // sinon la valeur saisie à l'inscription.
    private String typeDe(Prestataire p) {
        ConfigPrestataire c = p.getConfigPrestataire();
        if (c != null && c.getConfigurationService() != null
                && c.getConfigurationService().getTypeService() != null) {
            return c.getConfigurationService().getTypeService();
        }
        return p.getTypeService();
    }

    // Nombre d'avis par prestataire : [id → nombre], en une seule requête
    private Map<Long, Long> compterAvis() {
        Map<Long, Long> nombres = new HashMap<>();
        for (Object[] ligne : avisRepository.compterParPrestataire()) {
            nombres.put(((Number) ligne[0]).longValue(), ((Number) ligne[1]).longValue());
        }
        return nombres;
    }

    // Heure locale du pays. Package-private : les tests y imposent l'heure de leur choix.
    LocalDateTime maintenant() {
        try {
            return LocalDateTime.now(ZoneId.of(fuseau));
        } catch (DateTimeException | NullPointerException e) {
            return LocalDateTime.now(ZoneId.of(FUSEAU_PAR_DEFAUT));    // fuseau mal écrit : on ne casse pas la liste
        }
    }

    // ═══════════════════════════════════════════════════════════
    // PROFIL PUBLIC (écran « Présentation de mon service »)
    // ═══════════════════════════════════════════════════════════

    @Transactional(readOnly = true)
    public ProfilVitrineDTO lireProfil(Long prestataireId) {
        return profilVitrineRepository.findById(prestataireId)
                .map(this::versDto)
                .orElseGet(ProfilVitrineDTO::new);
    }

    /**
     * Enregistre le profil EN ENTIER : un champ absent est effacé.
     * Texte vide, délai ≤ 0, horaires vides ou position absente EFFACENT la valeur.
     *
     * @throws IllegalArgumentException si le prestataire n'existe pas ou si une
     *                                  valeur est invalide (message lisible par le prestataire)
     */
    @Transactional
    public ProfilVitrineDTO enregistrerProfil(Long prestataireId, ProfilVitrineDTO demande) {

        if (!prestataireRepository.existsById(prestataireId)) {
            throw new IllegalArgumentException("Prestataire introuvable");
        }

        String description = demande.getDescription() == null
                ? null : demande.getDescription().trim();
        if (description != null && description.isEmpty()) {
            description = null;
        }
        if (description != null && description.length() > DESCRIPTION_MAX) {
            throw new IllegalArgumentException(
                    "Description trop longue (" + DESCRIPTION_MAX + " caractères maximum)");
        }

        Integer delai = demande.getDelaiHeures();
        if (delai != null && delai <= 0) {
            delai = null;
        }
        if (delai != null && delai > DELAI_MAX_HEURES) {
            throw new IllegalArgumentException(
                    "Délai invalide (" + DELAI_MAX_HEURES + " heures maximum)");
        }

        // Tout est validé AVANT d'écrire : une saisie refusée ne modifie rien
        String horaires = VitrineHorairesService.normaliser(demande.getHoraires());
        validerPosition(demande.getLatitude(), demande.getLongitude());

        ProfilVitrine profil = profilVitrineRepository.findById(prestataireId)
                .orElseGet(ProfilVitrine::new);
        profil.setPrestataireId(prestataireId);
        profil.setDescription(description);
        profil.setDelaiHeures(delai);
        profil.setHoraires(horaires);
        profil.setLatitude(demande.getLatitude());
        profil.setLongitude(demande.getLongitude());
        profil.setMisAJourLe(LocalDateTime.now());
        profilVitrineRepository.save(profil);

        return versDto(profil);
    }

    private ProfilVitrineDTO versDto(ProfilVitrine pv) {
        return new ProfilVitrineDTO(
                pv.getDescription(),
                pv.getDelaiHeures(),
                VitrineHorairesService.lire(pv.getHoraires()),
                pv.getLatitude(),
                pv.getLongitude());
    }

    // Latitude et longitude vont ensemble : les deux valides, ou les deux absentes
    private static void validerPosition(Double latitude, Double longitude) {
        if (latitude == null && longitude == null) {
            return;
        }
        if (latitude == null || longitude == null) {
            throw new IllegalArgumentException(
                    "Position incomplète : la latitude et la longitude vont ensemble");
        }
        if (latitude.isNaN() || latitude.isInfinite() || latitude < -90 || latitude > 90) {
            throw new IllegalArgumentException("Latitude invalide (entre -90 et 90)");
        }
        if (longitude.isNaN() || longitude.isInfinite() || longitude < -180 || longitude > 180) {
            throw new IllegalArgumentException("Longitude invalide (entre -180 et 180)");
        }
    }
}