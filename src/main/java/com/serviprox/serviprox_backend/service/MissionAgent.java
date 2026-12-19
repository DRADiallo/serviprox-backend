package com.serviprox.serviprox_backend.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.serviprox.serviprox_backend.dto.LieuCommandeDTO;
import com.serviprox.serviprox_backend.dto.MissionAgentDTO;
import com.serviprox.serviprox_backend.dto.MissionAgentDTO.ContactDTO;
import com.serviprox.serviprox_backend.dto.MissionAgentDTO.EtapeDTO;
import com.serviprox.serviprox_backend.dto.MissionAgentDTO.LieuDTO;
import com.serviprox.serviprox_backend.dto.MissionAgentDTO.PositionDTO;
import com.serviprox.serviprox_backend.dto.TypeMissionDTO;
import com.serviprox.serviprox_backend.entity.Acteur;
import com.serviprox.serviprox_backend.entity.Affectation;
import com.serviprox.serviprox_backend.entity.Agent;
import com.serviprox.serviprox_backend.entity.Client;
import com.serviprox.serviprox_backend.entity.Commande;
import com.serviprox.serviprox_backend.entity.ConfigPrestataire;
import com.serviprox.serviprox_backend.entity.ConfigurationService;
import com.serviprox.serviprox_backend.entity.LieuCommande;
import com.serviprox.serviprox_backend.entity.Prestataire;
import com.serviprox.serviprox_backend.entity.ProfilVitrine;
import com.serviprox.serviprox_backend.repository.AffectationRepository;
import com.serviprox.serviprox_backend.repository.AgentRepository;
import com.serviprox.serviprox_backend.repository.CommandeRepository;
import com.serviprox.serviprox_backend.repository.ConfigPrestataireRepository;
import com.serviprox.serviprox_backend.repository.LieuCommandeRepository;
import com.serviprox.serviprox_backend.repository.PreuveRealisationRepository;
import com.serviprox.serviprox_backend.repository.ProfilVitrineRepository;
import com.serviprox.serviprox_backend.service.MissionConfig.Etape;
import com.serviprox.serviprox_backend.service.MissionConfig.TypeMission;
import lombok.RequiredArgsConstructor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * ═══════════════════════════════════════════════════════════════════
 * Le module « mission » : le travail de terrain d'un agent, pour TOUS les services
 * ═══════════════════════════════════════════════════════════════════
 *
 * COUCHE 1 (ce fichier, jamais modifié quand un service est ajouté)
 *   • une affectation lie un agent à une commande (Affectation, déjà existante) ;
 *   • l'agent accepte ou refuse, puis valide les étapes dans l'ordre (MissionProgression) ;
 *   • il fournit des preuves (PreuveRealisation), signale un incident, envoie sa position ;
 *   • tout est tracé dans le journal de la commande (EvenementSuivi) ;
 *   • le lieu du client est un objet générique (LieuCommande).
 *
 * COUCHE 2 (lue, jamais devinée)
 *   Le vocabulaire, l'ordre des étapes, les preuves exigées et les personnes prévenues viennent
 *   de ConfigurationService.missionsAgent, via MissionConfig. Aucune méthode de cette classe ne
 *   teste le type de service ni le code d'une mission : un nouveau service = une nouvelle
 *   configuration, pas une nouvelle ligne de Java.
 *
 * Ce service ne modifie NI Commande, NI CommandeService : pour assigner un agent il appelle
 * CommandeService.assignerAgent (qui garde son comportement), et l'avancement des étapes de
 * la COMMANDE (collecte → traitement → livraison…) reste entre les mains du prestataire.
 */
@Service
@RequiredArgsConstructor
public class MissionAgent {

    private static final Logger log = LoggerFactory.getLogger(MissionAgent.class);

    public static final String ORIGINE_CLIENT = "CLIENT";
    public static final String ORIGINE_PRESTATAIRE = "PRESTATAIRE";
    public static final String ORIGINE_AGENT = "AGENT";
    public static final String ORIGINE_ADMIN = "ADMIN";

    /** Code de la mission proposée quand le service n'a configuré aucun type de mission. */
    public static final String CODE_MISSION_NEUTRE = "MISSION";

    private static final Set<String> STATUTS_ACTIFS = Set.of(
            MissionProgression.EN_ATTENTE, MissionProgression.CONFIRMEE, MissionProgression.EN_COURS);

    private static final Comparator<Affectation> PLUS_RECENTES_D_ABORD = Comparator.comparing(
            Affectation::getDateAffectation, Comparator.nullsLast(Comparator.<LocalDateTime>reverseOrder()));

    private static final Comparator<Affectation> PLUS_ANCIENNES_D_ABORD = Comparator.comparing(
            Affectation::getDateAffectation, Comparator.nullsLast(Comparator.<LocalDateTime>naturalOrder()));

    private final AffectationRepository affectationRepository;
    private final AgentRepository agentRepository;
    private final CommandeRepository commandeRepository;
    private final LieuCommandeRepository lieuCommandeRepository;
    private final ProfilVitrineRepository profilVitrineRepository;
    private final ConfigPrestataireRepository configPrestataireRepository;
    private final PreuveRealisationRepository preuveRealisationRepository;
    private final NotificationService notificationService;
    private final RetraitMission retraitMission;
    private final FcmService fcmService;
    private final EvenementSuiviService evenementSuiviService;
    private final CommandeService commandeService;
    private final ObjectMapper objectMapper;

