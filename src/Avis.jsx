import { useMemo, useState } from 'react';
import { api } from './api.js';
import { Alerte, Chargement, Modal, Vide, dateHeureFr, useCharge } from './ui.jsx';
import { etoiles, filtrerAvis, nombre, statsAvis } from './adminModel.js';

export default function Avis() {
  const charge = useCharge(() => api.evaluations(), []);
  const [rafraichie, setRafraichie] = useState(null); // liste relue après une suppression
  const [note, setNote] = useState('TOUS');
  const [texte, setTexte] = useState('');
  const [aSupprimer, setASupprimer] = useState(null);
  const [enCours, setEnCours] = useState(false);
  const [erreurAction, setErreurAction] = useState(null);
  const [resultat, setResultat] = useState(null); // { type: 'ok' | 'attention', texte }

  const donnees = rafraichie ?? charge.data;
  const tous = useMemo(() => (Array.isArray(donnees) ? donnees : []), [donnees]);
  const stats = useMemo(() => statsAvis(tous), [tous]);
  const visibles = useMemo(() => filtrerAvis(tous, { note, texte }), [tous, note, texte]);
  const maxRepartition = Math.max(1, ...stats.repartition.map((r) => r.nombre));

  const actualiser = () => {
    setRafraichie(null);
    setResultat(null);
    charge.recharger();
  };

  const fermer = () => {
    setASupprimer(null);
    setErreurAction(null);
  };

  const supprimer = async () => {
    const avis = aSupprimer;
    setEnCours(true);
    setErreurAction(null);
    try {
      await api.supprimerEvaluation(avis.id);
    } catch (e) {
      setErreurAction(e);
      setEnCours(false);
      return;
    }
    // On relit la liste pour vérifier que l'avis a bien disparu (voir la remarque dans les consignes).
    try {
      const apres = await api.evaluations();
      setRafraichie(apres);
      const encoreLa = Array.isArray(apres) && apres.some((e) => e && e.id === avis.id);
      setResultat(
        encoreLa
          ? {
              type: 'attention',
              texte:
                "Le serveur a répondu « OK » mais l'avis est toujours dans la base : la suppression n'est pas active " +
                'côté serveur. Appliquez le correctif AdminService.java (voir les consignes du lot 2).',
            }
          : { type: 'ok', texte: `Avis n° ${avis.id} supprimé.` },
      );
    } catch (e) {
      setResultat({
        type: 'attention',
        texte: 'La suppression a été envoyée mais la liste n\'a pas pu être relue : ' + e.message,
      });
      setRafraichie(null);
      charge.recharger();
    }
    setASupprimer(null);
    setEnCours(false);
  };

  return (
    <div className="page">
      <div className="page-entete">
        <div>
          <h1>Avis des clients</h1>
          <p>Les notes et commentaires laissés après les commandes clôturées. Supprimez un avis abusif ou injurieux.</p>
        </div>
        <div className="actions">
          <button type="button" className="btn secondaire" onClick={actualiser}>
            Actualiser
          </button>
        </div>
      </div>

      {resultat && (
        <Alerte type={resultat.type} onFermer={() => setResultat(null)}>
          {resultat.texte}
        </Alerte>
      )}
      {charge.erreur && <Alerte type="erreur">{charge.erreur.message}</Alerte>}

      {tous.length > 0 && (
        <div className="grille-kpi">
          <div className="kpi">
            <div className="kpi-valeur">{stats.total}</div>
            <div className="kpi-label">Avis reçus</div>
          </div>
          <div className="kpi">
            <div className="kpi-valeur">
              {stats.moyenne.toLocaleString('fr-FR', { minimumFractionDigits: 1, maximumFractionDigits: 1 })} ★
            </div>
            <div className="kpi-label">Note moyenne</div>
          </div>
          <div className="kpi kpi-large">
            <div className="kpi-label">Répartition</div>
            {stats.repartition.map((r) => (
              <div className="barre-ligne mini" key={r.note}>
                <span className="barre-label">{r.note} ★</span>
                <div className="barre-piste" role="presentation">
                  <div className="barre-remplie" style={{ width: `${(r.nombre / maxRepartition) * 100}%` }} />
                </div>
                <span className="barre-valeur">{r.nombre}</span>
              </div>
            ))}
          </div>
        </div>
      )}

      <div className="carte">
        <div className="barre-outils">
          <div className="champ">
            <label>
              <span className="champ-label">Note</span>
              <select value={note} onChange={(e) => setNote(e.target.value)}>
                <option value="TOUS">Toutes les notes</option>
                <option value="FAIBLES">Notes faibles (1 ou 2)</option>
                {[5, 4, 3, 2, 1].map((n) => (
                  <option key={n} value={String(n)}>
                    {n} étoile{n > 1 ? 's' : ''}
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
                placeholder="Client, prestataire, commentaire…"
                onChange={(e) => setTexte(e.target.value)}
              />
            </label>
          </div>
        </div>

        {charge.chargement && !rafraichie && <Chargement />}
        {!charge.chargement && !charge.erreur && tous.length === 0 && <Vide>Aucun avis pour le moment.</Vide>}
        {tous.length > 0 && (
          <>
            <p className="secondaire-texte compte-resultats" role="status">
              {visibles.length} avis affiché{visibles.length > 1 ? 's' : ''} sur {tous.length}
            </p>
            {visibles.length === 0 ? (
              <Vide>Aucun avis ne correspond à ces filtres.</Vide>
            ) : (
              <div className="defilement">
                <table className="tableau">
                  <thead>
                    <tr>
                      <th>Date</th>
                      <th>Client</th>
                      <th>Prestataire</th>
                      <th>Commande</th>
                      <th>Note</th>
                      <th>Commentaire</th>
                      <th />
                    </tr>
                  </thead>
                  <tbody>
                    {visibles.map((e) => (
                      <tr key={e.id}>
                        <td>{dateHeureFr(e.dateEvaluation)}</td>
                        <td>{e.nomClient || '—'}</td>
                        <td>{e.nomPrestataire || '—'}</td>
                        <td>{e.commandeId != null ? `n° ${e.commandeId}` : '—'}</td>
                        <td>
                          <span
                            className={'etoiles' + (nombre(e.note) <= 2 ? ' faible' : '')}
                            title={`${nombre(e.note)} sur 5`}
                            aria-label={`${nombre(e.note)} sur 5`}
                          >
                            {etoiles(e.note)}
                          </span>
                        </td>
                        <td className="commentaire">{e.commentaire || <span className="secondaire-texte">Sans commentaire</span>}</td>
                        <td>
                          <button type="button" className="btn secondaire petit" onClick={() => setASupprimer(e)}>
                            Supprimer
                          </button>
                        </td>
                      </tr>
                    ))}
                  </tbody>
                </table>
              </div>
            )}
          </>
        )}
      </div>

      {aSupprimer && (
        <Modal
          titre="Supprimer cet avis ?"
          onClose={enCours ? () => {} : fermer}
          pied={
            <>
              <button type="button" className="btn secondaire" onClick={fermer} disabled={enCours}>
                Annuler
              </button>
              <button type="button" className="btn danger" onClick={supprimer} disabled={enCours}>
                {enCours ? 'Suppression…' : 'Supprimer'}
              </button>
            </>
          }
        >
          {erreurAction && <Alerte type="erreur">{erreurAction.message}</Alerte>}
          <p>
            <strong>{etoiles(aSupprimer.note)}</strong> de {aSupprimer.nomClient || 'un client'} pour{' '}
            {aSupprimer.nomPrestataire || 'un prestataire'}
          </p>
          {aSupprimer.commentaire && <p className="citation">{aSupprimer.commentaire}</p>}
          <p className="secondaire-texte">Cette action est définitive. La note moyenne du prestataire sera recalculée.</p>
        </Modal>
      )}
    </div>
  );
}