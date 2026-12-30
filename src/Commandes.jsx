import { useMemo, useState } from 'react';
import { api } from './api.js';
import { Alerte, Badge, Chargement, Modal, Vide, dateFr, dateHeureFr, montantFr, useCharge } from './ui.jsx';
import {
  STATUTS_COMMANDE,
  etapesDe,
  filtrerCommandes,
  indexEtapeCourante,
  libelleService,
  libellesServices,
  recentes,
  serviceDe,
  serviceParPrestataire,
  servicesPresents,
} from './adminModel.js';

// ── Éléments partagés (utilisés aussi par le tableau de bord et par les litiges) ──

export function BadgeStatutCommande({ statut }) {
  const connu = Object.prototype.hasOwnProperty.call(STATUTS_COMMANDE, statut) ? STATUTS_COMMANDE[statut] : null;
  return <Badge type={connu ? connu.type : 'neutre'}>{connu ? connu.label : statut || '—'}</Badge>;
}

/**
 * Tableau de commandes. « carte » = n° du prestataire → service (voir serviceParPrestataire),
 * « libelles » = code du service → nom affiché (voir libellesServices).
 */
export function TableauCommandes({ commandes, carte, libelles, onDetail, compact = false }) {
  return (
    <div className="defilement">
      <table className={'tableau' + (compact ? ' compact' : '')}>
        <thead>
          <tr>
            <th>N°</th>
            {!compact && <th>Date</th>}
            <th>Client</th>
            <th className="col-presta">Prestataire</th>
            <th>Statut</th>
            <th className="col-montant">Montant</th>
            {onDetail && <th />}
          </tr>
        </thead>
        <tbody>
          {commandes.map((c) => {
            const service = serviceDe(c, carte);
            return (
              <tr key={c.id}>
                <td>
                  <strong>n° {c.id}</strong>
                </td>
                {!compact && <td>{dateFr(c.dateCommande)}</td>}
                <td>
                  {c.nomClient || '—'}
                  {c.telephoneClient && <div className="secondaire-texte">{c.telephoneClient}</div>}
                </td>
                <td className="col-presta">
                  {c.nomPrestataire || '—'}
                  {service && (
                    <div>
                      <Badge type="info">{libelleService(service, libelles)}</Badge>
                    </div>
                  )}
                </td>
                <td>
                  <BadgeStatutCommande statut={c.statut} />
                  {c.statut === 'EN_COURS' && c.etapeCourante && (
                    <div className="secondaire-texte">étape : {c.etapeCourante}</div>
                  )}
                </td>
                <td className="col-montant">{montantFr(c.montantTotal)}</td>
                {onDetail && (
                  <td>
                    <button type="button" className="btn secondaire petit" onClick={() => onDetail(c)}>
                      Détails
                    </button>
                  </td>
                )}
              </tr>
            );
          })}
        </tbody>
      </table>
    </div>
  );
}

function Fiche({ titre, children }) {
  return (
    <section className="fiche">
      <h4>{titre}</h4>
      {children}
    </section>
  );
}

function Ligne({ label, children }) {
  const vide = children === null || children === undefined || children === '' || children === false;
  return (
    <div className="fiche-ligne">
      <span className="fiche-label">{label}</span>
      <span className="fiche-valeur">{vide ? '—' : children}</span>
    </div>
  );
}

function ouiNon(valeur) {
  if (valeur === true) return 'Oui';
  if (valeur === false) return 'Non';
  return null;
}

function jsonLisible(texte) {
  if (texte === null || texte === undefined || texte === '') return null;
  if (typeof texte !== 'string') return JSON.stringify(texte, null, 2);
  try {
    return JSON.stringify(JSON.parse(texte), null, 2);
  } catch {
    return texte;
  }
}

function personne(nom, telephone) {
  if (!nom) return null;
  return (
    <>
      {nom}
      {telephone && <span className="secondaire-texte"> · {telephone}</span>}
    </>
  );
}

