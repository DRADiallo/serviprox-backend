package com.serviprox.serviprox_backend;

import com.serviprox.serviprox_backend.config.MissionDefauts;
import com.serviprox.serviprox_backend.dto.CommandeDTO;
import com.serviprox.serviprox_backend.dto.LivraisonClientDTO;
import com.serviprox.serviprox_backend.dto.NotificationDTO;
import com.serviprox.serviprox_backend.entity.Client;
import com.serviprox.serviprox_backend.entity.Commande;
import com.serviprox.serviprox_backend.entity.ConfigPrestataire;
import com.serviprox.serviprox_backend.entity.ConfigurationService;
import com.serviprox.serviprox_backend.entity.EvenementSuivi;
import com.serviprox.serviprox_backend.entity.Paiement;
import com.serviprox.serviprox_backend.entity.Prestataire;
import com.serviprox.serviprox_backend.enums.StatutCommande;
import com.serviprox.serviprox_backend.repository.AffectationRepository;
import com.serviprox.serviprox_backend.repository.CommandeRepository;
import com.serviprox.serviprox_backend.repository.ConfigPrestataireRepository;
import com.serviprox.serviprox_backend.repository.PaiementRepository;
import com.serviprox.serviprox_backend.service.CommandeService;
import com.serviprox.serviprox_backend.service.EvenementSuiviService;
import com.serviprox.serviprox_backend.service.FcmService;
import com.serviprox.serviprox_backend.service.LivraisonClientService;
import com.serviprox.serviprox_backend.service.MissionAgent;
import com.serviprox.serviprox_backend.service.NotificationService;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Objects;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Les frais de collecte et de livraison avec la base remplacée par de petites doublures en mémoire :
 *   • le bilan (fixerPrixReel) : la collecte entre dans le total, la livraison est seulement proposée ;
 *   • le frais de livraison fixé par le prestataire au moment de demander le paiement (fixerFrais) ;
 *   • le choix du client (choisir) : le frais de livraison entre dans le total ou en sort ;
 *   • ce que le client et le prestataire lisent (etat).
 */
class FraisLivraisonServiceTest {

    private static final long CLIENT = 7L;
    private static final long PRESTATAIRE = 5L;
    private static final long COMMANDE = 38L;

    private static final String ETAPES_PRESSING =
            "[\"CREE\",\"CONFIRMEE\",\"collecte\",\"traitement\",\"ATTENTE_PAIEMENT\",\"livraison\",\"CLOTUREE\"]";

    // ── Ce qui s'est passé ──────────────────────────────────────
    private Commande commande;
    private ConfigPrestataire config;
    private Paiement paiement;
    private int commandesEnregistrees = 0;
    private final List<String> notifications = new ArrayList<>();
    private final List<String> pushs = new ArrayList<>();
    private final List<String> evenements = new ArrayList<>();

    // ── Les doublures ───────────────────────────────────────────
    private final CommandeRepository commandes = (CommandeRepository) Proxy.newProxyInstance(
            CommandeRepository.class.getClassLoader(), new Class<?>[] {CommandeRepository.class},
            (proxy, m, args) -> {
                switch (m.getName()) {
                    case "findById":
                        return commande != null && Objects.equals(commande.getId(), args[0])
                                ? Optional.of(commande) : Optional.empty();
                    case "save":
                        commandesEnregistrees++;
                        return args[0];
                    default:
                        throw new UnsupportedOperationException(m.getName());
                }
            });

    private final AffectationRepository affectations = (AffectationRepository) Proxy.newProxyInstance(
            AffectationRepository.class.getClassLoader(), new Class<?>[] {AffectationRepository.class},
            (proxy, m, args) -> {
                if (m.getName().equals("findByCommandeId")) {
                    return Collections.emptyList();
                }
                throw new UnsupportedOperationException(m.getName());
            });

