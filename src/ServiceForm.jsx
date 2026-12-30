import { useEffect, useMemo, useState } from 'react';
import { Link, useParams, useSearchParams } from 'react-router-dom';
import { api } from './api.js';
import ChampsEditor from './ChampsEditor.jsx';
import {
  COULEURS_FICHE,
  COULEURS_MISSION,
  EXTRAITS_FICHES,
  EXTRAITS_MISSIONS,
  ICONES_FICHE,
  ICONES_MISSION,
  TYPES_CHAMP,
  TYPES_PREUVE,
  ajouterElement,
  cle,
  codeServiceDepuisLibelle,
  comparerAvecReponse,
  depuisService,
  isObj,
  joli,
  lireJson,
  modeleVide,
  verifier,
} from './serviceModel.js';
import { Alerte, Badge, Champ, Chargement, Interrupteur, ListeEditable, telechargerJson } from './ui.jsx';

const ONGLETS = [
  { id: 'identite', label: '1. Identité' },
  { id: 'parcours', label: '2. Parcours' },
  { id: 'formulaire', label: '3. Formulaire de commande' },
  { id: 'prestations', label: '4. Prestations' },
  { id: 'avance', label: '5. Agent et fiches (avancé)' },
  { id: 'verification', label: '6. Vérification' },
];

const memeEtape = (a, b) => cle(a) !== '' && cle(a) === cle(b);

function Chronologie({ etapes }) {
  return (
    <div className="chronologie">
      {etapes.map((e, i) => {
        const systeme = ['CREE', 'CONFIRMEE', 'CLOTUREE'].includes(e);
        const classe = e === 'ATTENTE_PAIEMENT' ? 'paiement' : systeme ? 'systeme' : 'metier';
        return (
          <span key={e + i} style={{ display: 'contents' }}>
            {i > 0 && <span className="fleche">→</span>}
            <span className={'etape-puce ' + classe}>{e}</span>
          </span>
        );
      })}
    </div>
  );
}

function AideCles() {
  const l = (valeurs) => valeurs.join(', ');
  return (
    <details className="carte aide-cles">
      <summary>Aide-mémoire : les clés JSON que le serveur comprend</summary>
      <h3>Mission de l'agent</h3>
      <p>
        <code>code</code> (obligatoire), <code>libelle</code>, <code>icone</code> ({l(ICONES_MISSION)}), <code>couleur</code> (
        {l(COULEURS_MISSION)}), <code>consignes</code> (texte montré à l'agent), <code>etapeCommande</code> (l'étape du parcours à laquelle
        la mission se rattache), <code>avantBilan</code> (true : la mission doit être terminée avant le bilan du prestataire, avec{' '}
        <code>modesDepot</code> : la liste des modes de dépôt concernés), <code>etapes</code> (au moins une).
      </p>
      <p>
        Étape d'une mission : <code>code</code> (obligatoire), <code>libelle</code>, <code>cible</code> (CLIENT ou PRESTATAIRE : où va l'agent),{' '}
        <code>arrivee</code> (true : étape « je suis arrivé »), <code>preuve</code> ({l(TYPES_PREUVE)}), <code>preuveObligatoire</code>,{' '}
        <code>chrono</code> (la durée jusqu'à l'étape suivante est mesurée), <code>notifie</code> (CLIENT ou PRESTATAIRE : qui est prévenu),{' '}
        <code>message</code>.
      </p>
      <h3>Fiche</h3>
      <p>
        <code>code</code> (obligatoire), <code>etape</code> (une étape du parcours, ou une liste d'étapes), <code>acteur</code> (CLIENT,
        PRESTATAIRE ou AGENT : qui remplit la fiche), <code>titre</code>, <code>description</code>, <code>icone</code> ({l(ICONES_FICHE)}),{' '}
        <code>couleur</code> ({l(COULEURS_FICHE)}), <code>visiblePar</code> (liste d'acteurs), <code>bloquante</code> (true : à remplir avant
        de continuer), <code>notifie</code>, <code>message</code>, <code>preuve</code>, <code>preuveObligatoire</code>, <code>agenda</code> (
        <code>date</code>, <code>heure</code>, <code>duree</code> : codes de champs de la fiche), <code>champs</code> (au moins un).
      </p>
      <p>
        Champ d'une fiche : <code>code</code> (une lettre, puis lettres, chiffres ou _), <code>label</code>, <code>type</code> (
        {l(TYPES_CHAMP.map((t) => t.valeur))}), <code>requis</code>, <code>valeurs</code> (les choix d'une liste), <code>adresseSi</code> (les
        choix qui font demander une adresse), <code>unite</code>, <code>min</code>, <code>max</code>, <code>entier</code>, <code>lignes</code> (1
        à 6), <code>aide</code>, <code>futur</code> (date à venir seulement), <code>pas</code> (minutes d'une durée), <code>copieDe</code> (
        FICHE.champ : reprend une réponse déjà donnée).
      </p>
    </details>
  );
}

