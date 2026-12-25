package com.serviprox.serviprox_backend.config;

import com.serviprox.serviprox_backend.entity.ConfigPrestataire;
import com.serviprox.serviprox_backend.entity.ConfigurationService;
import com.serviprox.serviprox_backend.repository.ConfigPrestataireRepository;
import com.serviprox.serviprox_backend.repository.ConfigurationServiceRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.util.ArrayList;
import java.util.List;

/**
 * ═════════════════════════════════════════════════════════════════
 * Au démarrage : donne à la réparation son étape de retour « livraison » (le client choisit qu'on lui rapporte l'appareil)
 * ═════════════════════════════════════════════════════════════════
 *
 * DataSeeder ne crée un service que s'il n'existe pas : une base déjà remplie garde donc l'ancienne liste d'étapes
 * de la réparation (diagnostic, reparation, restitution), et un prestataire qui a enregistré les étapes proposées par
 * « Configurer mon service » (DIAGNOSTIC, DEVIS_ENVOYE, EN_REPARATION) n'a aucune étape après le paiement : le
 * client ne peut pas choisir qu'on lui rapporte l'appareil. Ce composant applique EtapesDefauts :
 *   • aux étapes du service de réparation ;
 *   • aux étapes personnalisées de chaque prestataire de réparation.
 * Seules les anciennes listes de départ sont remplacées ; une liste écrite autrement n'est jamais modifiée, mais le
 * journal en cite le prestataire pour qu'on sache pourquoi son client n'a pas ce choix.
 *
 * Les commandes déjà créées gardent leurs étapes (copie prise à la création) : seules les NOUVELLES commandes ont
 * l'étape de livraison. Exécuté à ApplicationReadyEvent, donc après DataSeeder. Idempotent : au démarrage suivant,
 * rien à faire. Une erreur est journalisée mais ne bloque jamais le démarrage du serveur.
 */
@Component
public class EtapesRetourInitialiseur {

    private static final Logger log = LoggerFactory.getLogger(EtapesRetourInitialiseur.class);

    private final ConfigurationServiceRepository configurationServiceRepository;
    private final ConfigPrestataireRepository configPrestataireRepository;
    private final TransactionTemplate transaction;

    public EtapesRetourInitialiseur(ConfigurationServiceRepository configurationServiceRepository,
                                    ConfigPrestataireRepository configPrestataireRepository,
                                    PlatformTransactionManager transactionManager) {
        this.configurationServiceRepository = configurationServiceRepository;
        this.configPrestataireRepository = configPrestataireRepository;
        this.transaction = new TransactionTemplate(transactionManager);
    }

    @EventListener(ApplicationReadyEvent.class)
    public void initialiser() {
        try {
            transaction.executeWithoutResult(status -> {
                int services = 0;
                for (ConfigurationService service : configurationServiceRepository.findAll()) {
                    String maj = EtapesDefauts.aCompleter(service.getTypeService(), service.getEtapes());
                    if (maj != null) {
                        service.setEtapes(maj);   // entité gérée : enregistrée à la fin de la transaction
                        services++;
                    }
                }
                int prestataires = 0;
                List<String> laisses = new ArrayList<>();
                for (ConfigPrestataire cp : configPrestataireRepository.findAll()) {
                    ConfigurationService service = cp.getConfigurationService();
                    if (service == null) {
                        continue;
                    }
                    String actuelles = cp.getEtapesPersonnalisees();
                    String maj = EtapesDefauts.aCompleter(service.getTypeService(), actuelles);
                    if (maj != null) {
                        cp.setEtapesPersonnalisees(maj);
                        prestataires++;
                    } else if (EtapesDefauts.sansEtapeDeRetour(service.getTypeService(), actuelles)) {
                        laisses.add("prestataire " + (cp.getPrestataire() != null ? cp.getPrestataire().getId() : "?")
                                + " " + actuelles);
                    }
                }
                log.info("═══ Retour de l'appareil : {} service(s), {} prestataire(s) complété(s) ═══", services, prestataires);
                if (!laisses.isEmpty()) {
                    log.warn("Retour de l'appareil : étapes personnalisées SANS étape de livraison (non modifiées) : {}. "
                            + "Leur client ne peut pas choisir qu'on lui rapporte l'appareil. Remède : « Configurer mon "
                            + "service », onglet Étapes, ajouter EN_LIVRAISON en dernier, puis enregistrer.", laisses);
                }
            });
        } catch (RuntimeException e) {
            log.warn("Retour de l'appareil : initialisation ignorée ({})", e.toString());
        }
    }
}