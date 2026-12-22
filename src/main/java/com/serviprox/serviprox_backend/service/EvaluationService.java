package com.serviprox.serviprox_backend.service;

import com.serviprox.serviprox_backend.dto.EvaluationDTO;
import com.serviprox.serviprox_backend.entity.Commande;
import com.serviprox.serviprox_backend.entity.Evaluation;
import com.serviprox.serviprox_backend.enums.StatutCommande;
import com.serviprox.serviprox_backend.repository.ClientRepository;
import com.serviprox.serviprox_backend.repository.CommandeRepository;
import com.serviprox.serviprox_backend.repository.EvaluationRepository;
import com.serviprox.serviprox_backend.repository.PrestataireRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.util.Comparator;
import java.util.List;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class EvaluationService {
    private final EvaluationRepository evaluationRepository;
    private final PrestataireRepository prestataireRepository;
    private final ClientRepository clientRepository;
    private final CommandeRepository commandeRepository;
    private final NotificationService notificationService;

    // La colonne « commentaire » est une chaîne courte (255 caractères)
    public static final int COMMENTAIRE_MAX = 255;

    // Les plus récentes d'abord (un avis sans date passe en dernier)
    private static final Comparator<Evaluation> PLUS_RECENTES_D_ABORD =
            Comparator.comparing(Evaluation::getDateEvaluation,
                    Comparator.nullsLast(Comparator.<LocalDateTime>reverseOrder()));

    // ═══ CREATE ═══
    // Client note le prestataire
    // après clôture de la commande
    // Note de 1 à 5
    // Recalcul automatique moyenne prestataire
    //
    // Les refus (note, commentaire, commande) sont des IllegalArgumentException :
    // le contrôleur les renvoie en 400 avec le message, Flutter l'affiche tel quel.

    public EvaluationDTO creerEvaluation(EvaluationDTO dto){

        if (dto == null) {
            throw new IllegalArgumentException("Évaluation vide");
        }

        // verifions que la note est valide (1-> 5)

        if (dto.getNote() == null || dto.getNote() < 1 || dto.getNote() > 5){

            throw new IllegalArgumentException("La note doit  être entre 1 et 5");
        }

        String commentaire = nettoyer(dto.getCommentaire());
        if (commentaire != null && commentaire.length() > COMMENTAIRE_MAX) {
            throw new IllegalArgumentException(
                    "Le commentaire est trop long (" + COMMENTAIRE_MAX + " caractères au maximum)");
        }

        if (dto.getClientId() == null) {
            throw new IllegalArgumentException("Client manquant");
        }
        if (dto.getPrestataireId() == null) {
            throw new IllegalArgumentException("Prestataire manquant");
        }

        var client= clientRepository
                .findById(dto.getClientId())
                .orElseThrow(()-> new IllegalArgumentException("Client Introuvable"));
        var prestataire = prestataireRepository
                .findById(dto.getPrestataireId())
                .orElseThrow(()-> new IllegalArgumentException("Prestataire Introuvable"));

        // Si l'avis concerne une commande : elle doit être clôturée, être celle du client,
        // avoir été réalisée par ce prestataire et ne pas être déjà évaluée.
        if (dto.getCommandeId() != null) {
            Commande commande = commandeRepository
                    .findById(dto.getCommandeId())
                    .orElseThrow(()-> new IllegalArgumentException("Commande Introuvable"));
            boolean dejaEvaluee = evaluationRepository
                    .findByClientId(dto.getClientId())
                    .stream()
                    .anyMatch(e -> dto.getCommandeId().equals(e.getCommandeId()));
            String refus = refus(commande, dto.getClientId(), dto.getPrestataireId(), dejaEvaluee);
            if (refus != null) {
                throw new IllegalArgumentException(refus);
            }
        }

        Evaluation evaluation= new Evaluation();
        evaluation.setClient(client);
        evaluation.setPrestataire(prestataire);
        evaluation.setCommandeId(dto.getCommandeId());
        evaluation.setNote(dto.getNote());
        evaluation.setCommentaire(commentaire);
        evaluation.setDateEvaluation(LocalDateTime.now());

        Evaluation saved = evaluationRepository.save(evaluation);
        // Recalculer note moyenne prestataire
        // Appelé après chaque nouvelle évaluation
        recalculerMoyenne(dto.getPrestataireId());

        // Notifier le prestataire
        notificationService.envoyer(
                dto.getPrestataireId(),
                "NOUVELLE_EVALUATION",
                "⭐ Nouvelle évaluation reçue : "
                        + dto.getNote() + "/5 — "
                        + (commentaire != null
                        ? commentaire
                        : "Sans commentaire")
        );
        return toDTO(saved);

    }

    // ═══ RÈGLE DE RÉFÉRENCE (Couche 1) ═══
    // Une commande peut recevoir un avis si :
    //   - elle est clôturée,
    //   - elle appartient au client qui note,
    //   - elle a été réalisée par le prestataire noté,
    //   - elle n'a pas déjà reçu d'avis.
    // Fonction pure : aucune base de données, AUCUNE lecture du type de service
    // (pressing, réparation, soins… suivent la même règle).
    // Renvoie le message du refus, ou null si tout est en règle.
    public static String refus(Commande commande, Long clientId, Long prestataireId,
                               boolean dejaEvaluee) {
        if (commande == null) {
            return "Commande Introuvable";
        }
        if (commande.getClient() == null || clientId == null
                || !clientId.equals(commande.getClient().getId())) {
            return "Cette commande n'est pas la vôtre";
        }
        if (commande.getPrestataire() == null || prestataireId == null
                || !prestataireId.equals(commande.getPrestataire().getId())) {
            return "Ce prestataire n'a pas réalisé cette commande";
        }
        if (commande.getStatutCommande() != StatutCommande.CLOTUREE) {
            return "Vous pourrez noter ce service une fois la commande clôturée";
        }
        if (dejaEvaluee) {
            return "Cette commande a déjà été évaluée";
        }
        return null;
    }

    // ═══ READ ALL ═══
    // Admin React — modération
    public List<EvaluationDTO>getAll(){

        return evaluationRepository.findAll()
                .stream()
                .map(this::toDTO)
                .collect(Collectors.toList());
    }
    // ═══ READ BY ID ═══

    public EvaluationDTO getById(Long id){

        return toDTO(evaluationRepository
                .findById(id)
                .orElseThrow(()-> new RuntimeException("Evaluation Introuvable")));

    }

    // ═══ READ BY PRESTATAIRE ═══
    // Afficher les avis d'un prestataire
    // dans son profil Flutter
    public List<EvaluationDTO>getByPrestataire(Long prestataireId){

        return evaluationRepository.findByPrestataireId(prestataireId)
                .stream()
                .sorted(PLUS_RECENTES_D_ABORD)
                .map(this::toDTO)
                .collect(Collectors.toList());
    }

    // ═══ READ BY CLIENT ═══
    // Historique des évaluations d'un client
    // (corrigé : cherchait avant les avis du PRESTATAIRE portant ce numéro)

    public List<EvaluationDTO>getByClient(Long clientId){

        return evaluationRepository.findByClientId(clientId)
                .stream()
                .sorted(PLUS_RECENTES_D_ABORD)
                .map(this::toDTO)
                .collect(Collectors.toList());
    }

    // ═══ DELETE ═══
    // Admin supprime une évaluation abusive
    // Ex: commentaire irrespectueux
    //     fausse note concurrentielle
    public void supprimer(Long id){

        Evaluation eval= evaluationRepository
                .findById(id)
                .orElseThrow(()-> new RuntimeException("Evalution Introuvable"));

        Long prestataireId =eval.getPrestataire().getId();
        evaluationRepository.deleteById(id);
        // Recalculer la moyenne après suppression
        recalculerMoyenne(prestataireId);

    }

    // ═══ RECALCUL MOYENNE ═══
    // Appelé après chaque CREATE ou DELETE
    // Note moyenne mise à jour en temps réel

    private void recalculerMoyenne(Long prestataireId){

        List<Evaluation> evals = evaluationRepository.findByPrestataireId(prestataireId);

        // Moyenne de toutes les évaluations
        double moyenne= evals.stream()
                .mapToInt(Evaluation::getNote)
                .average()
                .orElse(0.0);

        var prestataire = prestataireRepository
                .findById(prestataireId)
                .orElseThrow();

        prestataire.setNoteMoyenne(moyenne);
        prestataireRepository.save(prestataire);

    }

    // Texte saisi : espaces retirés aux extrémités, vide → null
    private static String nettoyer(String texte) {
        if (texte == null) {
            return null;
        }
        String propre = texte.trim();
        return propre.isEmpty() ? null : propre;
    }

    // ═══ MAPPER entité → DTO ═══
    public EvaluationDTO toDTO(Evaluation e) {
        EvaluationDTO dto = new EvaluationDTO();
        dto.setId(e.getId());
        dto.setNote(e.getNote());
        dto.setCommentaire(e.getCommentaire());
        dto.setCommandeId(e.getCommandeId());
        dto.setDateEvaluation(e.getDateEvaluation());
        if (e.getClient() != null) {
            dto.setClientId(e.getClient().getId());
            dto.setNomClient(
                    e.getClient().getNom()
                            + " " + e.getClient().getPrenom());
        }
        if (e.getPrestataire() != null) {
            dto.setPrestataireId(
                    e.getPrestataire().getId());
            dto.setNomPrestataire(
                    e.getPrestataire()
                            .getNomCommercial());
        }
        return dto;
    }


}