package com.serviprox.serviprox_backend.service;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.serviprox.serviprox_backend.dto.FicheEtapeDTO;
import com.serviprox.serviprox_backend.dto.FicheEtapeDTO.BlocageDTO;
import com.serviprox.serviprox_backend.dto.FicheEtapeDTO.ChampDTO;
import com.serviprox.serviprox_backend.dto.FicheEtapeDTO.FicheRefDTO;
import com.serviprox.serviprox_backend.dto.FicheEtapeDTO.RendezVousDTO;
import com.serviprox.serviprox_backend.entity.Acteur;
import com.serviprox.serviprox_backend.entity.Commande;
import com.serviprox.serviprox_backend.entity.ConfigPrestataire;
import com.serviprox.serviprox_backend.entity.ConfigurationService;
import com.serviprox.serviprox_backend.entity.FicheEtape;
import com.serviprox.serviprox_backend.entity.PreuveRealisation;
import com.serviprox.serviprox_backend.enums.StatutCommande;
import com.serviprox.serviprox_backend.repository.AffectationRepository;
import com.serviprox.serviprox_backend.repository.CommandeRepository;
import com.serviprox.serviprox_backend.repository.ConfigPrestataireRepository;
import com.serviprox.serviprox_backend.repository.FicheEtapeRepository;
import com.serviprox.serviprox_backend.repository.PreuveRealisationRepository;
import com.serviprox.serviprox_backend.service.FichesConfig.Champ;
import com.serviprox.serviprox_backend.service.FichesConfig.Creneau;
import com.serviprox.serviprox_backend.service.FichesConfig.Fiche;
import com.serviprox.serviprox_backend.service.FichesConfig.Situation;
import lombok.RequiredArgsConstructor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;

/**
 * ═══════════════════════════════════════════════════════════════════
 * Les fiches d'étape : un formulaire à remplir à un moment de la commande, pour TOUS les services
 * ═══════════════════════════════════════════════════════════════════
 *
 * COUCHE 1 (ce fichier, jamais modifié quand un service est ajouté)
 *   • qui voit quelle fiche, qui la remplit, quand (étape atteinte, étape dépassée) ;
 *   • la saisie est contrôlée champ par champ, enregistrée avec la définition de la fiche (FicheEtape),
 *     tracée dans le journal de la commande et notifiée à la personne concernée ;
 *   • une fiche « bloquante » signale qu'il manque quelque chose avant de quitter l'étape ;
 *   • une fiche qui range une date, une heure et une durée devient un rendez-vous de l'agenda du
 *     prestataire, avec détection des chevauchements.
 *
 * COUCHE 2 (lue, jamais devinée)
 *   Les fiches elles-mêmes (titres, champs, bornes, étape, acteur, message) viennent de
 *   ConfigurationService.fichesEtapes, via FichesConfig. Aucune méthode de cette classe ne teste le
 *   type de service ni le code d'une fiche : un nouveau service = un nouveau JSON, pas du Java.
 *
 * Ce service ne modifie NI Commande, NI CommandeService. Le blocage est un CONSEIL que l'application
 * lit avant de faire avancer la commande (elle laisse passer si ce service ne répond pas).
 */
@Service
@RequiredArgsConstructor
public class FicheEtapeService {

    private static final Logger log = LoggerFactory.getLogger(FicheEtapeService.class);

    public static final String TYPE_JOURNAL = "FICHE_ENREGISTREE";
    public static final String TYPE_NOTIFICATION = "FICHE";

    private static final String ROLE_ADMIN = "ADMIN";
    private static final String ACTEUR_CLIENT = FichesConfig.ACTEUR_CLIENT;
    private static final String ACTEUR_PRESTATAIRE = FichesConfig.ACTEUR_PRESTATAIRE;
    private static final String ACTEUR_AGENT = FichesConfig.ACTEUR_AGENT;
    private static final String CONFIRME = "CONFIRME";
    private static final String DEMANDE = "DEMANDE";
    private static final int PERIODE_MAX_AGENDA_JOURS = 93;
    private static final DateTimeFormatter JOUR = DateTimeFormatter.ofPattern("dd/MM/yyyy");
    private static final DateTimeFormatter HEURE = DateTimeFormatter.ofPattern("HH:mm");
    private static final TypeReference<List<String>> LISTE_DE_TEXTES = new TypeReference<>() {
    };
    private static final TypeReference<LinkedHashMap<String, Object>> TABLE = new TypeReference<>() {
    };

