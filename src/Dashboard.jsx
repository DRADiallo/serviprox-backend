import { useMemo } from 'react';
import { Link } from 'react-router-dom';
import { api } from './api.js';
import { Alerte, Chargement, Vide, montantFr, useCharge } from './ui.jsx';
import { TableauCommandes } from './Commandes.jsx';
import {
  compterParService,
  compterParStatut,
  libelleService,
  libellesServices,
  lireDashboard,
  recentes,
  serviceParPrestataire,
} from './adminModel.js';

function nombreFr(valeur) {
  return Number(valeur).toLocaleString('fr-FR');
}

function Kpi({ valeur, label, aide, to, ton }) {
  const corps = (
    <>
      <div className="kpi-valeur">{valeur}</div>
      <div className="kpi-label">{label}</div>
      {aide && <div className="kpi-aide">{aide}</div>}
    </>
  );
  const classe = 'kpi' + (ton ? ' ' + ton : '');
  return to ? (
    <Link to={to} className={classe + ' cliquable'}>
      {corps}
    </Link>
  ) : (
    <div className={classe}>{corps}</div>
  );
}

/** Barres horizontales en CSS : { cle, label, valeur, texte?, type? } par ligne. */
function Barres({ lignes, large = false }) {
  const max = Math.max(1, ...lignes.map((l) => l.valeur));
  return (
    <div>
      {lignes.map((l) => (
        <div className={'barre-ligne' + (large ? ' large' : '')} key={l.cle}>
          <span className="barre-label" title={l.label}>
            {l.label}
          </span>
          <div className="barre-piste" role="presentation">
            <div className={'barre-remplie ' + (l.type || '')} style={{ width: `${(l.valeur / max) * 100}%` }} />
          </div>
          <span className="barre-valeur">{l.texte ?? l.valeur}</span>
        </div>
      ))}
    </div>
  );
}

function Carte({ titre, aide, children }) {
  return (
    <section className="carte">
      <h2 className="carte-titre">{titre}</h2>
      {aide && <p className="secondaire-texte carte-aide">{aide}</p>}
      {children}
    </section>
  );
}