    // ═══════════════════════════════════════════════════════════════
    // Qui appelle ? (rempli par le contrôleur à partir du JWT)
    // ═══════════════════════════════════════════════════════════════

    /** L'identité de l'appelant : son numéro (celui du JWT) et son rôle. */
    public record Acces(Long utilisateurId, boolean admin, boolean client, boolean prestataire, boolean agent) {
        boolean estUtilisateur(Long id) {
            return utilisateurId != null && utilisateurId.equals(id);
        }
    }

    /** L'appelant n'a pas le droit : le contrôleur répond 403. */
    public static class AccesRefuse extends RuntimeException {
        public AccesRefuse(String message) {
            super(message);
        }
    }

    /** L'élément demandé n'existe pas : le contrôleur répond 404. */
    public static class Introuvable extends RuntimeException {
        public Introuvable(String message) {
            super(message);
        }
    }

    // ═══════════════════════════════════════════════════════════════
    // LECTURES
    // ═══════════════════════════════════════════════════════════════

    /** Toutes les missions d'un agent, les plus récentes d'abord. */
    @Transactional(readOnly = true)
    public List<MissionAgentDTO> missionsDeLAgent(Long agentId, Acces acces) {
        Agent agent = chargerAgent(agentId);
        boolean lui = acces.agent() && acces.estUtilisateur(agentId);
        boolean sonPrestataire = agent.getPrestataire() != null
                && acces.prestataire() && acces.estUtilisateur(agent.getPrestataire().getId());
        if (!acces.admin() && !lui && !sonPrestataire) {
            throw new AccesRefuse("Accès refusé");
        }
        Contexte ctx = new Contexte();
        return affectationRepository.findByAgentId(agentId).stream()
                .sorted(PLUS_RECENTES_D_ABORD)
                .map(a -> versDto(a, ctx))
                .collect(Collectors.toList());
    }

    /** Une mission. */
    @Transactional(readOnly = true)
    public MissionAgentDTO mission(Long affectationId, Acces acces) {
        Affectation a = chargerAffectation(affectationId);
        Commande commande = a.getCommande();
        if (!acces.admin() && !estAgentDe(acces, a)
                && !estPrestataireDe(acces, commande) && !estClientDe(acces, commande)) {
            throw new AccesRefuse("Accès refusé");
        }
        return versDto(a, new Contexte());
    }

    /** Les missions d'une commande (visibles du client, du prestataire et des agents concernés). */
    @Transactional(readOnly = true)
    public List<MissionAgentDTO> missionsDeLaCommande(Long commandeId, Acces acces) {
        Commande commande = chargerCommande(commandeId);
        List<Affectation> affectations = affectationRepository.findByCommandeId(commandeId);
        boolean agentAffecte = affectations.stream().anyMatch(a -> estAgentDe(acces, a));
        if (!acces.admin() && !estPrestataireDe(acces, commande)
                && !estClientDe(acces, commande) && !agentAffecte) {
            throw new AccesRefuse("Accès refusé");
        }
        Contexte ctx = new Contexte();
        return affectations.stream()
                .sorted(PLUS_ANCIENNES_D_ABORD)
                .map(a -> versDto(a, ctx))
                .collect(Collectors.toList());
    }

    // ═══════════════════════════════════════════════════════════════
    // L'AGENT RÉPOND À UNE MISSION
    // ═══════════════════════════════════════════════════════════════

    /**
     * L'agent accepte (CONFIRMER) ou refuse (REFUSER) la mission.
     * Répéter la même réponse (double toucher) ne change rien et n'est pas une erreur.
     * Le client n'est PAS prévenu ici : il l'est à l'étape que la Couche 2 désigne (« je pars… »).
     */
    @Transactional
    public MissionAgentDTO repondre(Long affectationId, String decision, Acces acces) {
        Affectation a = chargerAffectation(affectationId);
        exigerAgentDe(acces, a);
        String d = decision == null ? "" : decision.trim().toUpperCase(Locale.ROOT);
        if (!"CONFIRMER".equals(d) && !"REFUSER".equals(d)) {
            throw new IllegalArgumentException("Réponse attendue : CONFIRMER ou REFUSER");
        }
        Contexte ctx = new Contexte();
        Commande commande = a.getCommande();
        Agent agent = a.getAgent();
        TypeMission type = typeDe(a, ctx);
        String statut = statutDe(a);

        if ("CONFIRMER".equals(d)) {
            if (MissionProgression.CONFIRMEE.equals(statut) || MissionProgression.EN_COURS.equals(statut)) {
                return versDto(a, ctx);
            }
            if (!MissionProgression.EN_ATTENTE.equals(statut)) {
                throw new IllegalArgumentException("Cette mission ne peut plus être acceptée (" + statut + ")");
            }
            a.setStatut(MissionProgression.CONFIRMEE);
            affectationRepository.save(a);
            tracer(commande, "MISSION_REPONSE",
                    "Mission « " + type.libelle() + " » acceptée par " + nomComplet(agent), agent.getId());
            prevenir(idPrestataire(commande), "MISSION_ETAPE_ACCEPTEE", "Mission acceptée",
                    nomComplet(agent) + " a accepté la mission « " + type.libelle()
                            + " » (commande #" + commande.getId() + ").");
        } else {
            if (MissionProgression.REFUSEE.equals(statut)) {
                return versDto(a, ctx);
            }
            if (!MissionProgression.EN_ATTENTE.equals(statut)) {
                throw new IllegalArgumentException("Une mission déjà commencée ne peut pas être refusée");
            }
            a.setStatut(MissionProgression.REFUSEE);
            affectationRepository.save(a);
            libererSiPlusRienAFaire(agent, a.getId());
            tracer(commande, "MISSION_REPONSE",
                    "Mission « " + type.libelle() + " » refusée par " + nomComplet(agent), agent.getId());
            prevenir(idPrestataire(commande), "MISSION_ETAPE_REFUSEE", "Mission refusée",
                    nomComplet(agent) + " a refusé la mission « " + type.libelle()
                            + " » (commande #" + commande.getId() + "). Assignez un autre agent.");
        }
        return versDto(a, ctx);
    }