    private final ConfigPrestataireRepository configs = (ConfigPrestataireRepository) Proxy.newProxyInstance(
            ConfigPrestataireRepository.class.getClassLoader(), new Class<?>[] {ConfigPrestataireRepository.class},
            (proxy, m, args) -> {
                if (m.getName().equals("findByPrestataireId")) {
                    return Optional.ofNullable(config);
                }
                throw new UnsupportedOperationException(m.getName());
            });

    private final PaiementRepository paiements = (PaiementRepository) Proxy.newProxyInstance(
            PaiementRepository.class.getClassLoader(), new Class<?>[] {PaiementRepository.class},
            (proxy, m, args) -> {
                if (m.getName().equals("findByCommandeId")) {
                    return Optional.ofNullable(paiement);
                }
                throw new UnsupportedOperationException(m.getName());
            });

    private final NotificationService notificationService = new NotificationService(null) {
        @Override
        public NotificationDTO envoyer(Long destinataireId, String type, String message) {
            notifications.add(destinataireId + "|" + type + "|" + message);
            return null;
        }
    };

    private final FcmService fcmService = new FcmService(null) {
        @Override
        public void envoyerNotification(Long userId, String titre, String corps, String type) {
            pushs.add(userId + "|" + titre + "|" + corps + "|" + type);
        }
    };

    private final EvenementSuiviService evenementService = new EvenementSuiviService(null, null) {
        @Override
        public EvenementSuivi enregistrer(Long commandeId, String ancienStatut, String nouveauStatut,
                                          String type, String message, Long acteurId) {
            evenements.add(commandeId + "|" + ancienStatut + "|" + nouveauStatut + "|" + type
                    + "|" + message + "|" + acteurId);
            return null;
        }
    };

    private LivraisonClientService livraison() {
        return new LivraisonClientService(commandes, affectations, configs, paiements,
                notificationService, fcmService, evenementService);
    }

    private CommandeService commandeService() {
        return new CommandeService(commandes, null, null, null, evenementService, null, null,
                notificationService, fcmService, null);
    }

    // ── Les données ─────────────────────────────────────────────

    private static MissionAgent.Acces client() {
        return new MissionAgent.Acces(CLIENT, false, true, false, false);
    }

    private static MissionAgent.Acces prestataire() {
        return new MissionAgent.Acces(PRESTATAIRE, false, false, true, false);
    }

    private Commande uneCommande(StatutCommande statut, Boolean demandee, double total, Double fraisCollecte,
                                 Double fraisLivraison) {
        Client c = new Client();
        c.setId(CLIENT);
        Prestataire p = new Prestataire();
        p.setId(PRESTATAIRE);
        Commande cmd = new Commande();
        cmd.setId(COMMANDE);
        cmd.setClient(c);
        cmd.setPrestataire(p);
        cmd.setStatutCommande(statut);
        cmd.setLivraisonDemandee(demandee);
        cmd.setEtapesEffectives(ETAPES_PRESSING);
        cmd.setMontantTotal(total);
        cmd.setPrixCourseCollecte(fraisCollecte);
        cmd.setPrixCourseLivraison(fraisLivraison);
        commande = cmd;
        ConfigurationService s = new ConfigurationService();
        s.setTypeService("pressing");
        s.setAvecAgent(true);
        s.setMissionsAgent(MissionDefauts.PRESSING);
        config = new ConfigPrestataire();
        config.setConfigurationService(s);
        return cmd;
    }

    /** Au paiement : prestations 4 500 + collecte 500 = 5 000 ; livraison proposée 500. */
    private Commande auPaiement(Boolean demandee, Double fraisLivraison) {
        double total = 5000.0 + (Boolean.TRUE.equals(demandee) && fraisLivraison != null ? fraisLivraison : 0.0);
        return uneCommande(StatutCommande.ATTENTE_PAIEMENT, demandee, total, 500.0, fraisLivraison);
    }

    // ═════════ Le bilan : fixerPrixReel ═════════

