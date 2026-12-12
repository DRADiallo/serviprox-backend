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
 * Au démarrage : écrit la Couche 2 « missionsAgent » là où elle manque
 * ═══════════════════════════════════════════════════════════════════
 *
 * Même principe que ConstatQuantiteInitialiseur : DataSeeder ne crée un service que s'il n'existe
 * pas, donc une base déjà remplie ne recevrait jamais le nouvel attribut.
 *
 * Pour chaque service dont missionsAgent est vide, on écrit la configuration de départ
 * (MissionDefauts) : pressing → COLLECTE, LIVRAISON ; réparation → PRISE_EN_CHARGE,
 * INTERVENTION_SITE, RESTITUTION ; soins → INTERVENTION_DOMICILE.
 * Une valeur déjà saisie (par l'administrateur) n'est JAMAIS écrasée ; un service inconnu
 * n'est pas touché (ses missions seront « neutres »).
 *
 * Exécuté à ApplicationReadyEvent, donc après DataSeeder. Idempotent. Une erreur est journalisée
 * mais ne bloque jamais le démarrage du serveur.
 */
@Component
public class MissionAgentInitialiseur {

    private static final Logger log = LoggerFactory.getLogger(MissionAgentInitialiseur.class);

    private final ConfigurationServiceRepository configurationServiceRepository;
    private final TransactionTemplate transaction;

    public MissionAgentInitialiseur(ConfigurationServiceRepository configurationServiceRepository,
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
                    String json = MissionDefauts.aCompleter(service.getTypeService(), service.getMissionsAgent());
                    if (json != null) {
                        service.setMissionsAgent(json);   // entité gérée : enregistrée à la fin de la transaction
                        n++;
                    }
                }
                log.info("═══ Missions agent : {} service(s) complété(s) ═══", n);
            });
        } catch (RuntimeException e) {
            log.warn("Missions agent : initialisation ignorée ({})", e.toString());
        }
    }
}