    private final FicheEtapeRepository ficheEtapeRepository;
    private final CommandeRepository commandeRepository;
    private final ConfigPrestataireRepository configPrestataireRepository;
    private final AffectationRepository affectationRepository;
    private final PreuveRealisationRepository preuveRealisationRepository;
    private final NotificationService notificationService;
    private final FcmService fcmService;
    private final EvenementSuiviService evenementSuiviService;
    private final ObjectMapper objectMapper;

    // ═══════════════════════════════════════════════════════════════
    // Qui appelle ? (rempli par le contrôleur à partir du JWT)
    // ═══════════════════════════════════════════════════════════════

    /** L'identité de l'appelant : son numéro (celui du JWT) et son rôle. */
    public record Acces(Long utilisateurId, boolean admin, boolean client, boolean prestataire, boolean agent) {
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

    /** Le créneau choisi chevauche un rendez-vous déjà confirmé : le contrôleur répond 409. */
    public static class ConflitAgenda extends RuntimeException {
        public ConflitAgenda(String message) {
            super(message);
        }
    }

    // ═══════════════════════════════════════════════════════════════
    // LECTURES
    // ═══════════════════════════════════════════════════════════════

    /**
     * Les fiches d'une commande vues par l'appelant, dans l'ordre des étapes : celles qu'il a le droit
     * de voir, avec ce qu'il peut en faire (modifiable, bloqueMaintenant…).
     */
    @Transactional(readOnly = true)
    public List<FicheEtapeDTO> fichesDeLaCommande(Long commandeId, Acces acces) {
        Commande commande = chargerCommande(commandeId);
        Vue v = vue(commande, exigerRole(acces, commande));
        return lister(v);
    }

    /** Peut-on quitter l'étape où en est la commande ? Un conseil, pas une interdiction côté serveur. */
    @Transactional(readOnly = true)
    public BlocageDTO blocage(Long commandeId, Acces acces) {
        Commande commande = chargerCommande(commandeId);
        Vue v = vue(commande, exigerRole(acces, commande));
        BlocageDTO b = new BlocageDTO();
        if (!v.ouverte) {
            return b;
        }
        List<Fiche> manquantes = FichesConfig.bloquantes(v.config.fiches(), codesComplets(v), v.etapes, v.position);
        List<Fiche> visibles = new ArrayList<>();
        for (Fiche f : manquantes) {
            if (visible(v, f)) {
                visibles.add(f);
            }
        }
        if (visibles.isEmpty()) {
            return b;
        }
        boolean dur = false;
        for (Fiche f : visibles) {
            FicheRefDTO ref = new FicheRefDTO();
            ref.setCode(f.code());
            ref.setTitre(f.titre());
            ref.setActeur(f.acteur());
            b.getFiches().add(ref);
            if (f.acteur().equals(v.role)) {
                dur = true;
            }
        }
        b.setBloque(true);
        b.setDur(dur);
        b.setMessage(dur ? messageDur(visibles, v.role) : messageSouple(visibles));
        return b;
    }

    /** Les fiches que le client remplit en commandant (étape « CREE »), pour ce prestataire. */
    @Transactional(readOnly = true)
    public List<FicheEtapeDTO> fichesDeCreation(Long prestataireId) {
        List<FicheEtapeDTO> r = new ArrayList<>();
        for (Fiche f : fichesACreer(configDuPrestataire(prestataireId))) {
            FicheEtapeDTO d = enteteDto(f);
            d.setEtape(FichesConfig.ETAPE_CREATION);
            d.setChamps(champsDto(f));
            d.setAtteinte(true);
            d.setModifiable(true);
            r.add(d);
        }
        return r;
    }

    /**
     * Contrôle, AVANT de créer la commande, ce que le client a saisi dans les fiches de création.
     * Lève IllegalArgumentException avec un message en français prêt à afficher.
     *
     * @param saisies code de la fiche → valeurs saisies
     */
    @Transactional(readOnly = true)
    public void verifierCreation(Long prestataireId, Map<String, Map<String, Object>> saisies) {
        LocalDate aujourdhui = LocalDate.now();
        Map<String, Map<String, Object>> recues = new LinkedHashMap<>();
        if (saisies != null) {
            saisies.forEach((code, valeurs) -> {
                String cle = FichesConfig.cle(code);
                if (!cle.isEmpty() && valeurs != null) {
                    recues.put(cle, valeurs);
                }
            });
        }
        for (Fiche f : fichesACreer(configDuPrestataire(prestataireId))) {
            Map<String, Object> valeurs = recues.get(f.code());
            if (valeurs == null) {
                if (f.bloquante() || aDesChampsRequis(f)) {
                    throw new IllegalArgumentException("Remplissez d'abord la fiche « " + f.titre() + " »");
                }
                continue;
            }
            FichesConfig.valider(f, valeurs, aujourdhui);
        }
    }