    // ═══════════════════════════════════════════════════════════════
    // L'AGENT VALIDE UNE ÉTAPE
    // ═══════════════════════════════════════════════════════════════

    /**
     * Valide l'étape `codeEtape`, qui doit être la suivante dans l'ordre de la Couche 2.
     * Si l'étape exige une preuve, la preuve (photo) doit déjà avoir été envoyée par cet agent.
     * Répéter la même étape (double toucher) ne change rien.
     */
    @Transactional
    public MissionAgentDTO validerEtape(Long affectationId, String codeEtape, Acces acces) {
        Affectation a = chargerAffectation(affectationId);
        exigerAgentDe(acces, a);
        Commande commande = a.getCommande();
        Agent agent = a.getAgent();
        Contexte ctx = new Contexte();
        TypeMission type = typeDe(a, ctx);

        Etape demandee = trouverEtape(type, codeEtape);
        boolean preuve = true;
        if (demandee != null && demandee.preuveObligatoire()) {
            preuve = preuveFournie(commande.getId(), demandee.preuve(), agent.getId(), a.getDateAffectation());
        }
        MissionProgression.Verdict verdict = MissionProgression.valider(
                a.getStatut(), type, a.getEtapeMission(), codeEtape, preuve);
        if (!verdict.autorise()) {
            throw new IllegalArgumentException(verdict.message());
        }
        if (verdict.resultat() == MissionProgression.Resultat.DEJA_FAIT || demandee == null) {
            return versDto(a, ctx);
        }

        Map<String, LocalDateTime> journal = lireJournal(a.getJournalMission());
        journal.put(demandee.code(), LocalDateTime.now().withNano(0));
        a.setEtapeMission(demandee.code());
        a.setJournalMission(ecrireJournal(journal));
        a.setStatut(MissionProgression.statutApres(type, demandee.code()));
        affectationRepository.save(a);

        if (MissionProgression.TERMINEE.equals(a.getStatut())) {
            libererSiPlusRienAFaire(agent, a.getId());
        }
        tracer(commande, "MISSION_ETAPE",
                "Mission « " + type.libelle() + " » — " + demandee.libelle() + " (" + nomComplet(agent) + ")",
                agent.getId());

        // Qui prévenir ? Décidé par la Couche 2 (champ « notifie » de l'étape).
        Long destinataire = null;
        if (MissionConfig.CIBLE_CLIENT.equals(demandee.notifie())) {
            destinataire = idClient(commande);
        } else if (MissionConfig.CIBLE_PRESTATAIRE.equals(demandee.notifie())) {
            destinataire = idPrestataire(commande);
        }
        if (destinataire != null) {
            String message = demandee.message() != null ? demandee.message() : demandee.libelle();
            prevenir(destinataire, "MISSION_ETAPE_" + demandee.code(), "Commande #" + commande.getId(),
                    "Commande #" + commande.getId() + " — " + message);
        }
        return versDto(a, ctx);
    }

    /** L'agent signale un problème (client injoignable, adresse introuvable…) : le prestataire est prévenu. */
    @Transactional
    public MissionAgentDTO signalerIncident(Long affectationId, String motif, String details, Acces acces) {
        Affectation a = chargerAffectation(affectationId);
        exigerAgentDe(acces, a);
        String m = nettoyer(motif, 120);
        if (m.isEmpty()) {
            throw new IllegalArgumentException("Précisez le motif de l'incident");
        }
        String det = nettoyer(details, 300);
        Contexte ctx = new Contexte();
        Commande commande = a.getCommande();
        Agent agent = a.getAgent();
        TypeMission type = typeDe(a, ctx);
        String texte = "Incident — mission « " + type.libelle() + " » (commande #" + commande.getId() + ") : "
                + m + (det.isEmpty() ? "" : " — " + det) + " [" + nomComplet(agent) + "]";
        tracer(commande, "MISSION_INCIDENT", texte, agent.getId());
        prevenir(idPrestataire(commande), "MISSION_ETAPE_INCIDENT", "Incident sur une mission", texte);
        return versDto(a, ctx);
    }

    // ═══════════════════════════════════════════════════════════════
    // LE LIEU DU CLIENT
    // ═══════════════════════════════════════════════════════════════

    @Transactional(readOnly = true)
    public Optional<LieuCommandeDTO> lieu(Long commandeId, Acces acces) {
        Commande commande = chargerCommande(commandeId);
        exigerAccesAuLieu(acces, commande);
        return lieuCommandeRepository.findByCommandeId(commandeId).map(this::versLieuDto);
    }