function BlocJson({ titre, aide, valeur, onChange, extraits, etapes, nom, cleListe, rows = 14 }) {
  const [message, setMessage] = useState(null);

  const ajouter = (extrait) => {
    const suite = ajouterElement(valeur, cleListe, extrait.fabrique(etapes));
    if (suite == null) {
      setMessage('Le texte actuel n\'est pas un JSON valide : corrigez-le (ou videz-le) avant d\'ajouter un modèle.');
      return;
    }
    setMessage(null);
    onChange(suite);
  };

  const formater = () => {
    const r = lireJson(valeur);
    if (!r.ok) {
      setMessage('JSON illisible : ' + r.erreur);
      return;
    }
    setMessage(null);
    if (r.valeur != null) onChange(joli(r.valeur));
  };

  return (
    <div className="carte">
      <h2>{titre}</h2>
      <p className="aide">{aide}</p>
      {extraits && (
        <div className="actions" style={{ marginBottom: 8 }}>
          <small>Ajouter un modèle :</small>
          {extraits.map((x) => (
            <button key={x.id} type="button" className="btn secondaire petit" onClick={() => ajouter(x)}>
              {x.label}
            </button>
          ))}
          <button type="button" className="btn fantome petit" onClick={formater}>
            Mettre en forme
          </button>
        </div>
      )}
      {message && <Alerte type="attention">{message}</Alerte>}
      <textarea
        className="mono"
        aria-label={nom}
        value={valeur}
        rows={rows}
        spellCheck={false}
        placeholder="(vide : rien de configuré)"
        onChange={(e) => onChange(e.target.value)}
      />
    </div>
  );
}

