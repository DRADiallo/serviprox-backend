package com.serviprox.serviprox_backend.config;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.serviprox.serviprox_backend.service.PrealableBilanService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.web.servlet.HandlerInterceptor;

import java.io.IOException;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Garde-fou : une commande qui attend son bilan ne le quitte pas tant que la mission exigée par la
 * configuration du service (ex. la collecte à domicile) n'est pas terminée.
 *
 * Il surveille les trois chemins par lesquels un prestataire peut faire sortir une commande de l'état « créée » :
 *   PUT /api/commande/{id}/fixer-prix       (le bilan fixe le prix)
 *   PUT /api/commande/{id}/avancer          (le moteur d'étapes)
 *   PUT /api/commande/{id}/statut?statut=CONFIRMEE   (le bouton « Confirmer » de la liste)
 * et répond 409 {"error": "…"} avec la phrase à afficher. Aucun contrôleur existant n'est modifié.
 *
 * Chaque passage est écrit dans le journal du serveur (« Garde bilan : … ») : on y voit si la commande a été
 * REFUSÉE ou LAISSÉE PASSER. Aucune ligne = la requête n'a jamais atteint le garde-fou (serveur pas à jour).
 */
public class GardeBilan implements HandlerInterceptor {

    private static final Logger log = LoggerFactory.getLogger(GardeBilan.class);

    private static final Pattern CHEMIN =
            Pattern.compile("^.*/api/commande/(\\d{1,18})/(avancer|fixer-prix|statut)/?$");
    private static final ObjectMapper MAPPER = new ObjectMapper();

    private final PrealableBilanService service;

    public GardeBilan(PrealableBilanService service) {
        this.service = service;
    }

    @Override
    public boolean preHandle(HttpServletRequest requete, HttpServletResponse reponse, Object handler)
            throws IOException {
        Long commandeId = commandeVisee(requete.getMethod(), requete.getRequestURI(), requete.getParameter("statut"));
        if (commandeId == null) {
            return true;
        }
        String obstacle = service.obstacleAvantBilan(commandeId);
        if (obstacle == null) {
            log.info("Garde bilan : {} laissé passer (commande {} : aucune mission à attendre)",
                    requete.getRequestURI(), commandeId);
            return true;
        }
        log.info("Garde bilan : {} REFUSÉ (commande {}) — {}", requete.getRequestURI(), commandeId, obstacle);
        reponse.setStatus(409);
        reponse.setContentType("application/json;charset=UTF-8");
        reponse.getWriter().write(json(obstacle));
        return false;
    }

    /**
     * Le numéro de la commande si la requête la ferait sortir de l'état « créée », sinon null.
     * Pour /statut, seul le passage à CONFIRMEE est concerné (annuler ou ouvrir un litige reste possible).
     */
    public static Long commandeVisee(String methode, String chemin, String statut) {
        if (methode == null || !"PUT".equalsIgnoreCase(methode.trim()) || chemin == null) {
            return null;
        }
        Matcher m = CHEMIN.matcher(chemin);
        if (!m.matches()) {
            return null;
        }
        if ("statut".equals(m.group(2)) && !"CONFIRMEE".equalsIgnoreCase(statut == null ? "" : statut.trim())) {
            return null;
        }
        try {
            return Long.valueOf(m.group(1));
        } catch (NumberFormatException e) {
            return null;
        }
    }

    private static String json(String message) {
        try {
            return MAPPER.writeValueAsString(Map.of("error", message));
        } catch (JsonProcessingException e) {
            return "{\"error\":\"Le bilan n'est pas encore possible.\"}";
        }
    }
}