    /**
     * L'agenda d'un prestataire entre deux dates (inclusives). Le prestataire (et l'administrateur) voient
     * tout : rendez-vous confirmés et demandes en attente, avec le client. Les autres ne voient que les
     * créneaux CONFIRMÉS, sans aucun détail (pour savoir quand le prestataire est déjà pris).
     */
    @Transactional(readOnly = true)
    public List<RendezVousDTO> agenda(Long prestataireId, LocalDate du, LocalDate au, Acces acces) {
        if (acces == null || acces.utilisateurId() == null) {
            throw new AccesRefuse("Connexion requise");
        }
        boolean complet = acces.admin()
                || (acces.prestataire() && Objects.equals(acces.utilisateurId(), prestataireId));
        LocalDate debut = du != null ? du : LocalDate.now();
        LocalDate fin = au != null ? au : debut.plusDays(30);
        if (fin.isBefore(debut)) {
            throw new IllegalArgumentException("La date de fin précède la date de début");
        }
        if (debut.plusDays(PERIODE_MAX_AGENDA_JOURS).isBefore(fin)) {
            throw new IllegalArgumentException("Période trop longue (" + PERIODE_MAX_AGENDA_JOURS + " jours au plus)");
        }
        List<Occupation> occupations = occupations(prestataireId);
        // Une demande n'apparaît plus dès que son rendez-vous est confirmé.
        Set<Long> commandesConfirmees = new HashSet<>();
        for (Occupation o : occupations) {
            if (o.confirme) {
                commandesConfirmees.add(o.commande.getId());
            }
        }
        List<Occupation> retenues = new ArrayList<>();
        for (Occupation o : occupations) {
            LocalDate jour = o.creneau.date();
            if (jour.isBefore(debut) || jour.isAfter(fin)) {
                continue;
            }
            if (!o.confirme && (!complet || commandesConfirmees.contains(o.commande.getId()))) {
                continue;
            }
            retenues.add(o);
        }
        retenues.sort(Comparator.comparing((Occupation o) -> o.creneau.debutComplet()));
        List<RendezVousDTO> r = new ArrayList<>();
        for (Occupation o : retenues) {
            RendezVousDTO d = new RendezVousDTO();
            d.setStatut(o.confirme ? CONFIRME : DEMANDE);
            d.setDate(o.creneau.date().toString());
            d.setDebut(o.creneau.debut().format(HEURE));
            d.setFin(o.creneau.fin().toLocalTime().format(HEURE));
            d.setDureeMinutes(o.creneau.dureeMinutes());
            if (complet) {
                d.setCommandeId(o.commande.getId());
                d.setFicheCode(o.code);
                d.setTitre(o.titre);
                d.setClient(nomComplet(o.commande.getClient()));
                d.setStatutCommande(nomStatut(o.commande));
            }
            r.add(d);
        }
        return r;
    }

    // ═══════════════════════════════════════════════════════════════
    // ÉCRITURE
    // ═══════════════════════════════════════════════════════════════