    @Test
    void auBilanLeFraisDeCollecteEntreDansLeTotal() {
        uneCommande(StatutCommande.CREE, null, 4500.0, 0.0, 0.0);
        CommandeDTO dto = commandeService().fixerPrixReel(COMMANDE, 4500.0, 500.0, 0.0, null, PRESTATAIRE);
        assertEquals(4500.0, commande.getPrixParTypePrestations());
        assertEquals(500.0, commande.getPrixCourseCollecte());
        assertEquals(0.0, commande.getPrixCourseLivraison());
        assertEquals(5000.0, commande.getMontantTotal());
        assertEquals(5000.0, dto.getMontantTotal());
        assertEquals(500.0, dto.getPrixCourseCollecte());
        assertEquals(1, commandesEnregistrees);
    }

    @Test
    void auBilanLeFraisDeLivraisonEstSeulementPropose() {
        uneCommande(StatutCommande.CREE, null, 4500.0, 0.0, 0.0);
        CommandeDTO dto = commandeService().fixerPrixReel(COMMANDE, 4500.0, 500.0, 500.0, null, PRESTATAIRE);
        assertEquals(5000.0, commande.getMontantTotal(), "la livraison n'est pas encore choisie : elle ne compte pas");
        assertEquals(500.0, commande.getPrixCourseLivraison());
        assertEquals(500.0, dto.getPrixCourseLivraison());
        assertNull(dto.getLivraisonDemandee());
    }

    @Test
    void auBilanLeClientEstPreveniDeLaCollecteEtDeLaLivraisonEnOption() {
        uneCommande(StatutCommande.CREE, null, 4500.0, 0.0, 0.0);
        commandeService().fixerPrixReel(COMMANDE, 4500.0, 500.0, 500.0, null, PRESTATAIRE);
        assertEquals(1, pushs.size());
        assertEquals(CLIENT + "|💰 Prix réel fixé !|Votre commande #38 a été évaluée. Montant total : 5 000 FCFA."
                + " Dont frais de collecte : 500 FCFA. Livraison à domicile en option : +500 FCFA."
                + " Acceptez ou refusez !|PRIX_FIXE", pushs.get(0));
        assertEquals(1, notifications.size());
        assertEquals(CLIENT + "|PRIX_CONFIRME|Votre commande #38 a été vérifiée. Montant total : 5 000 FCFA."
                + " Dont frais de collecte : 500 FCFA. Livraison à domicile en option : +500 FCFA."
                + " Veuillez confirmer !", notifications.get(0));
        assertEquals(1, evenements.size());
        assertEquals("38|CREE|CREE|PRIX_FIXE|Prix réel fixé : 5 000 FCFA."
                        + " Dont frais de collecte : 500 FCFA. Livraison à domicile en option : +500 FCFA.|5",
                evenements.get(0));
    }

    @Test
    void sansFraisLeBilanResteCommeAvant() {
        uneCommande(StatutCommande.CREE, null, 4500.0, 0.0, 0.0);
        commandeService().fixerPrixReel(COMMANDE, 4500.0, null, null, null, PRESTATAIRE);
        assertEquals(4500.0, commande.getMontantTotal());
        assertEquals(0.0, commande.getPrixCourseCollecte());
        assertEquals(0.0, commande.getPrixCourseLivraison());
        assertEquals(CLIENT + "|💰 Prix réel fixé !|Votre commande #38 a été évaluée. Montant total : 4 500 FCFA."
                + " Acceptez ou refusez !|PRIX_FIXE", pushs.get(0));
        assertEquals("38|CREE|CREE|PRIX_FIXE|Prix réel fixé : 4 500 FCFA|5", evenements.get(0));
    }

    @Test
    void refaireLeBilanRemplaceLesFraisAuLieuDeLesAjouter() {
        uneCommande(StatutCommande.CREE, null, 4500.0, 0.0, 0.0);
        commandeService().fixerPrixReel(COMMANDE, 4500.0, 500.0, 500.0, null, PRESTATAIRE);
        commandeService().fixerPrixReel(COMMANDE, 4500.0, 300.0, 0.0, null, PRESTATAIRE);
        assertEquals(4800.0, commande.getMontantTotal());
        assertEquals(300.0, commande.getPrixCourseCollecte());
        assertEquals(0.0, commande.getPrixCourseLivraison());
    }

