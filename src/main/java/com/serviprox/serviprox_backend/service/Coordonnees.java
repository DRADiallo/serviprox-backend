package com.serviprox.serviprox_backend.service;

import java.util.Locale;
import java.util.Optional;

/**
 * ═══════════════════════════════════════════════════════════════════
 * COUCHE 1 — un point sur la Terre (latitude, longitude), lu et écrit sans risque
 * ═══════════════════════════════════════════════════════════════════
 *
 * Deux endroits du serveur gardent une position sous forme de TEXTE :
 *   • Agent.positionActuelle  (« 14.693700,-17.444100 », écrit par PUT /api/agent/{id}/position)
 *   • Client.coordonneesGPS   (champ libre, jamais rempli à ce jour)
 *
 * Cette classe lit ce texte sans jamais lever d'exception : une valeur illisible,
 * hors limites ou non finie donne « aucun point », jamais une coordonnée fausse.
 * Elle ne dépend ni de Spring ni de la base : testable seule.
 */
public final class Coordonnees {

    private Coordonnees() {
    }

    /** Un point valide : latitude entre −90 et 90, longitude entre −180 et 180. */
    public record Point(double latitude, double longitude) {
    }

    /** Les deux valeurs sont présentes, finies et dans leurs bornes. */
    public static boolean valides(Double latitude, Double longitude) {
        return latitude != null && longitude != null
                && Double.isFinite(latitude) && Double.isFinite(longitude)
                && latitude >= -90.0 && latitude <= 90.0
                && longitude >= -180.0 && longitude <= 180.0;
    }

    /**
     * Lit « lat,lng », « lat;lng » (virgule décimale admise) ou « lat lng ».
     * Texte vide, illisible, avec plus de deux nombres, non fini ou hors bornes → vide.
     */
    public static Optional<Point> lire(String texte) {
        if (texte == null || texte.isBlank()) {
            return Optional.empty();
        }
        String brut = texte.trim();
        String[] morceaux;
        if (brut.contains(";")) {
            // « 14,6937;-17,4441 » : le point-virgule sépare, la virgule est décimale
            morceaux = brut.replace(',', '.').split(";");
        } else if (brut.contains(",")) {
            morceaux = brut.split(",");
        } else {
            morceaux = brut.split("\\s+");
        }
        if (morceaux.length != 2) {
            return Optional.empty();
        }
        try {
            double latitude = Double.parseDouble(morceaux[0].trim());
            double longitude = Double.parseDouble(morceaux[1].trim());
            if (!valides(latitude, longitude)) {
                return Optional.empty();
            }
            return Optional.of(new Point(latitude, longitude));
        } catch (NumberFormatException e) {
            return Optional.empty();
        }
    }

    /** « 14.693700,-17.444100 » : toujours un point décimal, 6 décimales (≈ 10 cm). */
    public static String formater(double latitude, double longitude) {
        return String.format(Locale.ROOT, "%.6f,%.6f", latitude, longitude);
    }
}