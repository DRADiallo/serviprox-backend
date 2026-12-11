package com.serviprox.serviprox_backend.service;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.serviprox.serviprox_backend.dto.HoraireJourDTO;

import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Horaires d'ouverture : validation, lecture, « ouvert maintenant ? » et textes affichés.
 *
 * Logique PURE (aucune dépendance Spring ni base de données) : l'heure est fournie
 * par l'appelant, ce qui rend chaque cas testable. Aucun if(typeService) : les
 * horaires valent pour tous les types de service.
 *
 * Règles :
 *   - un seul créneau par jour (pas de pause déjeuner) ;
 *   - l'ouverture est incluse, la fermeture est exclue : ouvert de 08:00 à 19:00
 *     = ouvert à 08:00, fermé à 19:00 ;
 *   - la fermeture doit être après l'ouverture (pas de créneau qui passe minuit) ;
 *   - un jour absent de la saisie est considéré comme fermé.
 */
public final class VitrineHorairesService {

    /** « Ouvert maintenant ? » + texte court : « Ferme à 19h », « Ouvre demain à 8h »… */
    public record Statut(boolean ouvert, String libelle) { }

    private record Plage(LocalTime de, LocalTime a) { }

    private static final String[] JOURS = {
            "lundi", "mardi", "mercredi", "jeudi", "vendredi", "samedi", "dimanche"};
    private static final String[] JOURS_COURTS = {
            "Lun", "Mar", "Mer", "Jeu", "Ven", "Sam", "Dim"};

    private static final Pattern HEURE = Pattern.compile("^(\\d{1,2}):(\\d{2})$");

    private static final ObjectMapper JSON = new ObjectMapper()
            .configure(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES, false);

    private VitrineHorairesService() { }

    // ═══════════════════════════════════════════════════════════
    // SAISIE → JSON À STOCKER
    // ═══════════════════════════════════════════════════════════

    /**
     * Valide la saisie du prestataire et la met sous forme normalisée :
     * 7 jours, du lundi au dimanche, heures au format HH:mm.
     *
     * @return le JSON à stocker, ou null si la saisie est vide (= pas d'horaires)
     * @throws IllegalArgumentException avec un message lisible par le prestataire
     */
    public static String normaliser(List<HoraireJourDTO> saisie) {
        if (saisie == null || saisie.isEmpty()) {
            return null;
        }

        Plage[] plages = new Plage[7];     // null = fermé ce jour-là
        boolean[] dejaVu = new boolean[7];

        for (HoraireJourDTO h : saisie) {
            if (h == null || h.getJour() == null || h.getJour() < 1 || h.getJour() > 7) {
                throw new IllegalArgumentException("Jour invalide dans les horaires");
            }
            int i = h.getJour() - 1;
            if (dejaVu[i]) {
                throw new IllegalArgumentException("Jour en double dans les horaires : " + JOURS[i]);
            }
            dejaVu[i] = true;

            if (!Boolean.TRUE.equals(h.getOuvert())) {
                continue;                   // fermé ce jour-là
            }
            LocalTime de = lireHeure(h.getDe());
            LocalTime a = lireHeure(h.getA());
            if (de == null || a == null) {
                throw new IllegalArgumentException(
                        majuscule(JOURS[i]) + " : heure invalide (format HH:mm attendu)");
            }
            if (!a.isAfter(de)) {
                throw new IllegalArgumentException(
                        majuscule(JOURS[i]) + " : la fermeture doit être après l'ouverture");
            }
            plages[i] = new Plage(de, a);
        }

        if (Arrays.stream(plages).noneMatch(Objects::nonNull)) {
            throw new IllegalArgumentException(
                    "Choisissez au moins un jour d'ouverture (ou désactivez les horaires)");
        }

        List<Map<String, Object>> sortie = new ArrayList<>();
        for (int i = 0; i < 7; i++) {
            Map<String, Object> jour = new LinkedHashMap<>();
            jour.put("jour", i + 1);
            jour.put("ouvert", plages[i] != null);
            if (plages[i] != null) {
                jour.put("de", plages[i].de().toString());     // « 08:00 »
                jour.put("a", plages[i].a().toString());
            }
            sortie.add(jour);
        }
        try {
            return JSON.writeValueAsString(sortie);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("Horaires impossibles à enregistrer", e);
        }
    }

    // ═══════════════════════════════════════════════════════════
    // JSON STOCKÉ → LISTE (lecture tolérante : jamais d'exception)
    // ═══════════════════════════════════════════════════════════

    /** @return les horaires stockés, ou null si absents ou illisibles */
    public static List<HoraireJourDTO> lire(String json) {
        if (json == null || json.isBlank()) {
            return null;
        }
        try {
            List<HoraireJourDTO> liste = JSON.readValue(json, new TypeReference<List<HoraireJourDTO>>() { });
            return (liste == null || liste.isEmpty()) ? null : liste;
        } catch (Exception e) {
            return null;
        }
    }

