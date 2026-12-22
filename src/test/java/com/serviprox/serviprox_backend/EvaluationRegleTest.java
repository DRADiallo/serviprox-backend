package com.serviprox.serviprox_backend;

import com.serviprox.serviprox_backend.entity.Client;
import com.serviprox.serviprox_backend.entity.Commande;
import com.serviprox.serviprox_backend.entity.Prestataire;
import com.serviprox.serviprox_backend.enums.StatutCommande;
import com.serviprox.serviprox_backend.service.EvaluationService;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * COUCHE 1 — la règle de référence des avis : « un avis par commande clôturée ».
 *
 *   • la commande doit être clôturée ;
 *   • elle doit appartenir au client qui note ;
 *   • elle doit avoir été réalisée par le prestataire noté ;
 *   • elle ne doit pas avoir déjà reçu d'avis.
 *
 * La règle ne lit JAMAIS le type de service : pressing, réparation, soins et tout futur service
 * suivent la même règle. Aucun Spring, aucune base.
 */
class EvaluationRegleTest {

    private static Client client(long id) {
        Client c = new Client();
        c.setId(id);
        return c;
    }

    private static Prestataire prestataire(long id) {
        Prestataire p = new Prestataire();
        p.setId(id);
        return p;
    }

    private static Commande commande(Client c, Prestataire p, StatutCommande s) {
        Commande cmd = new Commande();
        cmd.setId(1L);
        cmd.setClient(c);
        cmd.setPrestataire(p);
        cmd.setStatutCommande(s);
        return cmd;
    }

    // ═══ 1 ═══ Tout est en règle : pas de refus
    @Test
    void commandeClotureeDuClientEtDuPrestataireSansAvisEstEvaluable() {
        Commande cmd = commande(client(5), prestataire(7), StatutCommande.CLOTUREE);
        assertNull(EvaluationService.refus(cmd, 5L, 7L, false));
    }

    // ═══ 2 ═══ Tant que la commande n'est pas clôturée, on ne note pas
    @Test
    void aucunStatutAutreQueClotureePermetDeNoter() {
        for (StatutCommande s : StatutCommande.values()) {
            if (s == StatutCommande.CLOTUREE) {
                continue;
            }
            Commande cmd = commande(client(5), prestataire(7), s);
            String refus = EvaluationService.refus(cmd, 5L, 7L, false);
            assertTrue(refus != null && refus.contains("clôturée"), "statut " + s);
        }
    }

    // ═══ 3 ═══ On ne note pas la commande d'un autre client
    @Test
    void laCommandeDUnAutreClientEstRefusee() {
        Commande cmd = commande(client(6), prestataire(7), StatutCommande.CLOTUREE);
        String refus = EvaluationService.refus(cmd, 5L, 7L, false);
        assertTrue(refus != null && refus.contains("pas la vôtre"));
    }

    // ═══ 4 ═══ On ne note pas un prestataire qui n'a pas fait la commande
    @Test
    void unAutrePrestataireEstRefuse() {
        Commande cmd = commande(client(5), prestataire(7), StatutCommande.CLOTUREE);
        String refus = EvaluationService.refus(cmd, 5L, 8L, false);
        assertTrue(refus != null && refus.contains("pas réalisé"));
    }

    // ═══ 5 ═══ Un seul avis par commande
    @Test
    void uneCommandeDejaEvalueeEstRefusee() {
        Commande cmd = commande(client(5), prestataire(7), StatutCommande.CLOTUREE);
        String refus = EvaluationService.refus(cmd, 5L, 7L, true);
        assertTrue(refus != null && refus.contains("déjà été évaluée"));
    }

    // ═══ 6 ═══ Données manquantes : refus, jamais d'exception
    @Test
    void lesDonneesManquantesDonnentUnRefusEtPasUneException() {
        Commande cmd = commande(client(5), prestataire(7), StatutCommande.CLOTUREE);
        assertEquals("Commande Introuvable", EvaluationService.refus(null, 5L, 7L, false));
        assertTrue(EvaluationService.refus(cmd, null, 7L, false) != null);
        assertTrue(EvaluationService.refus(cmd, 5L, null, false) != null);
        assertTrue(EvaluationService.refus(commande(null, prestataire(7), StatutCommande.CLOTUREE), 5L, 7L, false) != null);
        assertTrue(EvaluationService.refus(commande(client(5), null, StatutCommande.CLOTUREE), 5L, 7L, false) != null);
    }

    // ═══ 7 ═══ Ordre des refus : d'abord « ce n'est pas votre commande », avant le statut
    @Test
    void laCommandeDUnAutreNeRevelePasSonStatut() {
        Commande cmd = commande(client(6), prestataire(7), StatutCommande.EN_COURS);
        String refus = EvaluationService.refus(cmd, 5L, 7L, false);
        assertTrue(refus != null && refus.contains("pas la vôtre"));
    }
}