    /**
     * Remplit (ou corrige) une fiche.
     *
     * Règles : seule la personne désignée par la fiche (ou un administrateur) l'écrit ; l'étape doit être
     * atteinte ; une fiche déjà remplie n'est plus modifiable une fois l'étape dépassée (une fiche
     * jamais remplie peut l'être en rattrapage tant que la commande n'est pas terminée) ; une commande
     * annulée, clôturée ou en litige est figée. Si la fiche place un rendez-vous dans l'agenda du
     * prestataire et que le créneau (nouveau ou modifié) chevauche un rendez-vous confirmé, ConflitAgenda est
     * levée, sauf si forcer = true.
     */
    @Transactional
    public FicheEtapeDTO enregistrer(Long commandeId, String code, Map<String, Object> valeurs,
                                     boolean forcer, Acces acces) {
        Commande commande = chargerCommande(commandeId);
        String role = exigerRole(acces, commande);
        Vue v = vue(commande, role);
        Fiche fiche = v.config.fiche(code).orElseThrow(() -> new Introuvable("Fiche introuvable"));
        if (!ROLE_ADMIN.equals(role) && !fiche.acteur().equals(role)) {
            throw new AccesRefuse("Cette fiche est à remplir par " + qui(fiche.acteur()) + ".");
        }
        if (!v.ouverte) {
            throw new IllegalArgumentException(messageCommandeFermee(commande));
        }
        Situation s = FichesConfig.situation(v.etapes, v.position, fiche);
        if (!s.applicable()) {
            throw new IllegalArgumentException("Cette fiche ne concerne pas cette commande.");
        }
        if (!s.atteinte()) {
            throw new IllegalArgumentException(
                    "Cette étape n'est pas encore atteinte : la fiche sera disponible plus tard.");
        }
        FicheEtape existante = v.saisies.get(fiche.code());
        if (existante != null && s.passee()) {
            throw new IllegalArgumentException("Cette fiche est figée : la commande a dépassé son étape.");
        }

        Map<String, Object> propres = FichesConfig.valider(fiche, valeurs, LocalDate.now());
        if (fiche.agenda() != null && ACTEUR_PRESTATAIRE.equals(fiche.acteur()) && !forcer
                && creneauModifie(fiche, existante, propres)) {
            verifierAgenda(commande, fiche, propres);
        }

        boolean premiere = existante == null;
        FicheEtape saisie = premiere ? new FicheEtape() : existante;
        if (premiere) {
            saisie.setCommande(commande);
            saisie.setCode(fiche.code());
            saisie.setDateCreation(LocalDateTime.now());
        }
        saisie.setEtape(fiche.etapeDans(v.etapes).orElse(fiche.etape()));
        saisie.setRoleActeur(role);
        saisie.setActeurId(acces.utilisateurId());
        saisie.setDonnees(ecrireValeurs(propres));
        saisie.setDefinition(FichesConfig.versJson(fiche));
        saisie.setDateMiseAJour(LocalDateTime.now());
        FicheEtape enregistree = ficheEtapeRepository.save(saisie);

        tracer(commande, "Fiche « " + fiche.titre() + " » " + (premiere ? "remplie" : "modifiée")
                + " par " + qui(role), acces.utilisateurId());
        if (premiere) {
            prevenir(commande, fiche, acces.utilisateurId());
        }

        v.saisies.put(fiche.code(), enregistree);
        return versDto(v, fiche, s, enregistree);
    }

    // ═══════════════════════════════════════════════════════════════
    // CONSTRUCTION DES RÉPONSES
    // ═══════════════════════════════════════════════════════════════

    private List<FicheEtapeDTO> lister(Vue v) {
        record Ligne(int ordre, FicheEtapeDTO dto) {
        }
        List<Ligne> lignes = new ArrayList<>();
        Set<String> configurees = new HashSet<>();
        for (Fiche f : v.config.fiches()) {
            configurees.add(f.code());
            Situation s = FichesConfig.situation(v.etapes, v.position, f);
            FicheEtape saisie = v.saisies.get(f.code());
            if (!s.applicable() && saisie == null) {
                continue; // ne concerne pas cette commande
            }
            Fiche affichee = f;
            if (saisie != null && (s.passee() || !s.applicable())) {
                // Figée : on montre la fiche telle qu'elle était quand elle a été remplie.
                Fiche figee = FichesConfig.depuisJsonUneFiche(saisie.getDefinition());
                if (figee != null) {
                    affichee = figee;
                }
            }
            if (!visible(v, affichee)) {
                continue;
            }
            int ordre = s.applicable()
                    ? FichesConfig.indexEtape(v.etapes, f.etapeDans(v.etapes).orElse(f.etape()))
                    : Integer.MAX_VALUE;
            lignes.add(new Ligne(ordre, versDto(v, affichee, s, saisie)));
        }
        // Fiches déjà remplies dont la configuration a disparu : archivées, lisibles, jamais modifiables.
        List<FicheEtape> archivees = new ArrayList<>(v.saisies.values());
        archivees.sort(Comparator.comparing(FicheEtape::getId, Comparator.nullsLast(Comparator.naturalOrder())));
        for (FicheEtape saisie : archivees) {
            if (configurees.contains(saisie.getCode())) {
                continue;
            }
            Fiche figee = FichesConfig.depuisJsonUneFiche(saisie.getDefinition());
            if (figee == null || !visible(v, figee)) {
                continue;
            }
            lignes.add(new Ligne(Integer.MAX_VALUE, versDto(v, figee, new Situation(false, true, true), saisie)));
        }
        lignes.sort(Comparator.comparingInt(Ligne::ordre));
        List<FicheEtapeDTO> r = new ArrayList<>();
        for (Ligne l : lignes) {
            r.add(l.dto());
        }
        return r;
    }