    /**
     * Enregistre le lieu (remplacement complet : un champ absent est effacé).
     * Au moins une adresse ou une position ; latitude et longitude vont ensemble.
     */
    @Transactional
    public LieuCommandeDTO enregistrerLieu(Long commandeId, LieuCommandeDTO demande, Acces acces) {
        Commande commande = chargerCommande(commandeId);
        String origine = exigerAccesAuLieu(acces, commande);
        if (demande == null) {
            throw new IllegalArgumentException("Lieu manquant");
        }
        String adresse = nettoyer(demande.getAdresse(), 300);
        String repere = nettoyer(demande.getRepere(), 300);
        Double latitude = demande.getLatitude();
        Double longitude = demande.getLongitude();
        boolean positionDonnee = latitude != null || longitude != null;
        if (positionDonnee && !Coordonnees.valides(latitude, longitude)) {
            throw new IllegalArgumentException(
                    "Position invalide : latitude entre -90 et 90, longitude entre -180 et 180");
        }
        if (adresse.isEmpty() && !positionDonnee) {
            throw new IllegalArgumentException("Indiquez une adresse ou posez l'épingle sur la carte");
        }
        LieuCommande lieu = lieuCommandeRepository.findByCommandeId(commandeId).orElseGet(LieuCommande::new);
        lieu.setCommandeId(commandeId);
        lieu.setAdresse(adresse.isEmpty() ? null : adresse);
        lieu.setRepere(repere.isEmpty() ? null : repere);
        lieu.setLatitude(latitude);      // les deux ou aucune : valides() a refusé une position à moitié renseignée
        lieu.setLongitude(longitude);
        lieu.setOrigine(origine);
        lieu.setDateMiseAJour(LocalDateTime.now());
        return versLieuDto(lieuCommandeRepository.save(lieu));
    }

    // ═══════════════════════════════════════════════════════════════
    // LE PRESTATAIRE CONFIE UNE MISSION À UN AGENT
    // ═══════════════════════════════════════════════════════════════

    /** Les types de mission du service de la commande, avec l'état de chacun. Vide si le service n'en configure pas. */
    @Transactional(readOnly = true)
    public List<TypeMissionDTO> typesPourCommande(Long commandeId, Acces acces) {
        Commande commande = chargerCommande(commandeId);
        exigerPrestataireDe(acces, commande);
        MissionConfig config = configDe(commande, new Contexte());
        List<Affectation> affectations = affectationRepository.findByCommandeId(commandeId);
        List<TypeMissionDTO> reponse = new ArrayList<>();
        // Service sans mission configurée : une mission « neutre » reste proposée
        List<TypeMission> proposes = config.estVide()
                ? List.of(MissionConfig.neutre(CODE_MISSION_NEUTRE)) : config.types();
        for (TypeMission type : proposes) {
            TypeMissionDTO dto = new TypeMissionDTO();
            dto.setCode(type.code());
            dto.setLibelle(type.libelle());
            dto.setIcone(type.icone());
            dto.setCouleur(type.couleur());
            dto.setEtapeCommande(type.etapeCommande());
            dto.setNombreEtapes(type.etapes().size());
            // Commande clôturée, ou déjà passée au-delà de l'étape de cette mission : on ne peut plus la confier
            AssignationMission.Decision decision = verifierAssignation(commande, type);
            dto.setAssignable(decision.autorisee());
            dto.setRaisonRefus(decision.pourLaTuile());
            Optional<Affectation> existante = affectations.stream()
                    .filter(x -> type.code().equalsIgnoreCase(x.getTypeAffectation())
                            && !MissionProgression.REFUSEE.equals(x.getStatut()))
                    .findFirst();
            dto.setDejaAssignee(existante.isPresent());
            existante.ifPresent(x -> {
                dto.setStatutAffectation(x.getStatut());
                dto.setNomAgent(nomComplet(x.getAgent()));
            });
            reponse.add(dto);
        }
        return reponse;
    }