export default function Dashboard() {
  const dash = useCharge(() => api.dashboard(), []);
  const commandes = useCharge(() => api.commandes(), []);
  const prestataires = useCharge(() => api.prestataires(), []);
  const services = useCharge(() => api.services(), []);

  const d = useMemo(() => (dash.data ? lireDashboard(dash.data) : null), [dash.data]);
  const toutes = useMemo(() => (Array.isArray(commandes.data) ? commandes.data : []), [commandes.data]);
  const carte = useMemo(() => serviceParPrestataire(prestataires.data), [prestataires.data]);
  const libelles = useMemo(() => libellesServices(services.data), [services.data]);
  const parStatut = useMemo(() => compterParStatut(toutes), [toutes]);
  const parService = useMemo(() => compterParService(toutes, carte), [toutes, carte]);
  const dernieres = useMemo(() => recentes(toutes, 5), [toutes]);
  const montantCloture = parService.reduce((somme, g) => somme + g.montant, 0);

  const listeServices = Array.isArray(services.data) ? services.data : [];
  const servicesActifs = listeServices.filter((s) => s && s.actif).length;

  const actualiser = () => {
    dash.recharger();
    commandes.recharger();
    prestataires.recharger();
    services.recharger();
  };

  // Ce qui demande une action de l'administrateur
  const taches = [];
  if (d && d.enAttente > 0) {
    taches.push({
      cle: 'prestataires',
      texte: `${d.enAttente} prestataire${d.enAttente > 1 ? 's' : ''} en attente de validation`,
      to: '/prestataires',
      action: 'Valider',
    });
  }
  if (d && d.litiges > 0) {
    taches.push({
      cle: 'litiges',
      texte: `${d.litiges} litige${d.litiges > 1 ? 's' : ''} en cours`,
      to: '/litiges',
      action: 'Voir',
    });
  }

  return (
    <div className="page">
      <div className="page-entete">
        <div>
          <h1>Tableau de bord</h1>
          <p>Vue d'ensemble de la plateforme ServiProx : tous les services, un seul tableau.</p>
        </div>
        <div className="actions">
          <button type="button" className="btn secondaire" onClick={actualiser}>
            Actualiser
          </button>
        </div>
      </div>

      {dash.erreur && <Alerte type="erreur">{dash.erreur.message}</Alerte>}
      {dash.chargement && !d && <Chargement />}

      {d && (
        <>
          <div className="grille-kpi">
            <Kpi valeur={nombreFr(d.clients)} label="Clients inscrits" />
            <Kpi
              valeur={nombreFr(d.prestataires)}
              label="Prestataires"
              aide={`${nombreFr(d.actifs)} actif${d.actifs > 1 ? 's' : ''} · ${nombreFr(d.enAttente)} en attente`}
              to="/prestataires"
            />
            <Kpi
              valeur={services.data ? nombreFr(servicesActifs) : '—'}
              label="Services actifs"
              aide={services.data ? `sur ${nombreFr(listeServices.length)} configuré${listeServices.length > 1 ? 's' : ''}` : 'indisponible'}
              to="/services"
            />
            <Kpi
              valeur={nombreFr(d.commandes)}
              label="Commandes"
              aide={`${nombreFr(d.cloturees)} clôturée${d.cloturees > 1 ? 's' : ''}`}
              to="/commandes"
            />
            <Kpi
              valeur={`${d.tauxCompletion.toLocaleString('fr-FR')} %`}
              label="Taux de complétion"
              aide="commandes clôturées sur le total"
            />
            <Kpi
              valeur={nombreFr(d.litiges)}
              label="Litiges en cours"
              aide={`${d.tauxLitiges.toLocaleString('fr-FR')} % des commandes`}
              to="/litiges"
              ton={d.litiges > 0 ? 'rouge' : ''}
            />
            {commandes.data && (
              <Kpi valeur={montantFr(montantCloture)} label="Montant des commandes clôturées" ton="montant" />
            )}
          </div>

          <section className="carte a-traiter" aria-label="À traiter">
            <h2 className="carte-titre">À traiter</h2>
            {taches.length === 0 ? (
              <p className="secondaire-texte">Rien à traiter pour le moment : aucun prestataire en attente, aucun litige.</p>
            ) : (
              <ul className="liste-taches">
                {taches.map((t) => (
                  <li key={t.cle}>
                    <span>{t.texte}</span>
                    <Link to={t.to} className="btn secondaire petit">
                      {t.action}
                    </Link>
                  </li>
                ))}
              </ul>
            )}
          </section>
        </>
      )}

      <div className="colonnes">
        <Carte titre="Commandes par statut" aide="Le cycle de vie est le même pour tous les services.">
          {commandes.erreur && <Alerte type="erreur">{commandes.erreur.message}</Alerte>}
          {commandes.chargement && <Chargement />}
          {!commandes.chargement && !commandes.erreur && toutes.length === 0 && <Vide>Aucune commande pour le moment.</Vide>}
          {toutes.length > 0 && (
            <Barres
              lignes={parStatut.map((s) => ({ cle: s.statut, label: s.label, valeur: s.nombre, type: s.type }))}
            />
          )}
        </Carte>

        <Carte titre="Prestataires" aide="Seuls les prestataires actifs reçoivent des commandes.">
          {d ? (
            <Barres
              lignes={[
                { cle: 'actifs', label: 'Actifs', valeur: d.actifs, type: 'ok' },
                { cle: 'attente', label: 'En attente', valeur: d.enAttente, type: 'attente' },
                { cle: 'autres', label: 'Suspendus ou rejetés', valeur: d.autres, type: 'erreur' },
              ]}
            />
          ) : (
            !dash.erreur && <Chargement />
          )}
        </Carte>
      </div>

      <Carte
        titre="Commandes par service"
        aide="Nombre de commandes, puis montant des commandes clôturées. Un nouveau service apparaît ici dès sa première commande."
      >
        {prestataires.erreur && (
          <Alerte type="attention">
            La liste des prestataires n'a pas pu être chargée : le service de chaque commande est inconnu.
          </Alerte>
        )}
        {toutes.length > 0 && !prestataires.erreur && (
          <Barres
            large
            lignes={parService.map((g) => ({
              cle: g.service,
              label: libelleService(g.service, libelles),
              valeur: g.nombre,
              texte: `${g.nombre} · ${montantFr(g.montant)}`,
            }))}
          />
        )}
        {!commandes.chargement && !commandes.erreur && toutes.length === 0 && <Vide>Aucune commande pour le moment.</Vide>}
      </Carte>

      <Carte titre="Dernières commandes">
        {dernieres.length > 0 ? (
          <>
            <TableauCommandes commandes={dernieres} carte={carte} libelles={libelles} compact />
            <p className="lien-suite">
              <Link to="/commandes">Voir toutes les commandes →</Link>
            </p>
          </>
        ) : (
          !commandes.chargement && !commandes.erreur && <Vide>Aucune commande pour le moment.</Vide>
        )}
      </Carte>
    </div>
  );
}