    private FicheEtapeDTO versDto(Vue v, Fiche f, Situation s, FicheEtape saisie) {
        FicheEtapeDTO d = enteteDto(f);
        d.setCommandeId(v.commande.getId());
        d.setEtape(saisie != null && saisie.getEtape() != null && !s.applicable()
                ? saisie.getEtape()
                : f.etapeDans(v.etapes).orElse(f.etape()));
        d.setChamps(champsDto(f));
        d.setPreuveFournie(f.preuve() != null && v.preuves.contains(f.preuve()));
        d.setAtteinte(s.atteinte());
        d.setPassee(s.passee());

        boolean remplie = saisie != null;
        d.setRemplie(remplie);
        if (remplie) {
            d.setValeurs(lireValeurs(saisie));
            d.setAuteurRole(saisie.getRoleActeur());
            d.setAuteurId(saisie.getActeurId());
            d.setDateMiseAJour(saisie.getDateMiseAJour());
        }
        boolean roleOk = ROLE_ADMIN.equals(v.role) || f.acteur().equals(v.role);
        boolean modifiable = v.ouverte && roleOk && s.applicable() && s.atteinte() && (!remplie || !s.passee());
        d.setModifiable(modifiable);
        if (modifiable && !remplie) {
            d.setValeursInitiales(valeursInitiales(v, f));
        }
        boolean complete = remplie && (!f.preuveObligatoire() || d.isPreuveFournie());
        d.setBloqueMaintenant(v.ouverte && !complete
                && !FichesConfig.bloquantes(List.of(f), Set.of(), v.etapes, v.position).isEmpty());
        return d;
    }

    /** Le nom, la couleur, qui la remplit… : tout ce qui vient de la définition, sans l'état de la commande. */
    private static FicheEtapeDTO enteteDto(Fiche f) {
        FicheEtapeDTO d = new FicheEtapeDTO();
        d.setCode(f.code());
        d.setEtape(f.etape());
        d.setTitre(f.titre());
        d.setDescription(f.description());
        d.setIcone(f.icone());
        d.setCouleur(f.couleur());
        d.setActeur(f.acteur());
        d.setBloquante(f.bloquante());
        d.setPreuve(f.preuve());
        d.setPreuveObligatoire(f.preuveObligatoire());
        return d;
    }

    private static List<ChampDTO> champsDto(Fiche f) {
        List<ChampDTO> r = new ArrayList<>();
        for (Champ c : f.champs()) {
            ChampDTO d = new ChampDTO();
            d.setCode(c.code());
            d.setLabel(c.label());
            d.setType(c.type().name());
            d.setRequis(c.requis());
            d.setValeurs(new ArrayList<>(c.valeurs()));
            d.setUnite(c.unite());
            d.setMin(c.min());
            d.setMax(c.max());
            d.setEntier(c.entier());
            d.setLignes(c.lignes());
            d.setAide(c.aide());
            d.setAdresseSi(new ArrayList<>(c.adresseSi()));
            d.setFutur(c.futur());
            d.setPas(c.pas());
            r.add(d);
        }
        return r;
    }

    /** Valeurs proposées d'avance (« copieDe »), seulement si l'appelant a le droit de voir la fiche source. */
    private Map<String, Object> valeursInitiales(Vue v, Fiche f) {
        Map<String, Object> r = new LinkedHashMap<>();
        for (Champ c : f.champs()) {
            if (c.copieDe() == null) {
                continue;
            }
            int point = c.copieDe().indexOf('.');
            String codeSource = c.copieDe().substring(0, point);
            String champSource = c.copieDe().substring(point + 1);
            FicheEtape source = v.saisies.get(codeSource);
            if (source == null || codeSource.equals(f.code())) {
                continue;
            }
            Fiche definition = v.config.fiche(codeSource)
                    .orElseGet(() -> FichesConfig.depuisJsonUneFiche(source.getDefinition()));
            if (definition == null || !visible(v, definition)) {
                continue;
            }
            Object valeur = lireValeurs(source).get(champSource);
            if (valeur != null) {
                r.put(c.code(), valeur);
            }
        }
        return r;
    }

    /** Les fiches (de la configuration) dont la saisie est complète : remplies, avec leur photo si elle est exigée. */
    private Set<String> codesComplets(Vue v) {
        Set<String> r = new HashSet<>();
        for (Fiche f : v.config.fiches()) {
            if (v.saisies.containsKey(f.code())
                    && (!f.preuveObligatoire() || (f.preuve() != null && v.preuves.contains(f.preuve())))) {
                r.add(f.code());
            }
        }
        return r;
    }