    /**
     * Confie à `agentId` la mission `typeMission` de la commande.
     * Remplace l'appel direct à PUT /api/commande/{id}/assigner-agent, qui exige un « typeAffectation »
     * que l'application n'envoyait pas. Le travail (affectation, notification, agent « occupé »,
     * journal) reste fait par CommandeService.assignerAgent.
     */
    @Transactional
    public MissionAgentDTO assigner(Long commandeId, Long agentId, String typeMission, Acces acces) {
        Commande commande = chargerCommande(commandeId);
        exigerPrestataireDe(acces, commande);
        Agent agent = chargerAgent(agentId);
        if (agent.getPrestataire() == null || commande.getPrestataire() == null
                || !Objects.equals(agent.getPrestataire().getId(), commande.getPrestataire().getId())) {
            throw new IllegalArgumentException("Cet agent n'appartient pas à ce prestataire");
        }
        if (typeMission == null || typeMission.isBlank()) {
            throw new IllegalArgumentException("Choisissez le type de mission");
        }
        Contexte ctx = new Contexte();
        MissionConfig config = configDe(commande, ctx);
        TypeMission voulu;
        if (config.estVide()) {
            voulu = MissionConfig.neutre(typeMission); // service sans mission configurée : mission neutre
        } else {
            voulu = config.type(typeMission)
                    .orElseThrow(() -> new IllegalArgumentException("Type de mission inconnu pour ce service"));
        }
        String code = voulu.code();
        // Contrôle de saisie : plus de mission sur une commande clôturée ou annulée, ni d'une étape déjà dépassée
        // (collecte alors que la commande est en traitement…). AVANT tout effet : rien n'est supprimé ni envoyé.
        AssignationMission.Decision decision = verifierAssignation(commande, voulu);
        if (!decision.autorisee()) {
            throw new IllegalArgumentException(decision.pourLeRefus(voulu.libelle()));
        }
        // Une affectation refusée ne doit pas empêcher d'en confier une autre à un autre agent
        affectationRepository.findByCommandeIdAndTypeAffectation(commandeId, code)
                .filter(x -> MissionProgression.REFUSEE.equals(x.getStatut()))
                .ifPresent(affectationRepository::delete);
        // Mission restée sans réponse : on la retire à son agent (le prestataire peut alors la confier à un autre)
        retraitMission.retirerSiSansReponse(commandeId, code, agent, acces.utilisateurId());
        affectationRepository.flush();

        // Messages clairs (400) plutôt qu'une erreur serveur : CommandeService les refuserait ensuite
        if (affectationRepository.findByCommandeIdAndTypeAffectation(commandeId, code).isPresent()) {
            throw new IllegalArgumentException("Une mission de ce type est déjà confiée pour cette commande");
        }
        if (agent.getDisponibilite() == null) {
            agent.setDisponibilite(true);   // ancienne ligne sans valeur : considéré libre
        }
        if (!agent.getDisponibilite()) {
            throw new IllegalArgumentException(nomComplet(agent) + " n'est pas disponible pour le moment");
        }

        commandeService.assignerAgent(commandeId, agentId, code);

        Affectation creee = affectationRepository.findByCommandeIdAndTypeAffectation(commandeId, code)
                .orElseThrow(() -> new IllegalStateException("Affectation introuvable après création"));
        TypeMission type = typeDe(creee, ctx);
        // CommandeService enregistre déjà la notification dans l'application ; ici, le push sur son téléphone
        pousser(agentId, "NOUVELLE_MISSION", "Nouvelle mission",
                type.libelle() + " — commande #" + commandeId + ". Ouvrez l'application pour répondre.");
        return versDto(creee, ctx);
    }

    // ═══════════════════════════════════════════════════════════════
    // POSITION ET DISPONIBILITÉ DE L'AGENT
    // ═══════════════════════════════════════════════════════════════

    /** L'agent envoie sa position (validée avant d'être gardée). */
    @Transactional
    public void actualiserPosition(Long agentId, Double latitude, Double longitude, Acces acces) {
        if (!Coordonnees.valides(latitude, longitude)) {
            throw new IllegalArgumentException(
                    "Position invalide : latitude entre -90 et 90, longitude entre -180 et 180");
        }
        Agent agent = chargerAgent(agentId);
        exigerLuiMeme(acces, agentId);
        agent.setPositionActuelle(Coordonnees.formater(latitude, longitude));
        agentRepository.save(agent);
    }

    /** L'agent se déclare disponible ou non. */
    @Transactional
    public boolean changerDisponibilite(Long agentId, boolean disponible, Acces acces) {
        Agent agent = chargerAgent(agentId);
        exigerLuiMeme(acces, agentId);
        agent.setDisponibilite(disponible);
        agentRepository.save(agent);
        return disponible;
    }

    // ═══════════════════════════════════════════════════════════════
    // MAPPER : Affectation → MissionAgentDTO
    // ═══════════════════════════════════════════════════════════════

