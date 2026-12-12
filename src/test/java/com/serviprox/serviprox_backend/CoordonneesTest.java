package com.serviprox.serviprox_backend;

import com.serviprox.serviprox_backend.service.Coordonnees;
import com.serviprox.serviprox_backend.service.Coordonnees.Point;
import org.junit.jupiter.api.Test;

import java.util.Locale;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Lecture et écriture des positions « lat,lng » gardées sous forme de texte
 * (Agent.positionActuelle, Client.coordonneesGPS). Aucune base, aucun Spring.
 */
class CoordonneesTest {

    private static Point lire(String texte) {
        Optional<Point> p = Coordonnees.lire(texte);
        assertTrue(p.isPresent(), "devrait être lisible : " + texte);
        return p.get();
    }

    private static void illisible(String texte) {
        assertTrue(Coordonnees.lire(texte).isEmpty(), "ne devrait pas être lisible : " + texte);
    }

    @Test
    void formatStandardVirguleLatitudeLongitude() {
        Point p = lire("14.693700,-17.444100");
        assertEquals(14.6937, p.latitude(), 1e-9);
        assertEquals(-17.4441, p.longitude(), 1e-9);
    }

    @Test
    void espacesAutourDesNombresToleres() {
        Point p = lire("  14.6937 ,  -17.4441  ");
        assertEquals(14.6937, p.latitude(), 1e-9);
        assertEquals(-17.4441, p.longitude(), 1e-9);
    }

    @Test
    void pointVirguleAvecVirguleDecimale() {
        Point p = lire("14,6937;-17,4441");
        assertEquals(14.6937, p.latitude(), 1e-9);
        assertEquals(-17.4441, p.longitude(), 1e-9);
    }

    @Test
    void separeParEspace() {
        Point p = lire("14.6937 -17.4441");
        assertEquals(14.6937, p.latitude(), 1e-9);
        assertEquals(-17.4441, p.longitude(), 1e-9);
    }

    @Test
    void videOuNullDonneAucunPoint() {
        illisible(null);
        illisible("");
        illisible("   ");
    }

    @Test
    void texteIllisibleDonneAucunPoint() {
        illisible("abc,def");
        illisible("Dakar");
        illisible("14.6937,");
        illisible(",");
        illisible("12");
    }

    @Test
    void plusDeDeuxNombresRefuse() {
        illisible("1,2,3");
        illisible("1 2 3");
        illisible("14,6937,-17,4441");
    }

    @Test
    void horsBornesRefuse() {
        illisible("91,0");
        illisible("-91,0");
        illisible("0,181");
        illisible("0,-181");
    }

    @Test
    void nonFiniRefuse() {
        illisible("NaN,1");
        illisible("1,NaN");
        illisible("Infinity,1");
        illisible("1,-Infinity");
    }

    @Test
    void bornesExactesAcceptees() {
        Point a = lire("90,180");
        assertEquals(90.0, a.latitude(), 0.0);
        assertEquals(180.0, a.longitude(), 0.0);
        Point b = lire("-90,-180");
        assertEquals(-90.0, b.latitude(), 0.0);
        assertEquals(-180.0, b.longitude(), 0.0);
    }

    @Test
    void validesExigeDeuxValeursFiniesDansLesBornes() {
        assertTrue(Coordonnees.valides(14.69, -17.44));
        assertTrue(Coordonnees.valides(0.0, 0.0));
        assertFalse(Coordonnees.valides(null, 1.0));
        assertFalse(Coordonnees.valides(1.0, null));
        assertFalse(Coordonnees.valides(Double.NaN, 1.0));
        assertFalse(Coordonnees.valides(1.0, Double.POSITIVE_INFINITY));
        assertFalse(Coordonnees.valides(90.0001, 0.0));
        assertFalse(Coordonnees.valides(0.0, -180.0001));
    }

    @Test
    void formaterDonneSixDecimalesEtPointDecimal() {
        assertEquals("14.693700,-17.444100", Coordonnees.formater(14.6937, -17.4441));
        assertEquals("0.000000,0.000000", Coordonnees.formater(0, 0));
    }

    @Test
    void formaterIgnoreLaLocaleDeLaMachine() {
        Locale avant = Locale.getDefault();
        try {
            Locale.setDefault(Locale.FRANCE); // virgule décimale en France
            assertEquals("14.693700,-17.444100", Coordonnees.formater(14.6937, -17.4441));
        } finally {
            Locale.setDefault(avant);
        }
    }

    @Test
    void lireRetrouveCeQueFormaterEcrit() {
        double[][] cas = {{14.6937, -17.4441}, {-33.8688, 151.2093}, {0.000001, -0.000001}, {89.999999, 179.999999}};
        for (double[] c : cas) {
            Point p = lire(Coordonnees.formater(c[0], c[1]));
            assertEquals(c[0], p.latitude(), 1e-6);
            assertEquals(c[1], p.longitude(), 1e-6);
        }
    }
}