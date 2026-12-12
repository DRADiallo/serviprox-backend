package com.serviprox.serviprox_backend.config;

import com.serviprox.serviprox_backend.entity.Commande;
import com.serviprox.serviprox_backend.entity.ConfigPrestataire;
import com.serviprox.serviprox_backend.entity.ConfigurationService;
import com.serviprox.serviprox_backend.repository.CommandeRepository;
import com.serviprox.serviprox_backend.repository.ConfigPrestataireRepository;
import com.serviprox.serviprox_backend.repository.ConfigurationServiceRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.util.HashMap;
import java.util.Map;

/**
 * ═══════════════════════════════════════════════════════════════════
 * Au démarrage : complète la Couche 2 « constatQuantite » là où elle manque
 * ═══════════════════════════════════════════════════════════════════
 *
 * DataSeeder ne crée un service que s'il n'existe pas : une base déjà remplie
 * (pressing, réparation, soins) n'aurait jamais reçu le nouvel attribut. Ce composant :
 *
 *   1. ConfigurationService : écrit la configuration de départ (ConstatDefauts)
 *      UNIQUEMENT pour les services dont constatQuantite est vide. Une valeur
 *      saisie par l'administrateur n'est jamais écrasée.
 *   2. Commande : les commandes créées avant la mise à jour n'ont pas de copie
 *      figée ; elles reçoivent la configuration actuelle de leur service
 *      (seulement si leur constatQuantite est vide).
 *
 * Il s'exécute à l'événement ApplicationReadyEvent, donc APRÈS DataSeeder
 * (les ApplicationRunner sont terminés). Idempotent : au 2e démarrage, rien à faire.
 * Une erreur ici est journalisée mais ne bloque jamais le démarrage du serveur.
 */
@Component
public class ConstatQuantiteInitialiseur {

    private static final Logger log = LoggerFactory.getLogger(ConstatQuantiteInitialiseur.class);

    private final ConfigurationServiceRepository configurationServiceRepository;
    private final CommandeRepository commandeRepository;
    private final ConfigPrestataireRepository configPrestataireRepository;
    private final TransactionTemplate transaction;

    public ConstatQuantiteInitialiseur(ConfigurationServiceRepository configurationServiceRepository,
                                       CommandeRepository commandeRepository,
                                       ConfigPrestataireRepository configPrestataireRepository,
                                       PlatformTransactionManager transactionManager) {
        this.configurationServiceRepository = configurationServiceRepository;
        this.commandeRepository = commandeRepository;
        this.configPrestataireRepository = configPrestataireRepository;
        this.transaction = new TransactionTemplate(transactionManager);
    }

    @EventListener(ApplicationReadyEvent.class)
    public void initialiser() {
        try {
            transaction.executeWithoutResult(status -> {
                int services = completerServices();
                int commandes = completerCommandes();
                log.info("═══ Constat de quantité : {} service(s) et {} commande(s) complétés ═══",
                        services, commandes);
            });
        } catch (RuntimeException e) {
            log.warn("Constat de quantité : initialisation ignorée ({})", e.toString());
        }
    }

    /** Écrit la configuration de départ dans les services qui n'en ont pas. */
    private int completerServices() {
        int n = 0;
        for (ConfigurationService service : configurationServiceRepository.findAll()) {
            String json = ConstatDefauts.aCompleter(service.getTypeService(), service.getConstatQuantite());
            if (json != null) {
                service.setConstatQuantite(json);   // entité gérée : enregistrée à la fin de la transaction
                n++;
            }
        }
        return n;
    }

    /** Donne à chaque ancienne commande la configuration actuelle de son service. */
    private int completerCommandes() {
        Map<Long, String> parPrestataire = new HashMap<>();
        int n = 0;
        for (Commande commande : commandeRepository.findAll()) {
            String actuelle = commande.getConstatQuantite();
            if ((actuelle != null && !actuelle.isBlank()) || commande.getPrestataire() == null) {
                continue;
            }
            Long prestataireId = commande.getPrestataire().getId();
            String json = parPrestataire.computeIfAbsent(prestataireId, this::configurationDuPrestataire);
            if (json != null && !json.isBlank()) {
                commande.setConstatQuantite(json);
                n++;
            }
        }
        return n;
    }

    /** constatQuantite du service du prestataire ; chaîne vide si le prestataire n'a pas de configuration. */
    private String configurationDuPrestataire(Long prestataireId) {
        return configPrestataireRepository.findByPrestataireId(prestataireId)
                .map(ConfigPrestataire::getConfigurationService)
                .map(ConfigurationService::getConstatQuantite)
                .orElse("");
    }
}