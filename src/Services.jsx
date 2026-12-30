import { useMemo, useState } from 'react';
import { Link } from 'react-router-dom';
import { api } from './api.js';
import { isObj, lireJson, payloadDepuisEntite } from './serviceModel.js';
import { Alerte, Badge, Chargement, Modal, Vide, telechargerJson, useCharge } from './ui.jsx';

function etapesDe(s) {
  const r = lireJson(s.etapes);
  return r.ok && Array.isArray(r.valeur) ? r.valeur.filter((x) => typeof x === 'string') : [];
}

function compter(texte, cleListe) {
  const r = lireJson(texte);
  if (!r.ok || r.valeur == null) return 0;
  if (Array.isArray(r.valeur)) return r.valeur.length;
  if (isObj(r.valeur) && Array.isArray(r.valeur[cleListe])) return r.valeur[cleListe].length;
  return 0;
}

export default function Services() {
  const { data, erreur, chargement, recharger } = useCharge(() => api.services(), []);
  const [recherche, setRecherche] = useState('');
  const [aDesactiver, setADesactiver] = useState(null);
  const [message, setMessage] = useState(null);
  const [erreurAction, setErreurAction] = useState(null);
  const [enCours, setEnCours] = useState(false);

  const services = useMemo(() => {
    const liste = Array.isArray(data) ? [...data] : [];
    liste.sort((a, b) => String(a.typeService).localeCompare(String(b.typeService)));
    const q = recherche.trim().toLowerCase();
    return q
      ? liste.filter((s) => `${s.typeService} ${s.labelAffiche}`.toLowerCase().includes(q))
      : liste;
  }, [data, recherche]);

  const changerStatut = async (s, activer) => {
    setEnCours(true);
    setErreurAction(null);
    try {
      if (activer) await api.activerService(s.id);
      else await api.desactiverService(s.id);
      setMessage(
        activer
          ? `« ${s.labelAffiche || s.typeService} » est actif : il apparaît dans l'application.`
          : `« ${s.labelAffiche || s.typeService} » est désactivé : il n'apparaît plus dans l'application.`,
      );
      setADesactiver(null);
      recharger();
    } catch (e) {
      setErreurAction(e);
    } finally {
      setEnCours(false);
    }
  };

  return (
    <div className="page">
      <div className="page-entete">
        <div>
          <h1>Services</h1>
          <p>
            Ajouter un service ici suffit : l'application l'affiche aux prestataires (inscription) et aux clients, sans
            toucher au code.
          </p>
        </div>
        <div className="actions">
          <Link to="/services/nouveau" className="btn primaire">
            + Nouveau service
          </Link>
        </div>
      </div>

      {message && (
        <Alerte type="ok" onFermer={() => setMessage(null)}>
          {message}
        </Alerte>
      )}
      {erreurAction && <Alerte type="erreur" onFermer={() => setErreurAction(null)}>{erreurAction.message}</Alerte>}
      {erreur && <Alerte type="erreur">{erreur.message}</Alerte>}

      <div className="carte">
        <div className="champ" style={{ maxWidth: 320, marginBottom: 12 }}>
          <input
            type="search"
            placeholder="Rechercher un service…"
            value={recherche}
            onChange={(e) => setRecherche(e.target.value)}
          />
        </div>
        {chargement && <Chargement />}
        {!chargement && !erreur && services.length === 0 && <Vide>Aucun service.</Vide>}
        {services.length > 0 && (
          <div className="defilement">
            <table className="tableau">
              <thead>
                <tr>
                  <th>Service</th>
                  <th>Parcours</th>
                  <th>Options</th>
                  <th>Fiches</th>
                  <th>Missions</th>
                  <th>Statut</th>
                  <th>Actions</th>
                </tr>
              </thead>
              <tbody>
                {services.map((s) => {
                  const etapes = etapesDe(s);
                  return (
                    <tr key={s.id}>
                      <td>
                        <strong>{s.labelAffiche || s.typeService}</strong>
                        <div className="secondaire-texte mono">{s.typeService}</div>
                      </td>
                      <td>
                        <div className="puces">
                          {etapes.length === 0 && <span className="secondaire-texte">—</span>}
                          {etapes.map((e) => (
                            <Badge key={e} type="info">
                              {e}
                            </Badge>
                          ))}
                        </div>
                      </td>
                      <td>
                        <div className="puces">
                          {s.avecAgent && <Badge type="violet">Agent</Badge>}
                          {s.exigeDevis && <Badge type="attente">Devis</Badge>}
                          {s.exigePreuve && <Badge>Preuves</Badge>}
                          {s.acceptePaiementEnLigne && <Badge type="ok">Paiement en ligne</Badge>}
                        </div>
                      </td>
                      <td>{compter(s.fichesEtapes, 'fiches')}</td>
                      <td>{compter(s.missionsAgent, 'missions')}</td>
                      <td>{s.actif ? <Badge type="ok">Actif</Badge> : <Badge type="erreur">Désactivé</Badge>}</td>
                      <td>
                        <div className="cellule-actions">
                          <Link to={`/services/${s.id}`} className="btn secondaire petit">
                            Modifier
                          </Link>
                          <Link to={`/services/nouveau?modele=${s.id}`} className="btn secondaire petit">
                            Dupliquer
                          </Link>
                          <button
                            type="button"
                            className="btn secondaire petit"
                            onClick={() => telechargerJson(`service_${s.typeService}.json`, payloadDepuisEntite(s))}
                          >
                            Exporter
                          </button>
                          {s.actif ? (
                            <button type="button" className="btn secondaire petit" onClick={() => setADesactiver(s)}>
                              Désactiver
                            </button>
                          ) : (
                            <button type="button" className="btn succes petit" disabled={enCours} onClick={() => changerStatut(s, true)}>
                              Activer
                            </button>
                          )}
                        </div>
                      </td>
                    </tr>
                  );
                })}
              </tbody>
            </table>
          </div>
        )}
      </div>

      {aDesactiver && (
        <Modal
          titre={`Désactiver « ${aDesactiver.labelAffiche || aDesactiver.typeService} » ?`}
          onClose={() => setADesactiver(null)}
          pied={
            <>
              <button type="button" className="btn secondaire" onClick={() => setADesactiver(null)}>
                Annuler
              </button>
              <button type="button" className="btn danger" disabled={enCours} onClick={() => changerStatut(aDesactiver, false)}>
                {enCours ? 'Désactivation…' : 'Désactiver'}
              </button>
            </>
          }
        >
          <p>
            Le service ne sera plus proposé à l'inscription des prestataires ni aux clients. Les commandes déjà créées ne sont pas
            touchées. Vous pourrez le réactiver à tout moment.
          </p>
        </Modal>
      )}
    </div>
  );
}