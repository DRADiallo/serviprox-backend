import { useMemo, useState } from 'react';
import { api } from './api.js';
import { Alerte, Badge, Chargement, Modal, Vide, useCharge } from './ui.jsx';

const STATUTS = {
  ACTIF: { label: 'Actif', type: 'ok' },
  EN_ATTENTE_VALIDATION: { label: 'En attente', type: 'attente' },
  SUSPENDU: { label: 'Suspendu', type: 'erreur' },
  INACTIF: { label: 'Rejeté / inactif', type: 'neutre' },
  // Le serveur n'envoie que « ouvert » (vrai pour un compte actif) : un compte non ouvert et non en attente est suspendu ou rejeté.
  HORS_SERVICE: { label: 'Suspendu ou rejeté', type: 'erreur' },
};

function BadgeStatut({ statut }) {
  const s = STATUTS[statut];
  return s ? <Badge type={s.type}>{s.label}</Badge> : <span className="secondaire-texte">—</span>;
}

export default function Prestataires() {
  const [onglet, setOnglet] = useState('attente');
  const attente = useCharge(() => api.prestatairesEnAttente(), []);
  const tous = useCharge(() => api.prestataires(), []);
  const [action, setAction] = useState(null); // { type: 'rejeter' | 'suspendre', p }
  const [motif, setMotif] = useState('');
  const [enCours, setEnCours] = useState(null);
  const [message, setMessage] = useState(null);
  const [erreurAction, setErreurAction] = useState(null);

  const idsAttente = useMemo(() => new Set((attente.data || []).map((p) => p.id)), [attente.data]);
  const liste = onglet === 'attente' ? attente.data || [] : tous.data || [];
  const chargement = onglet === 'attente' ? attente.chargement : tous.chargement;
  const erreur = onglet === 'attente' ? attente.erreur : tous.erreur;

  // La liste complète n'envoie pas le statut mais « ouvert » (compte actif) : on le déduit, avec la liste « en attente ».
  const statutDe = (p) => {
    if (p.statut) return p.statut;
    if (idsAttente.has(p.id)) return 'EN_ATTENTE_VALIDATION';
    if (p.ouvert === true) return 'ACTIF';
    if (p.ouvert === false) return 'HORS_SERVICE';
    return null;
  };

  const recharger = () => {
    attente.recharger();
    tous.recharger();
  };

  const executer = async (id, nom, appel, texteSucces) => {
    setEnCours(id);
    setErreurAction(null);
    try {
      await appel();
      setMessage(`${nom} : ${texteSucces}`);
      setAction(null);
      setMotif('');
      recharger();
    } catch (e) {
      setErreurAction(e);
    } finally {
      setEnCours(null);
    }
  };

  const valider = (p) => executer(p.id, p.nomCommercial, () => api.validerPrestataire(p.id), 'compte validé, le prestataire peut configurer son service.');
  const reactiver = (p) => executer(p.id, p.nomCommercial, () => api.reactiverPrestataire(p.id), 'compte réactivé.');
  const confirmerMotif = () => {
    const { type, p } = action;
    if (type === 'rejeter') {
      return executer(p.id, p.nomCommercial, () => api.rejeterPrestataire(p.id, motif.trim()), 'inscription rejetée.');
    }
    return executer(p.id, p.nomCommercial, () => api.suspendrePrestataire(p.id, motif.trim()), 'compte suspendu.');
  };

  const boutons = (p) => {
    const statut = statutDe(p);
    const occupe = enCours === p.id;
    const out = [];
    if (statut === 'EN_ATTENTE_VALIDATION') {
      out.push(
        <button key="v" type="button" className="btn succes petit" disabled={occupe} onClick={() => valider(p)}>
          Valider
        </button>,
        <button key="r" type="button" className="btn secondaire petit" disabled={occupe} onClick={() => setAction({ type: 'rejeter', p })}>
          Rejeter
        </button>,
      );
    } else if (statut === 'ACTIF') {
      out.push(
        <button key="s" type="button" className="btn secondaire petit" disabled={occupe} onClick={() => setAction({ type: 'suspendre', p })}>
          Suspendre
        </button>,
      );
    } else if (statut === 'SUSPENDU' || statut === 'INACTIF' || statut === 'HORS_SERVICE') {
      out.push(
        <button key="a" type="button" className="btn succes petit" disabled={occupe} onClick={() => reactiver(p)}>
          Réactiver
        </button>,
      );
    } else {
      out.push(
        <button key="s" type="button" className="btn secondaire petit" disabled={occupe} onClick={() => setAction({ type: 'suspendre', p })}>
          Suspendre
        </button>,
        <button key="a" type="button" className="btn secondaire petit" disabled={occupe} onClick={() => reactiver(p)}>
          Réactiver
        </button>,
      );
    }
    return out;
  };

  return (
    <div className="page">
      <div className="page-entete">
        <div>
          <h1>Prestataires</h1>
          <p>Validez les comptes des prestataires : tant qu'un compte n'est pas validé, il ne peut pas recevoir de commandes.</p>
        </div>
        <div className="actions">
          <button type="button" className="btn secondaire" onClick={recharger}>
            Actualiser
          </button>
        </div>
      </div>

      {message && (
        <Alerte type="ok" onFermer={() => setMessage(null)}>
          {message}
        </Alerte>
      )}
      {erreurAction && !action && (
        <Alerte type="erreur" onFermer={() => setErreurAction(null)}>
          {erreurAction.message}
        </Alerte>
      )}

      <div className="onglets" role="tablist">
        <button type="button" role="tab" aria-selected={onglet === 'attente'} className={'onglet' + (onglet === 'attente' ? ' actif' : '')} onClick={() => setOnglet('attente')}>
          En attente de validation
          {attente.data && attente.data.length > 0 && (
            <span className="compteur">
              <Badge type="attente">{attente.data.length}</Badge>
            </span>
          )}
        </button>
        <button type="button" role="tab" aria-selected={onglet === 'tous'} className={'onglet' + (onglet === 'tous' ? ' actif' : '')} onClick={() => setOnglet('tous')}>
          Tous les prestataires
        </button>
      </div>

      {erreur && <Alerte type="erreur">{erreur.message}</Alerte>}
      <div className="carte">
        {chargement && <Chargement />}
        {!chargement && !erreur && liste.length === 0 && (
          <Vide>{onglet === 'attente' ? 'Aucun prestataire en attente de validation.' : 'Aucun prestataire.'}</Vide>
        )}
        {liste.length > 0 && (
          <div className="defilement">
            <table className="tableau">
              <thead>
                <tr>
                  <th>Prestataire</th>
                  <th>Service</th>
                  <th>Zone</th>
                  <th>Note</th>
                  <th>Statut</th>
                  <th>Actions</th>
                </tr>
              </thead>
              <tbody>
                {liste.map((p) => (
                  <tr key={p.id}>
                    <td>
                      <strong>{p.nomCommercial || '(sans nom)'}</strong>
                      <div className="secondaire-texte">n° {p.id}</div>
                    </td>
                    <td>
                      <Badge type="info">{p.typeService || '—'}</Badge>
                    </td>
                    <td>
                      {p.zone || '—'}
                      {p.adresse && <div className="secondaire-texte">{p.adresse}</div>}
                    </td>
                    <td>{p.noteMoyenne ? `${Number(p.noteMoyenne).toFixed(1)} ★` : '—'}</td>
                    <td>
                      <BadgeStatut statut={statutDe(p)} />
                    </td>
                    <td>
                      <div className="cellule-actions">{boutons(p)}</div>
                    </td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
        )}
      </div>

      {action && (
        <Modal
          titre={`${action.type === 'rejeter' ? 'Rejeter' : 'Suspendre'} « ${action.p.nomCommercial} » ?`}
          onClose={() => {
            setAction(null);
            setMotif('');
            setErreurAction(null);
          }}
          pied={
            <>
              <button
                type="button"
                className="btn secondaire"
                onClick={() => {
                  setAction(null);
                  setMotif('');
                  setErreurAction(null);
                }}
              >
                Annuler
              </button>
              <button type="button" className="btn danger" disabled={motif.trim().length < 3 || enCours !== null} onClick={confirmerMotif}>
                {action.type === 'rejeter' ? 'Rejeter' : 'Suspendre'}
              </button>
            </>
          }
        >
          {erreurAction && <Alerte type="erreur">{erreurAction.message}</Alerte>}
          <p>Le prestataire reçoit une notification avec ce motif.</p>
          <div className="champ">
            <label>
              <span className="champ-label">Motif (obligatoire)</span>
              <textarea rows={3} value={motif} onChange={(e) => setMotif(e.target.value)} autoFocus />
            </label>
          </div>
        </Modal>
      )}
    </div>
  );
}