/** Fenêtre « détails » d'une commande : lecture seule. */
export function DetailCommande({ commande: c, service, libelles, onClose }) {
  const etapes = etapesDe(c);
  const courante = indexEtapeCourante(c, etapes);
  const cloturee = c.statut === 'CLOTUREE';
  const constat = jsonLisible(c.constatQuantite);
  const lignes = Array.isArray(c.lignes) ? c.lignes : [];
  const aPaiement = c.operateurPaiement || c.transactionId || c.montantPaye != null || c.datePaiement;

  let livraison = null;
  if (c.livraisonDemandee === true) livraison = 'Livraison à domicile demandée';
  else if (c.livraisonDemandee === false) livraison = 'Retrait sur place';

  return (
    <Modal
      large
      titre={`Commande n° ${c.id}`}
      onClose={onClose}
      pied={
        <button type="button" className="btn secondaire" onClick={onClose}>
          Fermer
        </button>
      }
    >
      <div className="puces fiche-entete">
        <BadgeStatutCommande statut={c.statut} />
        {service && <Badge type="info">{libelleService(service, libelles)}</Badge>}
        {c.devisEnAttente && <Badge type="attente">Devis en attente de la réponse du client</Badge>}
        <span className="secondaire-texte">
          Passée le {c.dateHeureCommande ? dateHeureFr(c.dateHeureCommande) : dateFr(c.dateCommande)}
        </span>
      </div>

      {etapes.length > 0 && (
        <Fiche titre="Déroulement">
          <div className="chronologie">
            {etapes.map((e, i) => {
              const faite = cloturee || (courante >= 0 && i < courante);
              const enCours = !cloturee && i === courante;
              return (
                <span key={`${e}-${i}`} className="chronologie-element">
                  {i > 0 && <span className="fleche">→</span>}
                  <span className={'etape-puce' + (faite ? ' faite' : '') + (enCours ? ' courante' : '')}>
                    {faite ? '✓ ' : ''}
                    {e}
                  </span>
                </span>
              );
            })}
          </div>
          {courante < 0 && !cloturee && (
            <p className="secondaire-texte">
              Étape exacte non déterminée pour le statut « {STATUTS_COMMANDE[c.statut]?.label || c.statut || '—'} ».
            </p>
          )}
        </Fiche>
      )}

      <div className="grille-fiches">
        <Fiche titre="Personnes">
          <Ligne label="Client">{personne(c.nomClient, c.telephoneClient)}</Ligne>
          <Ligne label="Prestataire">{c.nomPrestataire}</Ligne>
          <Ligne label="Agent de collecte">{personne(c.nomAgentCollecte, c.telephoneAgentCollecte)}</Ligne>
          <Ligne label="Agent de livraison">{personne(c.nomAgentLivraison, c.telephoneAgentLivraison)}</Ligne>
        </Fiche>

        <Fiche titre="Remise et livraison">
          <Ligne label="Mode de dépôt">{c.modeDepot}</Ligne>
          <Ligne label="Livraison">{livraison}</Ligne>
          <Ligne label="Description">{c.descriptionColis}</Ligne>
        </Fiche>
      </div>

      {lignes.length > 0 && (
        <Fiche titre="Prestations commandées">
          <div className="defilement">
            <table className="tableau">
              <thead>
                <tr>
                  <th>Prestation</th>
                  <th>Quantité</th>
                  <th>Prix unitaire</th>
                  <th>Montant</th>
                </tr>
              </thead>
              <tbody>
                {lignes.map((l, i) => (
                  <tr key={i}>
                    <td>{l.typePrestation || '—'}</td>
                    <td>
                      {l.quantite ?? '—'} {l.unite || ''}
                    </td>
                    <td>{montantFr(l.prixUnitaire)}</td>
                    <td>{montantFr(l.montantLigne)}</td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
        </Fiche>
      )}

      <div className="grille-fiches">
        <Fiche titre="Prix">
          <Ligne label="Prestations">{c.prixParTypePrestations != null ? montantFr(c.prixParTypePrestations) : null}</Ligne>
          <Ligne label="Course de collecte">{c.prixCourseCollecte != null ? montantFr(c.prixCourseCollecte) : null}</Ligne>
          <Ligne label="Course de livraison">{c.prixCourseLivraison != null ? montantFr(c.prixCourseLivraison) : null}</Ligne>
          <Ligne label="Total">{c.montantTotal != null ? <strong>{montantFr(c.montantTotal)}</strong> : null}</Ligne>
          <Ligne label="Prix accepté par le client">{ouiNon(c.prixAccepteClient)}</Ligne>
          <Ligne label="Détail du prix réel">{c.detailPrixReel}</Ligne>
        </Fiche>

        <Fiche titre="Paiement">
          <Ligne label="Paiement en ligne accepté">{ouiNon(c.acceptePaiementEnLigne)}</Ligne>
          {aPaiement ? (
            <>
              <Ligne label="Moyen de paiement">{c.operateurPaiement}</Ligne>
              <Ligne label="Référence">{c.transactionId}</Ligne>
              <Ligne label="Montant payé">{c.montantPaye != null ? montantFr(c.montantPaye) : null}</Ligne>
              <Ligne label="Date du paiement">{c.datePaiement ? dateHeureFr(c.datePaiement) : null}</Ligne>
            </>
          ) : (
            <p className="secondaire-texte">Aucun paiement enregistré pour le moment.</p>
          )}
        </Fiche>
      </div>

      {constat && (
        <details className="fiche-technique">
          <summary>Règles du constat enregistrées pour cette commande (technique)</summary>
          <pre className="json">{constat}</pre>
        </details>
      )}
    </Modal>
  );
}

// ── Page « Commandes » ───────────────────────────────────────────────────

export default function Commandes() {
  const commandes = useCharge(() => api.commandes(), []);
  const prestataires = useCharge(() => api.prestataires(), []);
  const configs = useCharge(() => api.services(), []);
  const [statut, setStatut] = useState('TOUS');
  const [service, setService] = useState('TOUS');
  const [texte, setTexte] = useState('');
  const [detail, setDetail] = useState(null);

  const carte = useMemo(() => serviceParPrestataire(prestataires.data), [prestataires.data]);
  const libelles = useMemo(() => libellesServices(configs.data), [configs.data]);
  const toutes = useMemo(() => (Array.isArray(commandes.data) ? commandes.data : []), [commandes.data]);
  const services = useMemo(() => servicesPresents(toutes, carte), [toutes, carte]);
  const visibles = useMemo(
    () => recentes(filtrerCommandes(toutes, { statut, service, texte }, carte), Infinity),
    [toutes, statut, service, texte, carte],
  );

  const actualiser = () => {
    commandes.recharger();
    prestataires.recharger();
    configs.recharger();
  };

  return (
    <div className="page">
      <div className="page-entete">
        <div>
          <h1>Commandes</h1>
          <p>Toutes les commandes de la plateforme, quel que soit le service. Lecture seule.</p>
        </div>
        <div className="actions">
          <button type="button" className="btn secondaire" onClick={actualiser}>
            Actualiser
          </button>
        </div>
      </div>

      {commandes.erreur && <Alerte type="erreur">{commandes.erreur.message}</Alerte>}
      {!commandes.erreur && prestataires.erreur && (
        <Alerte type="attention">
          La liste des prestataires n'a pas pu être chargée : le service de chaque commande n'est pas affiché.
        </Alerte>
      )}

      <div className="carte">
        <div className="barre-outils">
          <div className="champ">
            <label>
              <span className="champ-label">Statut</span>
              <select value={statut} onChange={(e) => setStatut(e.target.value)}>
                <option value="TOUS">Tous les statuts</option>
                {Object.entries(STATUTS_COMMANDE).map(([code, s]) => (
                  <option key={code} value={code}>
                    {s.label}
                  </option>
                ))}
              </select>
            </label>
          </div>
          <div className="champ">
            <label>
              <span className="champ-label">Service</span>
              <select value={service} onChange={(e) => setService(e.target.value)}>
                <option value="TOUS">Tous les services</option>
                {services.map((s) => (
                  <option key={s} value={s}>
                    {libelleService(s, libelles)}
                  </option>
                ))}
              </select>
            </label>
          </div>
          <div className="champ champ-large">
            <label>
              <span className="champ-label">Recherche</span>
              <input
                type="search"
                value={texte}
                placeholder="n° 12, client, prestataire, téléphone…"
                onChange={(e) => setTexte(e.target.value)}
              />
            </label>
          </div>
        </div>

        {commandes.chargement && <Chargement />}
        {!commandes.chargement && !commandes.erreur && toutes.length === 0 && <Vide>Aucune commande pour le moment.</Vide>}
        {!commandes.chargement && toutes.length > 0 && (
          <>
            <p className="secondaire-texte compte-resultats" role="status">
              {visibles.length} commande{visibles.length > 1 ? 's' : ''} affichée{visibles.length > 1 ? 's' : ''} sur{' '}
              {toutes.length}
            </p>
            {visibles.length === 0 ? (
              <Vide>Aucune commande ne correspond à ces filtres.</Vide>
            ) : (
              <TableauCommandes commandes={visibles} carte={carte} libelles={libelles} onDetail={setDetail} />
            )}
          </>
        )}
      </div>

      {detail && (
        <DetailCommande commande={detail} service={serviceDe(detail, carte)} libelles={libelles} onClose={() => setDetail(null)} />
      )}
    </div>
  );
}