    @Test
    void unFraisNegatifEstRefuseSansRienChanger() {
        uneCommande(StatutCommande.CREE, null, 4500.0, 0.0, 0.0);
        IllegalArgumentException e = assertThrows(IllegalArgumentException.class,
                () -> commandeService().fixerPrixReel(COMMANDE, 4500.0, -1.0, 0.0, null, PRESTATAIRE));
        assertEquals("Les frais de collecte ne peuvent pas être négatifs", e.getMessage());
        assertThrows(IllegalArgumentException.class,
                () -> commandeService().fixerPrixReel(COMMANDE, 4500.0, 0.0, -1.0, null, PRESTATAIRE));
        assertEquals(4500.0, commande.getMontantTotal());
        assertEquals(0.0, commande.getPrixCourseCollecte());
        assertEquals(0, commandesEnregistrees);
        assertTrue(pushs.isEmpty());
        assertTrue(notifications.isEmpty());
        assertTrue(evenements.isEmpty());
    }

    @Test
    void siLeClientAdejaChoisiLaLivraisonLeBilanLaCompte() {
        uneCommande(StatutCommande.CREE, true, 4500.0, 0.0, 0.0);
        commandeService().fixerPrixReel(COMMANDE, 4500.0, 500.0, 500.0, null, PRESTATAIRE);
        assertEquals(5500.0, commande.getMontantTotal());
        assertTrue(pushs.get(0).contains(" Dont frais de livraison : 500 FCFA."));
    }

    // ═════════ Le choix du client : choisir ═════════

    @Test
    void choisirLaLivraisonAjouteLeFraisAuTotal() {
        auPaiement(null, 500.0);
        LivraisonClientDTO etat = livraison().choisir(COMMANDE, true, client());
        assertEquals(5500.0, commande.getMontantTotal());
        assertEquals(Boolean.TRUE, commande.getLivraisonDemandee());
        assertTrue(etat.getLivraisonDemandee());
        assertEquals(1, commandesEnregistrees);
        assertEquals("38|ATTENTE_PAIEMENT|ATTENTE_PAIEMENT|CHOIX_LIVRAISON|Le client demande la livraison à domicile"
                + " (frais de livraison : 500 FCFA, total : 5 500 FCFA)|7", evenements.get(0));
        assertEquals(PRESTATAIRE + "|CHOIX_LIVRAISON|Commande #38 : le client demande la livraison à domicile"
                + " (frais de livraison : 500 FCFA, total : 5 500 FCFA).", notifications.get(0));
    }

    @Test
    void choisirLeRetraitGardeLeTotal() {
        auPaiement(null, 500.0);
        livraison().choisir(COMMANDE, false, client());
        assertEquals(5000.0, commande.getMontantTotal());
        assertEquals(Boolean.FALSE, commande.getLivraisonDemandee());
        assertEquals("38|ATTENTE_PAIEMENT|ATTENTE_PAIEMENT|CHOIX_LIVRAISON|Le client récupérera sa commande lui-même"
                + " (total : 5 000 FCFA)|7", evenements.get(0));
    }

    @Test
    void changerDAvisFaitSuivreLeTotalDansLesDeuxSens() {
        auPaiement(null, 500.0);
        livraison().choisir(COMMANDE, true, client());
        assertEquals(5500.0, commande.getMontantTotal());
        livraison().choisir(COMMANDE, false, client());
        assertEquals(5000.0, commande.getMontantTotal());
        livraison().choisir(COMMANDE, true, client());
        assertEquals(5500.0, commande.getMontantTotal());
        assertEquals(3, commandesEnregistrees);
    }

