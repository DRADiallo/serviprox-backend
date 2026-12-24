package com.serviprox.serviprox_backend.service;

import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

@Service
@Slf4j
public class SmsService {

    // En production → Twilio ou Orange SMS API
    // Pour l'instant → simulation dans les logs
    public void envoyerOtp(
            String telephone, String code) {

        // ← Simulation SMS
        // En production remplacer par vrai SMS
        log.info(
                "╔══════════════════════════════╗");
        log.info(
                "║  SMS ServiProx               ║");
        log.info(
                "║  Destinataire : {}  ║", telephone);
        log.info(
                "║  Votre code   : {}        ║", code);
        log.info(
                "║  Expire dans  : 2 minutes    ║");
        log.info(
                "╚══════════════════════════════╝");


    }
    // ← AJOUT : log PIN agent
    public void loggerPinAgent(
            String telephone,
            String nom,
            String pinClair) {

        log.info(
                "╔══════════════════════════════╗");
        log.info(
                "║  AGENT CRÉÉ — CODE PIN       ║");
        log.info(
                "║  Nom    : {}           ║", nom);
        log.info(
                "║  Tel    : {}      ║", telephone);
        log.info(
                "║  PIN    : {}          ║", pinClair);
        log.info(
                "║  → Communiquer à l'agent     ║");
        log.info(
                "╚══════════════════════════════╝");
    }

    // ═══════════════════════════════════════
    // Mot de passe oublié — AJOUT 24/12
    // ───────────────────────────────────────
    // Même principe que envoyerOtp : simulation dans le journal du serveur.
    // En production → remplacer le contenu de ces deux méthodes par le vrai fournisseur de SMS
    // (et NE PLUS écrire le code dans le journal).
    // ═══════════════════════════════════════
    public void envoyerCodeReinitialisation(
            String telephone, String code, int minutes) {

        log.info(
                "╔══════════════════════════════╗");
        log.info(
                "║  SMS ServiProx               ║");
        log.info(
                "║  MOT DE PASSE OUBLIÉ         ║");
        log.info(
                "║  Destinataire : {}", telephone);
        log.info(
                "║  Code         : {}", code);
        log.info(
                "║  Valable      : {} minutes", minutes);
        log.info(
                "╚══════════════════════════════╝");
    }

    // Avis envoyé après le changement : si ce n'est pas le titulaire qui l'a fait, il le sait aussitôt.
    public void envoyerAvisMotDePasseModifie(String telephone) {

        log.info(
                "SMS ServiProx → {} : votre mot de passe vient d'être modifié. "
                        + "Si ce n'est pas vous, contactez le support.",
                telephone);
    }

}
