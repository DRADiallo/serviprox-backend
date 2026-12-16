package com.serviprox.serviprox_backend.config;

import com.serviprox.serviprox_backend.entity.ConfigurationService;
import com.serviprox.serviprox_backend.repository.ConfigurationServiceRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * ═══════════════════════════════════════════════════════════════════
 * Au démarrage : écrit la Couche 2 « fichesEtapes » là où elle manque
 * ═══════════════════════════════════════════════════════════════════
 *
 * Même principe que MissionAgentInitialiseur : DataSeeder ne crée un service que s'il n'existe pas,
 * donc une base déjà remplie ne recevrait jamais le nouvel attribut.
 *
 * Pour chaque service dont fichesEtapes est vide, on écrit la configuration de départ (FichesDefauts) :
 * réparation → demande, diagnostic, compte rendu, réception ; soins → demande, rendez-vous, compte rendu,
 * validation. Une valeur déjà saisie (par l'administrateur) n'est JAMAIS écrasée ; un service inconnu
 * (pressing, jardinage…) n'est pas touché : il n'a simplement pas de fiche.
 *
 * Exécuté à ApplicationReadyEvent, donc après DataSeeder. Idempotent. Une erreur est journalisée
 * mais ne bloque jamais le démarrage du serveur.
 */
@Component
public class FichesEtapesInitialiseur {

    private static final Logger log = LoggerFactory.getLogger(FichesEtapesInitialiseur.class);

    private final ConfigurationServiceRepository configurationServiceRepository;
    private final TransactionTemplate transaction;

    public FichesEtapesInitialiseur(ConfigurationServiceRepository configurationServiceRepository,
                                    PlatformTransactionManager transactionManager) {
        this.configurationServiceRepository = configurationServiceRepository;
        this.transaction = new TransactionTemplate(transactionManager);
    }

    @EventListener(ApplicationReadyEvent.class)
    public void initialiser() {
        try {
            transaction.executeWithoutResult(status -> {
                int n = 0;
                for (ConfigurationService service : configurationServiceRepository.findAll()) {
                    String json = FichesDefauts.aCompleter(service.getTypeService(), service.getFichesEtapes());
                    if (json != null) {
                        service.setFichesEtapes(json);   // entité gérée : enregistrée à la fin de la transaction
                        n++;
                    }
                }
                log.info("═══ Fiches d'étape : {} service(s) complété(s) ═══", n);
            });
        } catch (RuntimeException e) {
            log.warn("Fiches d'étape : initialisation ignorée ({})", e.toString());
        }
    }
}