    @Test
    void refaireLeMemeChoixNeCompteLeFraisQuUneFois() {
        auPaiement(null, 500.0);
        livraison().choisir(COMMANDE, true, client());
        livraison().choisir(COMMANDE, true, client());
        assertEquals(5500.0, commande.getMontantTotal());
        assertEquals(1, evenements.size(), "un seul changement à tracer");
        assertEquals(1, notifications.size());
    }

    @Test
    void lAjustementDuBilanEstGardeQuandLeClientChoisit() {
        // prestations 4 800 (ajustées au bilan) + collecte 500 = 5 300
        uneCommande(StatutCommande.ATTENTE_PAIEMENT, null, 5300.0, 500.0, 500.0);
        livraison().choisir(COMMANDE, true, client());
        assertEquals(5800.0, commande.getMontantTotal());
        livraison().choisir(COMMANDE, false, client());
        assertEquals(5300.0, commande.getMontantTotal());
    }

    @Test
    void sansFraisLeChoixNeTouchePasAuTotalNiAuxMessages() {
        auPaiement(null, 0.0);
        livraison().choisir(COMMANDE, true, client());
        assertEquals(5000.0, commande.getMontantTotal());
        assertEquals("38|ATTENTE_PAIEMENT|ATTENTE_PAIEMENT|CHOIX_LIVRAISON|Le client demande la livraison à domicile|7",
                evenements.get(0));
        assertEquals(PRESTATAIRE + "|CHOIX_LIVRAISON|Commande #38 : le client demande la livraison à domicile.",
                notifications.get(0));
    }

    @Test
    void sansFraisEnregistreLeChoixNeTouchePasAuTotal() {
        auPaiement(null, null);
        livraison().choisir(COMMANDE, true, client());
        assertEquals(5000.0, commande.getMontantTotal());
    }

    @Test
    void apresLePaiementLeChoixEtLeTotalNeBougentPlus() {
        auPaiement(true, 500.0);
        paiement = new Paiement();
        assertThrows(IllegalArgumentException.class, () -> livraison().choisir(COMMANDE, false, client()));
        assertEquals(5500.0, commande.getMontantTotal());
        assertEquals(Boolean.TRUE, commande.getLivraisonDemandee());
        assertEquals(0, commandesEnregistrees);
    }

    // ═════════ Ce que chacun lit : etat ═════════

    @Test
    void laReponseOuiMontreLeSupplementEtPasLaReponseNon() {
        auPaiement(null, 500.0);
        LivraisonClientDTO etat = livraison().etat(COMMANDE, client());
        assertEquals("Oui, livrez-moi (+500 FCFA)", etat.getReponseOui());
        assertEquals("Non, je viendrai récupérer ma commande", etat.getReponseNon());
    }

    @Test
    void sansFraisLaReponseOuiResteCommeAvant() {
        auPaiement(null, 0.0);
        assertEquals("Oui, livrez-moi", livraison().etat(COMMANDE, client()).getReponseOui());
        auPaiement(null, null);
        assertEquals("Oui, livrez-moi", livraison().etat(COMMANDE, client()).getReponseOui());
    }

    @Test
    void leClientVoitCeQueLaLivraisonCouteAvantDeChoisir() {
        auPaiement(null, 500.0);
        assertEquals("Avant de payer, dites-nous comment vous voulez recevoir votre commande."
                        + " La livraison à domicile coûte 500 FCFA de plus.",
                livraison().etat(COMMANDE, client()).getMessage());
    }

    @Test
    void leClientVoitLeTotalQuIlVaPayerQuandIlChoisitLaLivraison() {
        auPaiement(null, 500.0);
        LivraisonClientDTO etat = livraison().choisir(COMMANDE, true, client());
        assertEquals("Livraison à domicile choisie : elle aura lieu après votre paiement."
                + " Frais de livraison : 500 FCFA (total à payer : 5 500 FCFA).", etat.getMessage());
    }