export default function ServiceForm() {
  const { id } = useParams();
  const [params] = useSearchParams();
  const modeleId = params.get('modele');
  const edition = !!id;

  const [m, setM] = useState(null);
  const [erreurChargement, setErreurChargement] = useState(null);
  const [codesExistants, setCodesExistants] = useState([]);
  const [onglet, setOnglet] = useState('identite');
  const [envoi, setEnvoi] = useState(false);
  const [erreurEnvoi, setErreurEnvoi] = useState(null);
  const [succes, setSucces] = useState(null);
  const [infoImport, setInfoImport] = useState(null);

  useEffect(() => {
    let actif = true;
    setM(null);
    setErreurChargement(null);
    setSucces(null);
    setErreurEnvoi(null);
    setOnglet('identite');
    (async () => {
      try {
        const liste = await api.services();
        if (!actif) return;
        setCodesExistants(liste.map((s) => s.typeService));
        if (edition) {
          const s = await api.service(id);
          if (actif) setM(depuisService(s));
        } else if (modeleId) {
          const s = liste.find((x) => String(x.id) === String(modeleId)) || (await api.service(modeleId));
          if (actif) setM(depuisService(s, { copie: true }));
        } else if (actif) {
          setM(modeleVide());
        }
      } catch (e) {
        if (actif) setErreurChargement(e);
      }
    })();
    return () => {
      actif = false;
    };
  }, [id, modeleId, edition]);

  const verif = useMemo(() => (m ? verifier(m, { edition, codesExistants }) : null), [m, edition, codesExistants]);

  if (erreurChargement) {
    return (
      <div className="page">
        <Alerte type="erreur">{erreurChargement.message}</Alerte>
        <Link to="/services">Retour aux services</Link>
      </div>
    );
  }
  if (!m || !verif) {
    return (
      <div className="page">
        <Chargement />
      </div>
    );
  }

  const maj = (patch) => setM((prev) => ({ ...prev, ...patch }));

  const changerNom = (labelAffiche) => {
    if (!edition && !m.codeModifie) maj({ labelAffiche, typeService: codeServiceDepuisLibelle(labelAffiche) });
    else maj({ labelAffiche });
  };

  const enregistrer = async () => {
    if (verif.erreurs.length) {
      setOnglet('verification');
      return;
    }
    setEnvoi(true);
    setErreurEnvoi(null);
    try {
      const payload = verif.payload;
      const rep = edition ? await api.modifierService(m.id, payload) : await api.creerService(payload);
      setSucces({ rep, ecarts: comparerAvecReponse(payload, rep), creation: !edition });
      if (edition) setM(depuisService(rep));
    } catch (e) {
      setErreurEnvoi(e);
      setOnglet('verification');
    } finally {
      setEnvoi(false);
    }
  };

  const importer = async (evenement) => {
    const fichier = evenement.target.files && evenement.target.files[0];
    evenement.target.value = '';
    if (!fichier) return;
    try {
      const objet = JSON.parse(await fichier.text());
      if (!isObj(objet)) throw new Error('le fichier doit contenir un objet JSON { ... }');
      const importe = depuisService(objet);
      if (edition) {
        importe.id = m.id;
        importe.typeService = m.typeService;
        importe.codeModifie = true;
        importe.actif = m.actif;
      } else {
        importe.id = null;
        importe.codeModifie = !!importe.typeService;
      }
      setM(importe);
      setSucces(null);
      setInfoImport({ type: 'info', texte: `Fichier « ${fichier.name} » chargé. Relisez les onglets, puis vérifiez.` });
    } catch (e) {
      setInfoImport({ type: 'erreur', texte: `Import impossible : ${e.message}` });
    }
  };

  const nbErreurs = (o) => verif.erreurs.filter((x) => x.onglet === o).length;
  const nbAvert = (o) => verif.avertissements.filter((x) => x.onglet === o).length;
  const { apercu } = verif;

  // Après la création : on n'affiche plus que le résultat (pas de double envoi possible).
  if (succes && succes.creation) {
    return (
      <div className="page">
        <div className="page-entete">
          <div>
            <h1>Service créé</h1>
          </div>
        </div>
        <Alerte type="ok" titre={`« ${succes.rep.labelAffiche || succes.rep.typeService} » est créé et actif.`}>
          Il apparaît dès maintenant dans l'application, à l'inscription d'un prestataire. Ensuite : un prestataire s'inscrit et choisit
          ce service, vous le validez dans « Prestataires », il configure ses prix, puis un client peut commander.
        </Alerte>
        {succes.ecarts.length > 0 && (
          <Alerte type="attention" titre="Le serveur n'a pas retenu tout ce qui a été envoyé :">
            {succes.ecarts.map((e) => e.label).join(', ')}.
          </Alerte>
        )}
        <div className="actions">
          <Link to="/services" className="btn primaire">
            Retour à la liste
          </Link>
          <Link to={`/services/${succes.rep.id}`} className="btn secondaire">
            Modifier ce service
          </Link>
          <button
            type="button"
            className="btn secondaire"
            onClick={() => {
              setM(modeleVide());
              setSucces(null);
              setOnglet('identite');
              setCodesExistants((c) => [...c, succes.rep.typeService]);
            }}
          >
            Créer un autre service
          </button>
        </div>
      </div>
    );
  }

  return (
    <div className="page">
      <div className="page-entete">
        <div>
          <h1>{edition ? `Modifier : ${m.labelAffiche || m.typeService}` : 'Nouveau service'}</h1>
          <p>
            {edition
              ? 'Les changements s\'appliquent aux nouvelles commandes ; les commandes en cours gardent le parcours de leur création.'
              : 'Décrivez le service : le serveur le publie tel quel, sans une ligne de code.'}
          </p>
        </div>
        <div className="actions">
          <Link to="/services" className="btn fantome">
            ← Services
          </Link>
          <label className="btn secondaire">
            Importer un fichier JSON
            <input type="file" accept=".json,application/json" hidden onChange={importer} />
          </label>
          <button
            type="button"
            className="btn secondaire"
            onClick={() => telechargerJson(`service_${m.typeService || 'nouveau'}.json`, verif.payload)}
          >
            Exporter
          </button>
          <button type="button" className="btn primaire" disabled={envoi} onClick={enregistrer}>
            {envoi ? 'Enregistrement…' : edition ? 'Enregistrer les modifications' : 'Créer le service'}
          </button>
        </div>
      </div>

      {infoImport && (
        <Alerte type={infoImport.type} onFermer={() => setInfoImport(null)}>
          {infoImport.texte}
        </Alerte>
      )}
      {succes && !succes.creation && (
        <Alerte type={succes.ecarts.length ? 'attention' : 'ok'} onFermer={() => setSucces(null)}>
          Modifications enregistrées.
          {succes.ecarts.length > 0 && (
            <> Le serveur n'a pas retenu : {succes.ecarts.map((e) => e.label).join(', ')} (le formulaire affiche maintenant ce qu'il a gardé).</>
          )}
        </Alerte>
      )}

      <div className="onglets" role="tablist">
        {ONGLETS.map((o) => (
          <button
            key={o.id}
            type="button"
            role="tab"
            aria-selected={onglet === o.id}
            className={'onglet' + (onglet === o.id ? ' actif' : '')}
            onClick={() => setOnglet(o.id)}
          >
            {o.label}
            {nbErreurs(o.id) > 0 && <span className="compteur"><Badge type="erreur">{nbErreurs(o.id)}</Badge></span>}
            {nbErreurs(o.id) === 0 && nbAvert(o.id) > 0 && <span className="compteur"><Badge type="attente">{nbAvert(o.id)}</Badge></span>}
          </button>
        ))}
      </div>

      {onglet === 'identite' && (
        <div className="carte">
          <div className="grille-2">
            <Champ label="Nom affiché" obligatoire aide="Ce que voient le client et le prestataire (exemple : Plomberie).">
              <input type="text" value={m.labelAffiche} onChange={(e) => changerNom(e.target.value)} />
            </Champ>
            <Champ
              label="Code du service"
              obligatoire
              aide={
                edition
                  ? 'Le code ne peut plus être changé.'
                  : 'Identifiant technique unique : minuscules sans espace (exemple : plomberie). Il ne pourra plus être changé.'
              }
            >
              <input
                type="text"
                className="mono"
                value={m.typeService}
                disabled={edition}
                onChange={(e) => maj({ typeService: e.target.value.toLowerCase(), codeModifie: true })}
              />
            </Champ>
          </div>
          <h2>Options du service</h2>
          <Interrupteur
            label="Le service utilise un agent"
            aide="Un agent se déplace (collecte, livraison, intervention…). Ses missions se décrivent dans l'onglet 5."
            checked={m.avecAgent}
            onChange={(v) => maj({ avecAgent: v })}
          />
          <Interrupteur
            label="Devis obligatoire"
            aide="Le prestataire envoie un devis que le client accepte avant le début de la prestation."
            checked={m.exigeDevis}
            onChange={(v) => maj({ exigeDevis: v })}
          />
          <Interrupteur
            label="Preuves (photos) exigées"
            aide="Une photo est demandée aux moments clés de la prestation."
            checked={m.exigePreuve}
            onChange={(v) => maj({ exigePreuve: v })}
          />
          <Interrupteur
            label="Paiement en ligne accepté"
            aide="Wave, Orange Money… Sans cette option, le paiement se fait en espèces."
            checked={m.acceptePaiementEnLigne}
            onChange={(v) => maj({ acceptePaiementEnLigne: v })}
          />
        </div>
      )}

      {onglet === 'parcours' && (
        <>
          <div className="carte">
            <h2>Étapes du service</h2>
            <p className="aide">
              Les étapes que traverse une commande, dans l'ordre (exemple : diagnostic, intervention, validation). Un mot court en
              minuscules, sans espace. Si une étape contient le mot LIVRAISON, le paiement est demandé juste avant elle ; sinon il est
              demandé à la fin.
            </p>
            <ListeEditable
              valeurs={m.etapes}
              onChange={(etapes) => maj({ etapes })}
              placeholder="exemple : diagnostic"
              ajouterLabel="Ajouter une étape"
            />
          </div>
          <div className="carte">
            <h2>Parcours complet d'une commande</h2>
            <p className="aide">Le système ajoute lui-même le début (CREE, CONFIRMEE), le paiement et la clôture.</p>
            <Chronologie etapes={apercu.etapesEffectives} />
          </div>
        </>
      )}

      {onglet === 'formulaire' && (
        <div className="carte">
          <h2>Formulaire de commande</h2>
          <p className="aide">Les informations que le client remplit quand il commande ce service.</p>
          <Interrupteur
            label="Montrer ce formulaire au client quand il commande"
            aide="Crée la fiche « DEMANDE » : l'application affiche ces champs avant l'envoi de la commande."
            checked={m.formulaireClient}
            onChange={(v) => maj({ formulaireClient: v })}
          />
          {m.formulaireClient && (
            <div className="grille-2">
              <Champ label="Titre de la fiche">
                <input type="text" value={m.demandeTitre} onChange={(e) => maj({ demandeTitre: e.target.value })} />
              </Champ>
              <Champ label="Phrase d'explication (facultative)">
                <input type="text" value={m.demandeDescription} onChange={(e) => maj({ demandeDescription: e.target.value })} />
              </Champ>
            </div>
          )}
          <ChampsEditor champs={m.champs} onChange={(champs) => maj({ champs })} />
        </div>
      )}

      {onglet === 'prestations' && (
        <div className="carte">
          <h2>Catégories de prestations</h2>
          <p className="aide">
            Un nom par ligne. Le prestataire part de cette liste quand il configure son service et fixe ses prix (exemple pour un
            plombier : Fuite d'eau, Chauffe-eau, Canalisation bouchée).
          </p>
          <textarea
            rows={10}
            aria-label="Catégories de prestations"
            value={m.prestationsTexte}
            onChange={(e) => maj({ prestationsTexte: e.target.value })}
            placeholder={'Prestation 1\nPrestation 2'}
          />
        </div>
      )}

      {onglet === 'avance' && (
        <>
          <Alerte type="info">
            Cet onglet décrit ce qui est propre à un service : les gestes de l'agent et les fiches remplies pendant le parcours. Ces
            textes sont en JSON. Le serveur ignore en silence ce qu'il ne comprend pas : l'onglet « Vérification » vous dit ce qu'il
            garderait.
          </Alerte>
          <AideCles />
          <BlocJson
            titre="Missions de l'agent"
            aide="Ce que fait l'agent sur le terrain : je pars, je suis arrivé, photo, terminé… Laisser vide si le service n'utilise pas d'agent."
            nom="Missions de l'agent"
            cleListe="missions"
            valeur={m.missionsTexte}
            onChange={(missionsTexte) => maj({ missionsTexte })}
            extraits={EXTRAITS_MISSIONS}
            etapes={m.etapes}
          />
          <BlocJson
            titre="Autres fiches"
            aide="Des formulaires remplis à une étape du parcours (constat, compte rendu, validation par le client…). La fiche de demande se règle dans l'onglet 3."
            nom="Autres fiches"
            cleListe="fiches"
            valeur={m.fichesTexte}
            onChange={(fichesTexte) => maj({ fichesTexte })}
            extraits={EXTRAITS_FICHES}
            etapes={m.etapes}
          />
          <BlocJson
            titre="Constat de quantité (rare)"
            aide="Seulement pour un service qui compte des quantités (kilos, pièces…). Laisser vide sinon."
            nom="Constat de quantité"
            valeur={m.constatTexte}
            onChange={(constatTexte) => maj({ constatTexte })}
            rows={8}
          />
        </>
      )}

      {onglet === 'verification' && (
        <>
          {erreurEnvoi && (
            <Alerte type="erreur" titre="Le serveur a refusé l'enregistrement">
              {erreurEnvoi.message}
              {erreurEnvoi.status >= 500 && !edition && (
                <> Cause fréquente : un service avec ce code existe déjà. Le serveur ne détaille pas la raison de son refus.</>
              )}
            </Alerte>
          )}
          {verif.erreurs.length === 0 ? (
            <Alerte type="ok" titre="Aucune erreur : le service peut être enregistré.">
              {verif.avertissements.length > 0 ? `${verif.avertissements.length} point(s) à relire ci-dessous.` : 'Rien à signaler.'}
            </Alerte>
          ) : (
            <Alerte type="erreur" titre={`${verif.erreurs.length} erreur(s) à corriger avant d'enregistrer`} />
          )}
          {verif.erreurs.length > 0 && (
            <div className="carte">
              <h2>Erreurs</h2>
              <ul className="liste-messages erreur">
                {verif.erreurs.map((e, i) => (
                  <li key={i}>
                    <button type="button" className="btn fantome petit" onClick={() => setOnglet(e.onglet)}>
                      {ONGLETS.find((o) => o.id === e.onglet)?.label || e.onglet}
                    </button>{' '}
                    {e.message}
                  </li>
                ))}
              </ul>
            </div>
          )}
          {verif.avertissements.length > 0 && (
            <div className="carte">
              <h2>À relire</h2>
              <ul className="liste-messages attention">
                {verif.avertissements.map((a, i) => (
                  <li key={i}>{a.message}</li>
                ))}
              </ul>
            </div>
          )}
          {verif.infos.length > 0 && (
            <div className="carte">
              <h2>Pour information</h2>
              <ul className="liste-messages">
                {verif.infos.map((a, i) => (
                  <li key={i}>{a.message}</li>
                ))}
              </ul>
            </div>
          )}

          <div className="carte">
            <h2>Ce que verra l'application</h2>
            {apercu.etapesEffectives.map((e) => {
              const fiches = apercu.fiches.filter((f) => f.rattachee && memeEtape(f.rattachee, e));
              const missions = apercu.missions.filter((x) => x.rattachee && memeEtape(x.rattachee, e));
              return (
                <div className="etape-detail" key={e}>
                  <span className={'etape-puce ' + (e === 'ATTENTE_PAIEMENT' ? 'paiement' : ['CREE', 'CONFIRMEE', 'CLOTUREE'].includes(e) ? 'systeme' : 'metier')}>
                    {e}
                  </span>
                  {(fiches.length > 0 || missions.length > 0) && (
                    <ul>
                      {fiches.map((f) => (
                        <li key={f.code}>
                          Fiche « {f.titre} » remplie par {f.acteur.toLowerCase()}, {f.champs.length} champ(s)
                          {f.bloquante ? ', à remplir avant de continuer' : ''}
                        </li>
                      ))}
                      {missions.map((x) => (
                        <li key={x.code}>
                          Mission « {x.libelle} » de l'agent, {x.etapes.length} geste(s)
                        </li>
                      ))}
                    </ul>
                  )}
                </div>
              );
            })}
            {apercu.fiches.some((f) => !f.rattachee) && (
              <p className="aide">Des fiches ne sont rattachées à aucune étape : voir « À relire ».</p>
            )}
          </div>

          <div className="carte">
            <details>
              <summary>Corps envoyé au serveur (JSON)</summary>
              <pre className="json">{JSON.stringify(verif.payload, null, 2)}</pre>
            </details>
          </div>

          <div className="actions">
            <button type="button" className="btn primaire" disabled={envoi} onClick={enregistrer}>
              {envoi ? 'Enregistrement…' : edition ? 'Enregistrer les modifications' : 'Créer le service'}
            </button>
          </div>
        </>
      )}
    </div>
  );
}