    /** Le message dit seulement les fiches que CETTE personne doit remplir (les autres sont à d'autres acteurs). */
    private static String messageDur(List<Fiche> fiches, String role) {
        List<Fiche> siennes = new ArrayList<>();
        for (Fiche f : fiches) {
            if (f.acteur().equals(role)) {
                siennes.add(f);
            }
        }
        if (siennes.size() == 1) {
            return "Remplissez d'abord la fiche « " + siennes.get(0).titre() + " » avant de passer à l'étape suivante.";
        }
        StringBuilder sb = new StringBuilder("Remplissez d'abord ces fiches avant de passer à l'étape suivante : ");
        for (int i = 0; i < siennes.size(); i++) {
            sb.append(i == 0 ? "" : ", ").append("« ").append(siennes.get(i).titre()).append(" »");
        }
        return sb.append('.').toString();
    }

    private static String messageSouple(List<Fiche> fiches) {
        if (fiches.size() == 1) {
            Fiche f = fiches.get(0);
            return "La fiche « " + f.titre() + " » n'est pas encore remplie (à remplir par " + qui(f.acteur())
                    + "). Continuer quand même ?";
        }
        StringBuilder sb = new StringBuilder("Ces fiches ne sont pas encore remplies : ");
        for (int i = 0; i < fiches.size(); i++) {
            Fiche f = fiches.get(i);
            sb.append(i == 0 ? "" : ", ").append("« ").append(f.titre()).append(" » (").append(qui(f.acteur()))
                    .append(')');
        }
        return sb.append(". Continuer quand même ?").toString();
    }

    private static String messageCommandeFermee(Commande c) {
        StatutCommande st = c.getStatutCommande();
        String etat = st == StatutCommande.ANNULEE ? "annulée"
                : st == StatutCommande.CLOTUREE ? "clôturée" : "en litige";
        return "La commande est " + etat + " : la fiche ne peut plus être modifiée.";
    }

    // ═══════════════════════════════════════════════════════════════
    // AGENDA
    // ═══════════════════════════════════════════════════════════════

    /** Un créneau occupé dans l'agenda d'un prestataire. */
    private static final class Occupation {
        final Commande commande;
        final String code;
        final String titre;
        /** true : saisi par le prestataire (compte pour les chevauchements) ; false : souhait du client. */
        final boolean confirme;
        final Creneau creneau;

        Occupation(Commande commande, String code, String titre, boolean confirme, Creneau creneau) {
            this.commande = commande;
            this.code = code;
            this.titre = titre;
            this.confirme = confirme;
            this.creneau = creneau;
        }
    }

    /** Tous les créneaux des commandes encore actives de ce prestataire, d'après les fiches enregistrées. */
    private List<Occupation> occupations(Long prestataireId) {
        List<Occupation> r = new ArrayList<>();
        if (prestataireId == null) {
            return r;
        }
        for (FicheEtape saisie : ficheEtapeRepository.findByCommandePrestataireId(prestataireId)) {
            Commande c = saisie.getCommande();
            if (c == null || !estOuverte(c)) {
                continue; // une commande annulée, clôturée ou en litige libère son créneau
            }
            Fiche f = FichesConfig.depuisJsonUneFiche(saisie.getDefinition());
            if (f == null || f.agenda() == null) {
                continue;
            }
            Optional<Creneau> creneau = FichesConfig.creneau(f.agenda(), lireValeurs(saisie));
            if (creneau.isEmpty()) {
                continue;
            }
            r.add(new Occupation(c, saisie.getCode(), f.titre(), ACTEUR_PRESTATAIRE.equals(f.acteur()),
                    creneau.get()));
        }
        return r;
    }

    /**
     * Le créneau change-t-il ? Corriger une autre information d'un rendez-vous déjà confirmé (l'intervenant,
     * une consigne) ne refait pas le contrôle : le prestataire a déjà décidé de ce créneau.
     */
    private boolean creneauModifie(Fiche fiche, FicheEtape existante, Map<String, Object> propres) {
        if (existante == null) {
            return true;
        }
        Optional<Creneau> avant = FichesConfig.creneau(fiche.agenda(), lireValeurs(existante));
        Optional<Creneau> apres = FichesConfig.creneau(fiche.agenda(), propres);
        return avant.isEmpty() || !avant.equals(apres);
    }