    @Test
    void auRetraitLeMessageDuClientNeParleQueDuRetrait() {
        auPaiement(null, 500.0);
        LivraisonClientDTO etat = livraison().choisir(COMMANDE, false, client());
        assertEquals("Vous viendrez récupérer votre commande : pas de livraison.", etat.getMessage());
    }

    @Test
    void lePrestataireVoitLeFraisPropose() {
        auPaiement(null, 500.0);
        assertEquals("Le client n'a pas encore choisi entre la livraison à domicile et le retrait."
                        + " Frais de livraison proposés : 500 FCFA (comptés seulement si le client choisit la livraison).",
                livraison().etat(COMMANDE, prestataire()).getMessage());
        livraison().choisir(COMMANDE, true, client());
        assertEquals("Le client a choisi la livraison à domicile : confiez-la à un agent après son paiement."
                        + " Frais de livraison : 500 FCFA (total : 5 500 FCFA).",
                livraison().etat(COMMANDE, prestataire()).getMessage());
    }

    @Test
    void sansFraisLesMessagesNeChangentPas() {
        auPaiement(null, 0.0);
        assertEquals("Avant de payer, dites-nous comment vous voulez recevoir votre commande.",
                livraison().etat(COMMANDE, client()).getMessage());
        assertEquals("Le client n'a pas encore choisi entre la livraison à domicile et le retrait.",
                livraison().etat(COMMANDE, prestataire()).getMessage());
        LivraisonClientDTO etat = livraison().choisir(COMMANDE, true, client());
        assertEquals("Livraison à domicile choisie : elle aura lieu après votre paiement.", etat.getMessage());
    }

    @Test
    void apresLePaiementLeMessageNeParleMemePlusDesFrais() {
        auPaiement(true, 500.0);
        paiement = new Paiement();
        assertEquals("Votre paiement attend la confirmation du prestataire. Ensuite, votre commande sera livrée.",
                livraison().etat(COMMANDE, client()).getMessage());
        assertEquals("Le client a choisi la livraison à domicile. Confirmez le paiement : la livraison pourra alors"
                + " commencer.", livraison().etat(COMMANDE, prestataire()).getMessage());
    }

    @Test
    void lesChoixDuClientNeChangentPasLesAutresIndicateurs() {
        auPaiement(null, 500.0);
        LivraisonClientDTO avant = livraison().etat(COMMANDE, client());
        assertTrue(avant.getPossible());
        assertTrue(avant.getChoixRequis());
        assertTrue(avant.getPeutChoisir());
        assertFalse(avant.getEnLivraison());
        LivraisonClientDTO apres = livraison().choisir(COMMANDE, true, client());
        assertFalse(apres.getChoixRequis());
        assertTrue(apres.getPeutChoisir(), "il peut encore changer d'avis avant de payer");
    }

    // ═════════ Le frais de livraison fixé au moment de demander le paiement : fixerFrais ═════════

    /** En traitement, juste avant « Terminer — demander le paiement » : prestations 4 500 + collecte 500 = 5 000. */
    private Commande enTraitement() {
        return uneCommande(StatutCommande.EN_COURS, null, 5000.0, 500.0, 0.0);
    }

    @Test
    void lePrestataireFixeLeFraisDeLivraisonSansChangerLeTotal() {
        enTraitement();
        LivraisonClientDTO etat = livraison().fixerFrais(COMMANDE, 500.0, prestataire());
        assertEquals(500.0, commande.getPrixCourseLivraison());
        assertEquals(5000.0, commande.getMontantTotal(), "la livraison n'est pas encore choisie : elle ne compte pas");
        assertNull(commande.getLivraisonDemandee());
        assertEquals(1, commandesEnregistrees);
        assertEquals("Oui, livrez-moi (+500 FCFA)", etat.getReponseOui());
        assertEquals(1, evenements.size());
        assertEquals("38|EN_COURS|EN_COURS|FRAIS_LIVRAISON|Frais de livraison à domicile proposé : 500 FCFA|5",
                evenements.get(0));
        assertTrue(notifications.isEmpty(), "le client est prévenu par la demande de paiement, pas par ce frais");
        assertTrue(pushs.isEmpty());
    }