    private MissionAgentDTO versDto(Affectation a, Contexte ctx) {
        MissionAgentDTO dto = new MissionAgentDTO();
        Commande commande = a.getCommande();
        Agent agent = a.getAgent();
        String statut = statutDe(a);

        ConfigurationService service = commande != null ? ctx.service(commande.getPrestataire()) : null;
        TypeMission type = MissionConfig.depuisJson(service != null ? service.getMissionsAgent() : null)
                .typeOuNeutre(a.getTypeAffectation());

        dto.setAffectationId(a.getId());
        dto.setCommandeId(commande != null ? commande.getId() : null);
        dto.setTypeMission(type.code());
        dto.setLibelle(type.libelle());
        dto.setIcone(type.icone());
        dto.setCouleur(type.couleur());
        dto.setConsignes(type.consignes());
        dto.setEtapeCommande(type.etapeCommande());
        dto.setLibelleService(service != null ? service.getLabelAffiche() : null);

        dto.setStatut(statut);
        dto.setEtapeCourante(a.getEtapeMission());
        int derniere = MissionProgression.indexDerniere(type, a.getEtapeMission());
        dto.setIndexEtape(derniere);
        dto.setDateAffectation(a.getDateAffectation());
        dto.setOrdrePassage(a.getOrdrePassage());
        dto.setZoneGeographique(a.getZoneGeographique());

        Map<String, LocalDateTime> journal = lireJournal(a.getJournalMission());
        List<EtapeDTO> etapes = new ArrayList<>();
        for (int i = 0; i < type.etapes().size(); i++) {
            Etape e = type.etapes().get(i);
            EtapeDTO d = new EtapeDTO();
            d.setCode(e.code());
            d.setLibelle(e.libelle());
            d.setCible(e.cible());
            d.setArrivee(e.arrivee());
            d.setPreuve(e.preuve());
            d.setPreuveObligatoire(e.preuveObligatoire());
            d.setChrono(e.chrono());
            d.setFait(i <= derniere);
            d.setFaitLe(journal.get(e.code()));
            etapes.add(d);
        }
        dto.setEtapes(etapes);
        if (!journal.isEmpty()) {
            dto.setDebutMission(journal.values().stream().min(Comparator.naturalOrder()).orElse(null));
            if (MissionProgression.TERMINEE.equals(statut)) {
                dto.setFinMission(journal.values().stream().max(Comparator.naturalOrder()).orElse(null));
            }
        }

        boolean ouverte = !MissionProgression.TERMINEE.equals(statut) && !MissionProgression.REFUSEE.equals(statut);
        Etape prochaine = ouverte ? MissionProgression.prochaine(type, a.getEtapeMission()) : null;
        dto.setProchaineEtape(prochaine != null ? prochaine.code() : null);
        String cible = prochaine != null ? prochaine.cible() : null;
        dto.setCibleCourante(cible);

        LieuDTO lieuClient = lieuClient(commande);
        LieuDTO lieuPrestataire = lieuPrestataire(commande, ctx);
        dto.setLieuClient(lieuClient);
        dto.setLieuPrestataire(lieuPrestataire);
        if (MissionConfig.CIBLE_CLIENT.equals(cible)) {
            dto.setPointCourant(lieuClient);
        } else if (MissionConfig.CIBLE_PRESTATAIRE.equals(cible)) {
            dto.setPointCourant(lieuPrestataire);
        }

        if (commande != null) {
            dto.setClient(contact(commande.getClient(), null));
            Prestataire p = commande.getPrestataire();
            dto.setPrestataire(contact(p, p != null ? p.getNomCommercial() : null));
            dto.setStatutCommande(commande.getStatutCommande() != null ? commande.getStatutCommande().name() : null);
            dto.setEtapeCommandeCourante(commande.getEtapeCourante());
            dto.setContenu(commande.getDescriptionColis());
            dto.setModeDepot(commande.getModeDepot());
            dto.setMontantTotal(commande.getMontantTotal());
        }

        if (agent != null) {
            PositionDTO position = new PositionDTO();
            position.setId(agent.getId());
            position.setNom(nomComplet(agent));
            position.setTelephone(agent.getTelephone());
            // Vie privée : la dernière position connue de l'agent n'est diffusée que pendant la mission
            // (acceptée ou en cours). Avant son accord, après la fin ou après un refus, elle reste privée.
            if (MissionProgression.CONFIRMEE.equals(statut) || MissionProgression.EN_COURS.equals(statut)) {
                Coordonnees.lire(agent.getPositionActuelle()).ifPresent(p -> {
                    position.setLatitude(p.latitude());
                    position.setLongitude(p.longitude());
                });
            }
            dto.setAgent(position);
        }
        return dto;
    }

    /** Où est le client : épingle de la commande, sinon coordonnées du compte, sinon adresse écrite. */
    private LieuDTO lieuClient(Commande commande) {
        LieuDTO l = new LieuDTO();
        if (commande == null) {
            return l;
        }
        Client client = commande.getClient();
        if (client != null) {
            l.setNom(nomComplet(client));
            l.setTelephone(client.getTelephone());
        }
        Optional<LieuCommande> saisi = commande.getId() == null
                ? Optional.empty() : lieuCommandeRepository.findByCommandeId(commande.getId());
        String adresse = saisi.map(LieuCommande::getAdresse).filter(s -> !s.isBlank()).orElse(null);
        if (adresse == null && client != null && client.getAdressePrincipale() != null
                && !client.getAdressePrincipale().isBlank()) {
            adresse = client.getAdressePrincipale().trim();
        }
        l.setAdresse(adresse);
        saisi.ifPresent(s -> {
            l.setRepere(s.getRepere());
            l.setOrigine(s.getOrigine());
        });

        if (saisi.isPresent() && Coordonnees.valides(saisi.get().getLatitude(), saisi.get().getLongitude())) {
            l.setLatitude(saisi.get().getLatitude());
            l.setLongitude(saisi.get().getLongitude());
            l.setPrecision("EXACTE");
            return l;
        }
        Optional<Coordonnees.Point> compte = client != null
                ? Coordonnees.lire(client.getCoordonneesGPS()) : Optional.empty();
        if (compte.isPresent()) {
            l.setLatitude(compte.get().latitude());
            l.setLongitude(compte.get().longitude());
            l.setPrecision("COMPTE");
            return l;
        }
        l.setPrecision(adresse != null ? "ADRESSE" : "AUCUNE");
        return l;
    }