    // ═══════════════════════════════════════════════════════════
    // OUVERT MAINTENANT ?
    // ═══════════════════════════════════════════════════════════

    /**
     * @param maintenant heure LOCALE du pays (les horaires sont saisis en heure locale)
     * @return le statut, ou null si les horaires sont absents ou inexploitables
     */
    public static Statut statut(List<HoraireJourDTO> horaires, LocalDateTime maintenant) {
        Plage[] plages = plages(horaires);
        if (Arrays.stream(plages).noneMatch(Objects::nonNull)) {
            return null;
        }

        int aujourdhui = maintenant.getDayOfWeek().getValue() - 1;     // 0 = lundi
        LocalTime heure = maintenant.toLocalTime();
        Plage plage = plages[aujourdhui];

        if (plage != null && !heure.isBefore(plage.de()) && heure.isBefore(plage.a())) {
            return new Statut(true, "Ferme à " + court(plage.a()));
        }
        if (plage != null && heure.isBefore(plage.de())) {
            return new Statut(false, "Ouvre à " + court(plage.de()));
        }

        // Fermé pour aujourd'hui : prochain jour d'ouverture
        for (int decalage = 1; decalage <= 7; decalage++) {
            int jour = (aujourdhui + decalage) % 7;
            Plage suivante = plages[jour];
            if (suivante != null) {
                String quand = decalage == 1 ? "demain"
                        : decalage == 7 ? JOURS[jour] + " prochain"
                        : JOURS[jour];
                return new Statut(false, "Ouvre " + quand + " à " + court(suivante.de()));
            }
        }
        return null;
    }

    // ═══════════════════════════════════════════════════════════
    // RÉSUMÉ POUR LA FICHE : « Lun–Sam : 7h00 – 20h00 · Dim : fermé »
    // ═══════════════════════════════════════════════════════════

    /** @return le résumé sur une ligne, ou null si les horaires sont absents ou inexploitables */
    public static String resume(List<HoraireJourDTO> horaires) {
        Plage[] plages = plages(horaires);
        if (Arrays.stream(plages).noneMatch(Objects::nonNull)) {
            return null;
        }

        List<String> morceaux = new ArrayList<>();
        int debut = 0;
        while (debut < 7) {
            int fin = debut;
            while (fin + 1 < 7 && Objects.equals(plages[fin + 1], plages[debut])) {
                fin++;
            }
            String jours = (debut == 0 && fin == 6) ? "Tous les jours"
                    : debut == fin ? JOURS_COURTS[debut]
                    : JOURS_COURTS[debut] + "–" + JOURS_COURTS[fin];
            String valeur = plages[debut] == null
                    ? "fermé"
                    : complet(plages[debut].de()) + " – " + complet(plages[debut].a());
            morceaux.add(jours + " : " + valeur);
            debut = fin + 1;
        }
        return String.join(" · ", morceaux);
    }

    // ═══════════════════════════════════════════════════════════
    // OUTILS
    // ═══════════════════════════════════════════════════════════

    // Plages exploitables par jour (index 0 = lundi). Lecture tolérante :
    // une entrée incohérente est ignorée, comme si ce jour-là était fermé.
    private static Plage[] plages(List<HoraireJourDTO> horaires) {
        Plage[] plages = new Plage[7];
        if (horaires == null) {
            return plages;
        }
        for (HoraireJourDTO h : horaires) {
            if (h == null || h.getJour() == null || h.getJour() < 1 || h.getJour() > 7) {
                continue;
            }
            if (!Boolean.TRUE.equals(h.getOuvert())) {
                continue;
            }
            LocalTime de = lireHeure(h.getDe());
            LocalTime a = lireHeure(h.getA());
            if (de != null && a != null && a.isAfter(de)) {
                plages[h.getJour() - 1] = new Plage(de, a);
            }
        }
        return plages;
    }

    // « 8:00 » ou « 08:00 » → 08:00 ; tout le reste → null
    private static LocalTime lireHeure(String texte) {
        if (texte == null) {
            return null;
        }
        Matcher m = HEURE.matcher(texte.trim());
        if (!m.matches()) {
            return null;
        }
        int heures = Integer.parseInt(m.group(1));
        int minutes = Integer.parseInt(m.group(2));
        if (heures > 23 || minutes > 59) {
            return null;
        }
        return LocalTime.of(heures, minutes);
    }

    // 8:00 → « 8h » ; 19:30 → « 19h30 »
    private static String court(LocalTime t) {
        return t.getMinute() == 0
                ? t.getHour() + "h"
                : t.getHour() + "h" + String.format("%02d", t.getMinute());
    }

    // 7:00 → « 7h00 » ; 19:30 → « 19h30 »
    private static String complet(LocalTime t) {
        return t.getHour() + "h" + String.format("%02d", t.getMinute());
    }

    private static String majuscule(String mot) {
        return Character.toUpperCase(mot.charAt(0)) + mot.substring(1);
    }
}