    private void verifierAgenda(Commande commande, Fiche fiche, Map<String, Object> propres) {
        Optional<Creneau> nouveau = FichesConfig.creneau(fiche.agenda(), propres);
        if (nouveau.isEmpty()) {
            return;
        }
        Occupation premier = null;
        for (Occupation o : occupations(idPrestataire(commande))) {
            if (!o.confirme) {
                continue;
            }
            if (Objects.equals(o.commande.getId(), commande.getId()) && o.code.equals(fiche.code())) {
                continue; // c'est la fiche qu'on est en train de corriger
            }
            if (nouveau.get().chevauche(o.creneau)
                    && (premier == null || o.creneau.debutComplet().isBefore(premier.creneau.debutComplet()))) {
                premier = o;
            }
        }
        if (premier != null) {
            throw new ConflitAgenda("Ce créneau chevauche un rendez-vous déjà confirmé (le "
                    + premier.creneau.date().format(JOUR) + " de " + premier.creneau.debut().format(HEURE)
                    + " à " + premier.creneau.fin().toLocalTime().format(HEURE)
                    + "). Choisissez un autre horaire ou confirmez malgré tout.");
        }
    }

    // ═══════════════════════════════════════════════════════════════
    // VUE D'UNE COMMANDE
    // ═══════════════════════════════════════════════════════════════

    /** Tout ce qu'il faut savoir d'une commande pour répondre, calculé une seule fois. */
    private static final class Vue {
        final Commande commande;
        final String role;
        final FichesConfig config;
        final List<String> etapes;
        final String position;
        final boolean ouverte;
        final Map<String, FicheEtape> saisies = new LinkedHashMap<>();
        final Set<String> preuves = new HashSet<>();

        Vue(Commande commande, String role, FichesConfig config, List<String> etapes, String position,
            boolean ouverte) {
            this.commande = commande;
            this.role = role;
            this.config = config;
            this.etapes = etapes;
            this.position = position;
            this.ouverte = ouverte;
        }
    }

    private Vue vue(Commande commande, String role) {
        Vue v = new Vue(commande, role, configDe(commande), etapesDe(commande),
                FichesConfig.position(nomStatut(commande), commande.getEtapeCourante()), estOuverte(commande));
        for (FicheEtape saisie : ficheEtapeRepository.findByCommandeId(commande.getId())) {
            v.saisies.put(saisie.getCode(), saisie);
        }
        for (PreuveRealisation p : preuveRealisationRepository.findByCommandeId(commande.getId())) {
            if (p.getType() != null) {
                v.preuves.add(p.getType().name());
            }
        }
        return v;
    }

    /** Les fiches de CE prestataire : celles du service auquel il est rattaché (Couche 2). */
    private FichesConfig configDe(Commande commande) {
        return configDuPrestataire(idPrestataire(commande));
    }

    private FichesConfig configDuPrestataire(Long prestataireId) {
        if (prestataireId == null) {
            return FichesConfig.parDefaut();
        }
        Optional<ConfigPrestataire> cp = configPrestataireRepository.findByPrestataireId(prestataireId);
        ConfigurationService service = cp.map(ConfigPrestataire::getConfigurationService).orElse(null);
        return service == null ? FichesConfig.parDefaut() : FichesConfig.depuisJson(service.getFichesEtapes());
    }

    /** Les fiches du client à la commande : celles dont la PREMIÈRE étape citée est « CREE ». */
    private static List<Fiche> fichesACreer(FichesConfig config) {
        List<Fiche> r = new ArrayList<>();
        for (Fiche f : config.fiches()) {
            if (ACTEUR_CLIENT.equals(f.acteur()) && FichesConfig.cle(f.etape()).equals(FichesConfig.ETAPE_CREATION)) {
                r.add(f);
            }
        }
        return r;
    }

    private static boolean aDesChampsRequis(Fiche f) {
        for (Champ c : f.champs()) {
            if (c.requis()) {
                return true;
            }
        }
        return false;
    }

    /** Les étapes de la commande, figées à sa création (liste vide si elles sont illisibles). */
    private List<String> etapesDe(Commande commande) {
        String json = commande.getEtapesEffectives();
        if (json == null || json.isBlank()) {
            return List.of();
        }
        try {
            List<String> etapes = objectMapper.readValue(json, LISTE_DE_TEXTES);
            return etapes != null ? etapes : List.of();
        } catch (Exception e) {
            return List.of();
        }
    }