    /** Où est le prestataire : position de son atelier (vitrine), sinon sa zone écrite. */
    private LieuDTO lieuPrestataire(Commande commande, Contexte ctx) {
        LieuDTO l = new LieuDTO();
        Prestataire p = commande != null ? commande.getPrestataire() : null;
        if (p == null) {
            return l;
        }
        String nom = p.getNomCommercial();
        l.setNom(nom != null && !nom.isBlank() ? nom.trim() : nomComplet(p));
        l.setTelephone(p.getTelephone());
        String adresse = p.getZoneCouverture();
        l.setAdresse(adresse != null && !adresse.isBlank() ? adresse.trim() : null);
        ProfilVitrine profil = ctx.profil(p);
        if (profil != null && Coordonnees.valides(profil.getLatitude(), profil.getLongitude())) {
            l.setLatitude(profil.getLatitude());
            l.setLongitude(profil.getLongitude());
            l.setPrecision("EXACTE");
        } else {
            l.setPrecision(l.getAdresse() != null ? "ADRESSE" : "AUCUNE");
        }
        return l;
    }

    private ContactDTO contact(Acteur acteur, String nomAffiche) {
        if (acteur == null) {
            return null;
        }
        ContactDTO c = new ContactDTO();
        c.setId(acteur.getId());
        c.setNom(nomAffiche != null && !nomAffiche.isBlank() ? nomAffiche.trim() : nomComplet(acteur));
        c.setTelephone(acteur.getTelephone());
        return c;
    }

    private LieuCommandeDTO versLieuDto(LieuCommande l) {
        LieuCommandeDTO dto = new LieuCommandeDTO();
        dto.setCommandeId(l.getCommandeId());
        dto.setAdresse(l.getAdresse());
        dto.setLatitude(l.getLatitude());
        dto.setLongitude(l.getLongitude());
        dto.setRepere(l.getRepere());
        dto.setOrigine(l.getOrigine());
        dto.setDateMiseAJour(l.getDateMiseAJour());
        return dto;
    }

    // ═══════════════════════════════════════════════════════════════
    // Petits outils
    // ═══════════════════════════════════════════════════════════════

    /** Cache d'un appel : évite de relire la configuration et la vitrine pour chaque mission d'une liste. */
    private final class Contexte {
        private final Map<Long, Optional<ConfigurationService>> services = new HashMap<>();
        private final Map<Long, Optional<ProfilVitrine>> profils = new HashMap<>();

        ConfigurationService service(Prestataire p) {
            if (p == null || p.getId() == null) {
                return null;
            }
            return services.computeIfAbsent(p.getId(), id -> configPrestataireRepository.findByPrestataireId(id)
                    .map(ConfigPrestataire::getConfigurationService)).orElse(null);
        }

        ProfilVitrine profil(Prestataire p) {
            if (p == null || p.getId() == null) {
                return null;
            }
            return profils.computeIfAbsent(p.getId(), id -> profilVitrineRepository.findById(id)).orElse(null);
        }
    }

    private MissionConfig configDe(Commande commande, Contexte ctx) {
        ConfigurationService service = ctx.service(commande.getPrestataire());
        return MissionConfig.depuisJson(service != null ? service.getMissionsAgent() : null);
    }

    private TypeMission typeDe(Affectation a, Contexte ctx) {
        MissionConfig config = a.getCommande() != null ? configDe(a.getCommande(), ctx) : MissionConfig.parDefaut();
        return config.typeOuNeutre(a.getTypeAffectation());
    }

    /** « Peut-on encore confier cette mission ? » (règle de la couche 1) appliquée à cette commande et à ce type. */
    private static AssignationMission.Decision verifierAssignation(Commande commande, TypeMission type) {
        return AssignationMission.verifier(
                commande.getStatutCommande() == null ? null : commande.getStatutCommande().name(),
                commande.getEtapeCourante(), commande.getEtapesEffectives(), type.etapeCommande());
    }

    private static Etape trouverEtape(TypeMission type, String code) {
        if (code == null) {
            return null;
        }
        int i = type.indexDe(code);
        return i < 0 ? null : type.etapes().get(i);
    }

    private static String statutDe(Affectation a) {
        String s = a.getStatut();
        return (s == null || s.isBlank()) ? MissionProgression.EN_ATTENTE : s.trim().toUpperCase(Locale.ROOT);
    }

    /** L'agent a-t-il déjà envoyé la preuve de ce type pour cette commande, depuis son affectation ? */
    private boolean preuveFournie(Long commandeId, String typePreuve, Long agentId, LocalDateTime depuis) {
        if (typePreuve == null) {
            return true;
        }
        return preuveRealisationRepository.findByCommandeId(commandeId).stream().anyMatch(p ->
                p.getType() != null && p.getType().name().equals(typePreuve)
                        && Objects.equals(p.getActeurId(), agentId)
                        && (depuis == null || p.getDate() == null || !p.getDate().isBefore(depuis)));
    }

    /** Remet l'agent « disponible » s'il n'a plus aucune autre mission en attente ou en cours. */
    private void libererSiPlusRienAFaire(Agent agent, Long affectationAIgnorer) {
        if (agent == null) {
            return;
        }
        boolean autreActive = affectationRepository.findByAgentId(agent.getId()).stream()
                .anyMatch(x -> !Objects.equals(x.getId(), affectationAIgnorer)
                        && STATUTS_ACTIFS.contains(statutDe(x)));
        if (!autreActive) {
            agent.setDisponibilite(true);
            agentRepository.save(agent);
        }
    }