    @Test
    void duFraisFixeAuChoixDuClientLeTotalSuitEtLeRetraitNePayeQueLeBilan() {
        enTraitement();
        livraison().fixerFrais(COMMANDE, 500.0, prestataire());
        commande.setStatutCommande(StatutCommande.ATTENTE_PAIEMENT); // « Terminer — demander le paiement »
        assertEquals("Oui, livrez-moi (+500 FCFA)", livraison().etat(COMMANDE, client()).getReponseOui());
        livraison().choisir(COMMANDE, true, client());
        assertEquals(5500.0, commande.getMontantTotal(), "il choisit la livraison : on l'ajoute à la commande");
        livraison().choisir(COMMANDE, false, client());
        assertEquals(5000.0, commande.getMontantTotal(), "il vient chercher : il paie seulement la somme du bilan");
    }

    @Test
    void lePrestataireCorrigeLeFraisTantQueLeClientNAPasChoisi() {
        enTraitement();
        livraison().fixerFrais(COMMANDE, 500.0, prestataire());
        livraison().fixerFrais(COMMANDE, 700.0, prestataire());
        assertEquals(700.0, commande.getPrixCourseLivraison());
        assertEquals(2, evenements.size());
        assertEquals("38|EN_COURS|EN_COURS|FRAIS_LIVRAISON|Frais de livraison à domicile proposé : 700 FCFA|5",
                evenements.get(1));
        livraison().fixerFrais(COMMANDE, 700.0, prestataire());
        assertEquals(2, evenements.size(), "même frais : rien à tracer");
        livraison().fixerFrais(COMMANDE, 0.0, prestataire());
        assertEquals(0.0, commande.getPrixCourseLivraison());
        assertEquals("38|EN_COURS|EN_COURS|FRAIS_LIVRAISON|Livraison à domicile gratuite|5", evenements.get(2));
        assertEquals("Oui, livrez-moi", livraison().etat(COMMANDE, client()).getReponseOui());
    }

    @Test
    void sansMontantLaLivraisonEstGratuite() {
        uneCommande(StatutCommande.EN_COURS, null, 5000.0, 500.0, 500.0);
        livraison().fixerFrais(COMMANDE, null, prestataire());
        assertEquals(0.0, commande.getPrixCourseLivraison());
    }

    @Test
    void unFraisDeLivraisonNegatifOuInfiniEstRefuseSansRienChanger() {
        enTraitement();
        IllegalArgumentException e = assertThrows(IllegalArgumentException.class,
                () -> livraison().fixerFrais(COMMANDE, -1.0, prestataire()));
        assertEquals("Les frais de livraison ne peuvent pas être négatifs", e.getMessage());
        assertThrows(IllegalArgumentException.class,
                () -> livraison().fixerFrais(COMMANDE, Double.NaN, prestataire()));
        assertThrows(IllegalArgumentException.class,
                () -> livraison().fixerFrais(COMMANDE, Double.POSITIVE_INFINITY, prestataire()));
        assertEquals(0.0, commande.getPrixCourseLivraison());
        assertEquals(0, commandesEnregistrees);
        assertTrue(evenements.isEmpty());
    }

    @Test
    void seulLePrestataireDeLaCommandeFixeLeFrais() {
        enTraitement();
        assertThrows(MissionAgent.AccesRefuse.class, () -> livraison().fixerFrais(COMMANDE, 500.0, client()));
        assertThrows(MissionAgent.AccesRefuse.class, () -> livraison().fixerFrais(COMMANDE, 500.0,
                new MissionAgent.Acces(99L, false, false, true, false))); // un autre prestataire
        assertThrows(MissionAgent.AccesRefuse.class, () -> livraison().fixerFrais(COMMANDE, 500.0,
                new MissionAgent.Acces(PRESTATAIRE, false, false, false, true))); // un agent de même numéro
        assertEquals(0.0, commande.getPrixCourseLivraison());
        assertEquals(0, commandesEnregistrees);
        livraison().fixerFrais(COMMANDE, 500.0, new MissionAgent.Acces(1L, true, false, false, false));
        assertEquals(500.0, commande.getPrixCourseLivraison(), "l'administrateur peut");
    }

