package com.serviprox.serviprox_backend.config;

import com.serviprox.serviprox_backend.entity.ConfigurationService;
import com.serviprox.serviprox_backend.repository.ConfigurationServiceRepository;
import com.serviprox.serviprox_backend.service.MissionConfig;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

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
 * Une configuration qui est encore EXACTEMENT une ancienne version de départ (12/12, 17/12) est remplacée par la
 * version actuelle ; une valeur saisie ou modifiée par l'administrateur n'est JAMAIS écrasée ;
 * un service inconnu n'est pas touché (ses missions seront « neutres »).
 *
 * Puis, pour chaque service, le journal dit si la règle « une mission terminée avant le bilan » est ACTIVE
 * (ex. la collecte à domicile avant le bilan) : sans elle, une commande en collecte à domicile peut avancer
 * sans que l'agent ait collecté, et rien ne l'indique à l'écran.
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
                    direLaRegle(service);
                }
                log.info("═══ Missions agent : {} service(s) complété(s) ═══", n);
            });
        } catch (RuntimeException e) {
            log.warn("Missions agent : initialisation ignorée ({})", e.toString());
        }
    }

    /**
     * Une ligne de journal par service : la mission exigée avant le bilan et pour quels modes de dépôt,
     * ou l'absence de règle (signalée en avertissement quand la configuration de départ du service en contient une).
     * Ne lève jamais d'exception.
     */
    private static void direLaRegle(ConfigurationService service) {
        try {
            String nom = service.getTypeService();
            MissionConfig config = MissionConfig.depuisJson(service.getMissionsAgent());
            List<String> exigees = new ArrayList<>();
            for (MissionConfig.TypeMission type : config.types()) {
                if (type.avantBilan() && !type.modesDepot().isEmpty()) {
                    exigees.add(type.code() + " pour " + type.modesDepot());
                }
            }
            if (!exigees.isEmpty()) {
                log.info("Mission avant le bilan — {} : ACTIVE ({})", nom, String.join(" ; ", exigees));
            } else if (MissionDefauts.regleAvantBilanAttendue(nom)) {
                log.warn("Mission avant le bilan — {} : AUCUNE règle active. Une commande en collecte à domicile peut "
                                + "avancer sans que l'agent ait collecté. Remède : UPDATE configurations_service "
                                + "SET missions_agent = NULL WHERE lower(type_service) = '{}'; puis redémarrer le backend.",
                        nom, nom.trim().toLowerCase(Locale.ROOT));
            } else {
                log.info("Mission avant le bilan — {} : aucune (ce service n'en demande pas)", nom);
            }
        } catch (RuntimeException e) {
            log.warn("Mission avant le bilan : état du service illisible ({})", e.toString());
        }
    }
}