    private Map<String, LocalDateTime> lireJournal(String json) {
        Map<String, LocalDateTime> journal = new LinkedHashMap<>();
        if (json == null || json.isBlank()) {
            return journal;
        }
        try {
            JsonNode racine = objectMapper.readTree(json);
            racine.fields().forEachRemaining(entree -> {
                try {
                    journal.put(entree.getKey(), LocalDateTime.parse(entree.getValue().asText()));
                } catch (RuntimeException ignoree) {
                    // une date illisible est ignorée : le journal ne casse jamais l'affichage
                }
            });
        } catch (Exception e) {
            log.warn("Journal de mission illisible, ignoré : {}", e.toString());
        }
        return journal;
    }

    private String ecrireJournal(Map<String, LocalDateTime> journal) {
        Map<String, String> texte = new LinkedHashMap<>();
        journal.forEach((code, date) -> texte.put(code, date.toString()));
        try {
            return objectMapper.writeValueAsString(texte);
        } catch (Exception e) {
            throw new IllegalStateException("Impossible d'enregistrer le journal de la mission", e);
        }
    }

    /** Écrit dans le journal de la commande (EvenementSuivi), sans changer son statut. */
    private void tracer(Commande commande, String type, String message, Long acteurId) {
        String statut = commande.getStatutCommande() != null ? commande.getStatutCommande().name() : null;
        evenementSuiviService.enregistrer(commande.getId(), statut, statut, type, message, acteurId);
    }

    /** Notification dans l'application + notification push ; un échec du push n'annule jamais l'action. */
    private void prevenir(Long destinataireId, String type, String titre, String message) {
        if (destinataireId == null) {
            return;
        }
        notificationService.envoyer(destinataireId, type, message);
        try {
            fcmService.envoyerNotification(destinataireId, titre, message, type);
        } catch (RuntimeException e) {
            log.warn("Notification push ignorée : {}", e.toString());
        }
    }

    /** Push seul (la notification dans l'application existe déjà) ; un échec n'annule jamais l'action. */
    private void pousser(Long destinataireId, String type, String titre, String message) {
        if (destinataireId == null) {
            return;
        }
        try {
            fcmService.envoyerNotification(destinataireId, titre, message, type);
        } catch (RuntimeException e) {
            log.warn("Notification push ignorée : {}", e.toString());
        }
    }

    private static Long idClient(Commande commande) {
        return commande.getClient() != null ? commande.getClient().getId() : null;
    }

    private static Long idPrestataire(Commande commande) {
        return commande.getPrestataire() != null ? commande.getPrestataire().getId() : null;
    }

    private static String nomComplet(Acteur a) {
        if (a == null) {
            return "";
        }
        String prenom = a.getPrenom() != null ? a.getPrenom().trim() : "";
        String nom = a.getNom() != null ? a.getNom().trim() : "";
        return (prenom + " " + nom).trim();
    }

    private static String nettoyer(String texte, int max) {
        if (texte == null) {
            return "";
        }
        String t = texte.trim();
        return t.length() > max ? t.substring(0, max).trim() : t;
    }

    // ── Chargements ──

    private Affectation chargerAffectation(Long id) {
        return affectationRepository.findById(id).orElseThrow(() -> new Introuvable("Mission introuvable"));
    }

    private Commande chargerCommande(Long id) {
        return commandeRepository.findById(id).orElseThrow(() -> new Introuvable("Commande introuvable"));
    }

    private Agent chargerAgent(Long id) {
        return agentRepository.findById(id).orElseThrow(() -> new Introuvable("Agent introuvable"));
    }

    // ── Droits ──

    private static boolean estAgentDe(Acces acces, Affectation a) {
        return a.getAgent() != null && acces.agent() && acces.estUtilisateur(a.getAgent().getId());
    }

    private static boolean estPrestataireDe(Acces acces, Commande c) {
        return c != null && c.getPrestataire() != null
                && acces.prestataire() && acces.estUtilisateur(c.getPrestataire().getId());
    }

    private static boolean estClientDe(Acces acces, Commande c) {
        return c != null && c.getClient() != null
                && acces.client() && acces.estUtilisateur(c.getClient().getId());
    }

    /** Seul l'agent de la mission (ou un administrateur) la fait avancer. */
    private static void exigerAgentDe(Acces acces, Affectation a) {
        if (!acces.admin() && !estAgentDe(acces, a)) {
            throw new AccesRefuse("Cette mission n'est pas la vôtre");
        }
    }

    private static void exigerPrestataireDe(Acces acces, Commande c) {
        if (!acces.admin() && !estPrestataireDe(acces, c)) {
            throw new AccesRefuse("Réservé au prestataire de cette commande");
        }
    }

    private static void exigerLuiMeme(Acces acces, Long agentId) {
        if (!acces.admin() && !(acces.agent() && acces.estUtilisateur(agentId))) {
            throw new AccesRefuse("Accès refusé");
        }
    }

    /** Le client, le prestataire, un agent affecté ou un administrateur ; renvoie l'origine à inscrire. */
    private String exigerAccesAuLieu(Acces acces, Commande commande) {
        if (acces.admin()) {
            return ORIGINE_ADMIN;
        }
        if (estClientDe(acces, commande)) {
            return ORIGINE_CLIENT;
        }
        if (estPrestataireDe(acces, commande)) {
            return ORIGINE_PRESTATAIRE;
        }
        if (acces.agent() && affectationRepository.findByCommandeId(commande.getId()).stream()
                .anyMatch(a -> estAgentDe(acces, a))) {
            return ORIGINE_AGENT;
        }
        throw new AccesRefuse("Accès refusé");
    }
}