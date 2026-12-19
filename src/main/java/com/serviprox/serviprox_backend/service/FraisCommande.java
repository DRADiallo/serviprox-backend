package com.serviprox.serviprox_backend.service;

/**
 * ═══════════════════════════════════════════════════════════════════
 * COUCHE 1 — les frais de déplacement d'une commande et leur effet sur le total
 * ═══════════════════════════════════════════════════════════════════
 *
 * La commande garde déjà trois montants et un total :
 *   Commande.prixParTypePrestations   les prestations (après le bilan)
 *   Commande.prixCourseCollecte       les frais de collecte
 *   Commande.prixCourseLivraison      les frais de livraison
 *   Commande.montantTotal             ce que le client doit payer
 *
 * Cette classe fixe la règle qui les relie. Elle est la même pour tous les services (aucun mot métier) :
 *
 *   total = prestations + frais de collecte + frais de livraison SI le client a demandé la livraison
 *
 *   • Frais de collecte : saisis par le prestataire dans le bilan, pour une commande dont une mission précède
 *     le bilan (la collecte à domicile). Ils entrent dans le devis que le client accepte.
 *   • Frais de livraison : PROPOSÉS par le prestataire quand il demande le paiement (LivraisonClientService
 *     .fixerFrais), MONTRÉS au client quand il choisit entre la livraison et le retrait, et ajoutés au total
 *     seulement s'il choisit la livraison. S'il change d'avis avant de payer, le total suit (totalApresChoix).
 *
 * Pas de Spring, pas de base de données : testable seule. Le montant payé reste celui du serveur (montantTotal).
 */
public final class FraisCommande {

    private FraisCommande() {
    }

    // ═══════════════════════════════════════════════════════════════
    // Lire un montant sans risque
    // ═══════════════════════════════════════════════════════════════

    /** Un montant lu sans risque : absent, négatif ou non fini → 0. */
    public static double montant(Double valeur) {
        if (valeur == null || !Double.isFinite(valeur) || valeur < 0) {
            return 0.0;
        }
        return valeur;
    }

    /**
     * Un frais à enregistrer : absent → 0 ; négatif ou non fini → refusé avec un message clair
     * (une faute de frappe ne doit jamais faire baisser le total).
     *
     * @param nom ce qu'on enregistre, au pluriel, sans article (« frais de collecte »)
     */
    public static double fraisValide(Double valeur, String nom) {
        if (valeur == null) {
            return 0.0;
        }
        if (!Double.isFinite(valeur) || valeur < 0) {
            throw new IllegalArgumentException("Les " + nom + " ne peuvent pas être négatifs");
        }
        return valeur;
    }

    // ═══════════════════════════════════════════════════════════════
    // La règle du total
    // ═══════════════════════════════════════════════════════════════

    /** Le frais de livraison qui compte dans le total : seulement si le client a demandé la livraison. */
    public static double livraisonComptee(Double fraisLivraison, Boolean livraisonDemandee) {
        return Boolean.TRUE.equals(livraisonDemandee) ? montant(fraisLivraison) : 0.0;
    }

    /** Le total de la commande : prestations + frais de collecte + frais de livraison s'il a choisi la livraison. */
    public static double total(Double prestations, Double fraisCollecte, Double fraisLivraison,
                               Boolean livraisonDemandee) {
        return montant(prestations) + montant(fraisCollecte) + livraisonComptee(fraisLivraison, livraisonDemandee);
    }

    /**
     * Le nouveau total quand le client fait ou change son choix : seul le frais de livraison entre ou sort,
     * tout le reste du total (ajustement du bilan, frais de collecte…) est gardé tel quel.
     * Refaire le même choix ne change rien ; le total ne descend jamais sous zéro.
     */
    public static double totalApresChoix(Double totalActuel, Double fraisLivraison, Boolean ancienChoix,
                                         Boolean nouveauChoix) {
        double ecart = livraisonComptee(fraisLivraison, nouveauChoix) - livraisonComptee(fraisLivraison, ancienChoix);
        return Math.max(0.0, montant(totalActuel) + ecart);
    }

    // ═══════════════════════════════════════════════════════════════
    // Les phrases (en français, prêtes à afficher)
    // ═══════════════════════════════════════════════════════════════

    /** « 5 500 FCFA » : espace entre les milliers, sans décimales (le FCFA n'a pas de centimes). */
    public static String texte(double montant) {
        double valeur = Double.isFinite(montant) && montant > 0 ? montant : 0.0;
        String chiffres = Long.toString(Math.round(valeur));
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < chiffres.length(); i++) {
            if (i > 0 && (chiffres.length() - i) % 3 == 0) {
                sb.append(' ');
            }
            sb.append(chiffres.charAt(i));
        }
        return sb.append(" FCFA").toString();
    }

    /** La réponse « oui » du choix, avec le supplément s'il y en a : « Oui, livrez-moi (+500 FCFA) ». */
    public static String libelleOui(String reponseOui, double fraisLivraison) {
        if (reponseOui == null || !(fraisLivraison > 0) || !Double.isFinite(fraisLivraison)) {
            return reponseOui;
        }
        return reponseOui.trim() + " (+" + texte(fraisLivraison) + ")";
    }

    /**
     * La phrase à ajouter au message du choix livraison / retrait quand un frais de livraison existe ;
     * vide sinon (et vide si le client a choisi le retrait : rien de plus à dire).
     *
     * @param demandee null = pas encore choisi, true = livraison, false = retrait
     * @param frais    le frais de livraison proposé
     * @param total    le total actuel de la commande
     */
    public static String phraseLivraison(boolean pourLeClient, Boolean demandee, double frais, double total) {
        if (!(frais > 0) || !Double.isFinite(frais)) {
            return "";
        }
        String f = texte(frais);
        if (demandee == null) {
            return pourLeClient
                    ? " La livraison à domicile coûte " + f + " de plus."
                    : " Frais de livraison proposés : " + f + " (comptés seulement si le client choisit la livraison).";
        }
        if (demandee) {
            return pourLeClient
                    ? " Frais de livraison : " + f + " (total à payer : " + texte(total) + ")."
                    : " Frais de livraison : " + f + " (total : " + texte(total) + ").";
        }
        return "";
    }

    /** Ce que le client doit savoir de plus quand le prestataire fixe le prix : frais de collecte, livraison en option. */
    public static String complementDevis(Double fraisCollecte, Double fraisLivraison, Boolean livraisonDemandee) {
        double collecte = montant(fraisCollecte);
        double livraison = montant(fraisLivraison);
        StringBuilder sb = new StringBuilder();
        if (collecte > 0) {
            sb.append(" Dont frais de collecte : ").append(texte(collecte)).append('.');
        }
        if (livraison > 0) {
            if (Boolean.TRUE.equals(livraisonDemandee)) {
                sb.append(" Dont frais de livraison : ").append(texte(livraison)).append('.');
            } else if (livraisonDemandee == null) {
                sb.append(" Livraison à domicile en option : +").append(texte(livraison)).append('.');
            }
        }
        return sb.toString();
    }
}