    private static String nomStatut(Commande commande) {
        return commande.getStatutCommande() != null ? commande.getStatutCommande().name() : "";
    }

    /** Une commande annulée, clôturée ou en litige ne bouge plus. */
    private static boolean estOuverte(Commande commande) {
        StatutCommande s = commande.getStatutCommande();
        return s != StatutCommande.ANNULEE && s != StatutCommande.CLOTUREE && s != StatutCommande.LITIGE;
    }

    private static boolean visible(Vue v, Fiche f) {
        return ROLE_ADMIN.equals(v.role) || f.visiblePar(v.role);
    }

    // ═══════════════════════════════════════════════════════════════
    // JSON
    // ═══════════════════════════════════════════════════════════════

    private Map<String, Object> lireValeurs(FicheEtape saisie) {
        String json = saisie.getDonnees();
        if (json == null || json.isBlank()) {
            return new LinkedHashMap<>();
        }
        try {
            Map<String, Object> m = objectMapper.readValue(json, TABLE);
            return m != null ? m : new LinkedHashMap<>();
        } catch (Exception e) {
            return new LinkedHashMap<>();
        }
    }

    private String ecrireValeurs(Map<String, Object> valeurs) {
        try {
            return objectMapper.writeValueAsString(valeurs);
        } catch (Exception e) {
            throw new IllegalStateException("Impossible d'enregistrer la fiche", e);
        }
    }

    // ═══════════════════════════════════════════════════════════════
    // JOURNAL ET NOTIFICATIONS
    // ═══════════════════════════════════════════════════════════════

    /** Écrit dans le journal de la commande (EvenementSuivi), sans changer son statut. */
    private void tracer(Commande commande, String message, Long acteurId) {
        String statut = nomStatut(commande);
        evenementSuiviService.enregistrer(commande.getId(), statut, statut, TYPE_JOURNAL, message, acteurId);
    }

    /** Prévient la personne désignée par la fiche (jamais celle qui vient de la remplir). */
    private void prevenir(Commande commande, Fiche fiche, Long auteurId) {
        if (fiche.notifie() == null) {
            return;
        }
        Long destinataire = ACTEUR_CLIENT.equals(fiche.notifie()) ? idClient(commande) : idPrestataire(commande);
        if (destinataire == null || destinataire.equals(auteurId)) {
            return;
        }
        String base = fiche.message() != null
                ? fiche.message()
                : "La fiche « " + fiche.titre() + " » a été remplie.";
        String message = base + " (commande #" + commande.getId() + ")";
        notificationService.envoyer(destinataire, TYPE_NOTIFICATION, message);
        try {
            fcmService.envoyerNotification(destinataire, "Commande #" + commande.getId(), message, TYPE_NOTIFICATION);
        } catch (RuntimeException e) {
            log.warn("Notification push ignorée : {}", e.toString());
        }
    }

    // ═══════════════════════════════════════════════════════════════
    // DROITS ET OUTILS
    // ═══════════════════════════════════════════════════════════════

    private Commande chargerCommande(Long id) {
        return commandeRepository.findById(id).orElseThrow(() -> new Introuvable("Commande introuvable"));
    }

    /** Qui est l'appelant par rapport à CETTE commande : ADMIN, CLIENT, PRESTATAIRE ou AGENT (sinon : refusé). */
    private String exigerRole(Acces acces, Commande commande) {
        if (acces == null || acces.utilisateurId() == null) {
            throw new AccesRefuse("Connexion requise");
        }
        if (acces.admin()) {
            return ROLE_ADMIN;
        }
        Long moi = acces.utilisateurId();
        if (acces.client() && Objects.equals(idClient(commande), moi)) {
            return ACTEUR_CLIENT;
        }
        if (acces.prestataire() && Objects.equals(idPrestataire(commande), moi)) {
            return ACTEUR_PRESTATAIRE;
        }
        if (acces.agent() && affectationRepository.findByCommandeId(commande.getId()).stream()
                .anyMatch(a -> a.getAgent() != null && Objects.equals(a.getAgent().getId(), moi))) {
            return ACTEUR_AGENT;
        }
        throw new AccesRefuse("Accès refusé");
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

    /** « le client », « le prestataire »… : pour les messages. */
    private static String qui(String role) {
        if (ACTEUR_CLIENT.equals(role)) {
            return "le client";
        }
        if (ACTEUR_PRESTATAIRE.equals(role)) {
            return "le prestataire";
        }
        if (ACTEUR_AGENT.equals(role)) {
            return "l'agent";
        }
        return "l'administrateur";
    }
}