    @Test
    void sansLivraisonAuServiceOnNeFixeAucunFrais() {
        enTraitement();
        config.getConfigurationService().setAvecAgent(false);
        IllegalArgumentException e = assertThrows(IllegalArgumentException.class,
                () -> livraison().fixerFrais(COMMANDE, 500.0, prestataire()));
        assertEquals("Cette commande n'a pas de livraison à domicile", e.getMessage());
        assertEquals(0.0, commande.getPrixCourseLivraison());
        assertEquals(0, commandesEnregistrees);
    }

    @Test
    void uneCommandeTermineeOuPayeeNeChangePlusDeFrais() {
        uneCommande(StatutCommande.CLOTUREE, false, 5000.0, 500.0, 500.0);
        IllegalArgumentException e = assertThrows(IllegalArgumentException.class,
                () -> livraison().fixerFrais(COMMANDE, 900.0, prestataire()));
        assertEquals("La commande est terminée : le frais de livraison ne peut plus changer", e.getMessage());
        uneCommande(StatutCommande.ANNULEE, null, 5000.0, 500.0, 500.0);
        assertThrows(IllegalArgumentException.class, () -> livraison().fixerFrais(COMMANDE, 900.0, prestataire()));
        auPaiement(null, 500.0);
        paiement = new Paiement();
        IllegalArgumentException p = assertThrows(IllegalArgumentException.class,
                () -> livraison().fixerFrais(COMMANDE, 900.0, prestataire()));
        assertEquals("Le paiement est déjà enregistré : le frais de livraison ne peut plus changer", p.getMessage());
        assertEquals(500.0, commande.getPrixCourseLivraison());
        assertEquals(0, commandesEnregistrees);
    }

    @Test
    void apresLeChoixDeLaLivraisonLeFraisNeChangePlus() {
        auPaiement(null, 500.0);
        livraison().choisir(COMMANDE, true, client());
        IllegalArgumentException e = assertThrows(IllegalArgumentException.class,
                () -> livraison().fixerFrais(COMMANDE, 900.0, prestataire()));
        assertEquals("Le client a déjà choisi la livraison : le frais de livraison ne peut plus changer",
                e.getMessage());
        assertEquals(500.0, commande.getPrixCourseLivraison());
        assertEquals(5500.0, commande.getMontantTotal(), "le total du client ne bouge pas");
    }

    @Test
    void siLeClientAChoisiLeRetraitLePrestatairePeutEncoreCorrigerLeFrais() {
        auPaiement(null, 500.0);
        livraison().choisir(COMMANDE, false, client());
        livraison().fixerFrais(COMMANDE, 800.0, prestataire());
        assertEquals(800.0, commande.getPrixCourseLivraison());
        assertEquals(5000.0, commande.getMontantTotal(), "il vient chercher : le total ne bouge pas");
        livraison().choisir(COMMANDE, true, client());
        assertEquals(5800.0, commande.getMontantTotal(), "s'il change d'avis, il paie le nouveau frais");
    }

    @Test
    void lePrestataireVoitLeFraisQuIlVientDeFixerAuMomentDeDemanderLePaiement() {
        auPaiement(null, 0.0);
        LivraisonClientDTO etat = livraison().fixerFrais(COMMANDE, 500.0, prestataire());
        assertEquals("Le client n'a pas encore choisi entre la livraison à domicile et le retrait."
                        + " Frais de livraison proposés : 500 FCFA (comptés seulement si le client choisit la livraison).",
                etat.getMessage());
    }
}