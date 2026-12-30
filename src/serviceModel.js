// Modèle du formulaire « service » (Couche 2 du mémoire).
//
// Ce fichier fait trois choses, sans aucun nom de service écrit en dur :
//   1. lire un service renvoyé par l'API et en faire le modèle que le formulaire modifie ;
//   2. fabriquer le corps à envoyer au serveur (les colonnes JSON y sont des TEXTES JSON) ;
//   3. contrôler le modèle avec les MÊMES règles de lecture que le serveur (FichesConfig et
//      MissionConfig), qui ignorent en silence tout ce qu'ils ne comprennent pas.

// ── Constantes ───────────────────────────────────────────────────────────

export const TYPES_CHAMP = [
  { valeur: 'TEXT', label: 'Texte' },
  { valeur: 'NUMBER', label: 'Nombre' },
  { valeur: 'LIST', label: 'Liste de choix' },
  { valeur: 'BOOL', label: 'Oui / Non' },
  { valeur: 'DATE', label: 'Date' },
  { valeur: 'TIME', label: 'Heure' },
  { valeur: 'DUREE', label: 'Durée' },
  { valeur: 'NOTE', label: 'Note (étoiles)' },
];

const ALIAS_TYPE = {
  TEXT: 'TEXT',
  NUMBER: 'NUMBER',
  NOMBRE: 'NUMBER',
  NUMERIC: 'NUMBER',
  LIST: 'LIST',
  LISTE: 'LIST',
  CHOIX: 'LIST',
  BOOL: 'BOOL',
  BOOLEAN: 'BOOL',
  BOOLEEN: 'BOOL',
  DATE: 'DATE',
  TIME: 'TIME',
  HEURE: 'TIME',
  DUREE: 'DUREE',
  DURATION: 'DUREE',
  NOTE: 'NOTE',
  RATING: 'NOTE',
};

export const ACTEURS = ['CLIENT', 'PRESTATAIRE', 'AGENT'];
export const TYPES_PREUVE = [
  'PHOTO',
  'VIDEO',
  'SIGNATURE',
  'AVANT_INTERVENTION',
  'APRES_INTERVENTION',
  'COLLECTE_CLIENT',
  'RECEPTION_PRESTATAIRE',
  'LIVRAISON_CLIENT',
  'PREUVE_PAIEMENT',
];
export const ETAPES_RESERVEES = ['CREE', 'CONFIRMEE', 'EN_COURS', 'ATTENTE_PAIEMENT', 'CLOTUREE', 'ANNULEE', 'LITIGE'];

// Clés d'apparence que l'application mobile sait dessiner (fiche_style.dart et mission_style.dart).
export const ICONES_FICHE = ['demande', 'diagnostic', 'outil', 'reception', 'rdv', 'soin', 'validation'];
export const COULEURS_FICHE = ['bleu', 'ambre', 'vert', 'violet', 'rouge'];
export const ICONES_MISSION = ['domicile', 'livraison', 'outil', 'soin', 'atelier'];
export const COULEURS_MISSION = ['vert', 'bleu', 'violet', 'ambre', 'rouge'];

// Limites du serveur.
const MAX_FICHES = 20;
const MAX_CHAMPS = 25;
const MAX_VALEURS = 40;
const MAX_ETAPES_PAR_FICHE = 6;
const MAX_CODE = 40;
const MAX_LIBELLE = 80;
const MAX_TEXTE = 300;
const LONGUEUR_VALEUR = 80;
const MAX_MISSIONS = 12;
const MAX_ETAPES_MISSION = 12;
const MAX_CODE_MISSION = 50;
const MAX_LIBELLE_MISSION = 100;
const MAX_TEXTE_MISSION = 400;
const MAX_MODES_DEPOT = 10;

const CODE_CHAMP = /^[A-Za-z][A-Za-z0-9_]{0,39}$/;
const CLE_VALIDE = /^[a-z0-9_]{1,30}$/;
const CODE_SERVICE = /^[a-z][a-z0-9_]{1,29}$/;

// ── Petits outils ────────────────────────────────────────────────────────

export const isObj = (v) => v !== null && typeof v === 'object' && !Array.isArray(v);

/**
 * Comme String.trim() de Java : retire seulement les caractères de code 32 ou moins (espace, tabulation,
 * retour à la ligne, caractères de contrôle). L'espace insécable n'est PAS retiré, contrairement à JavaScript.
 */
const trim = (s) => s.replace(/^[\u0000-\u0020]+/, '').replace(/[\u0000-\u0020]+$/, '');

/** Comme le serveur : le texte d'une valeur simple ; vide pour un objet, une liste ou une valeur absente. */
const texte = (v) => (v == null || typeof v === 'object' ? '' : trim(String(v)));

const tronque = (t, max) => (t.length > max ? trim(t.slice(0, max)) : t);

/** Comme asBoolean(false) de Jackson : vrai, « true » (sans autre casse), ou un entier non nul. */
const booleen = (v) => {
  if (typeof v === 'boolean') return v;
  if (typeof v === 'string') return trim(v) === 'true';
  if (typeof v === 'number') return Number.isInteger(v) && v !== 0;
  return false;
};

const INT_MAX = 2147483647;
const INT_MIN = -2147483648;
const DOUBLE_JAVA = /^[+-]?(?:NaN|Infinity|(?:\d+\.?\d*|\.\d+)(?:[eE][+-]?\d+)?[fFdD]?)$/;

/** (int) d de Java pour un nombre à virgule : NaN vaut 0, les extrêmes sont plafonnés. */
const entierDeDouble = (d) => {
  if (Number.isNaN(d)) return 0;
  if (d >= INT_MAX) return INT_MAX;
  if (d <= INT_MIN) return INT_MIN;
  return Math.trunc(d);
};

/** Comme NumberInput.parseAsInt de Jackson : « 12 », « +5 », « 1.5 » (donne 1), « 1e3 » (donne 1000). */
function parseEntierTexte(brut, defaut) {
  let s = trim(brut);
  if (s === '') return defaut;
  if (s[0] === '+') s = s.slice(1);
  if (/^-?\d+$/.test(s)) {
    const n = Number(s);
    return n >= INT_MIN && n <= INT_MAX ? n : defaut;
  }
  if (/^-?[0-9]*$/.test(s)) return defaut; // « » ou « - » : rien à lire
  if (!DOUBLE_JAVA.test(s)) return defaut;
  return entierDeDouble(Number(s.replace(/[fFdD]$/, '')));
}

/** Comme asInt(defaut) de Jackson : un booléen vaut 1 ou 0, un nombre est tronqué, un texte est lu comme ci-dessus. */
const entierOu = (v, defaut) => {
  if (typeof v === 'boolean') return v ? 1 : 0;
  if (typeof v === 'number') {
    if (Number.isInteger(v)) return Number(BigInt.asIntN(32, BigInt(v)));
    return entierDeDouble(v);
  }
  if (typeof v === 'string') return parseEntierTexte(v, defaut);
  return defaut;
};

const borne = (min, max, v) => Math.max(min, Math.min(max, v));

/** « Prise en charge » devient « PRISE_EN_CHARGE » : même règle que normaliserCode() du serveur. */
export function cle(brut, max = MAX_CODE) {
  if (brut == null) return '';
  let c = String(brut)
    .normalize('NFD')
    .replace(/\p{M}+/gu, '')
    .toUpperCase()
    .replace(/[^A-Z0-9]+/g, '_')
    .replace(/^_+|_+$/g, '');
  if (c.length > max) c = c.slice(0, max).replace(/_+$/, '');
  return c;
}

const joliCode = (code) => {
  const mots = code.toLowerCase().replace(/_/g, ' ').trim();
  return mots ? mots.charAt(0).toUpperCase() + mots.slice(1) : code;
};

export const typeCanonique = (brut) => ALIAS_TYPE[texte(brut).toUpperCase()] || 'TEXT';
const typeConnu = (brut) => Object.prototype.hasOwnProperty.call(ALIAS_TYPE, texte(brut).toUpperCase());

/** « Type de problème » devient « typeDeProbleme » (identifiant d'un champ). */
export function codeDepuisLibelle(libelle) {
  const mots = String(libelle || '')
    .normalize('NFD')
    .replace(/\p{M}+/gu, '')
    .split(/[^A-Za-z0-9]+/)
    .filter(Boolean);
  if (!mots.length) return '';
  let code = mots
    .map((m, i) => (i === 0 ? m.charAt(0).toLowerCase() + m.slice(1) : m.charAt(0).toUpperCase() + m.slice(1).toLowerCase()))
    .join('');
  if (!/^[A-Za-z]/.test(code)) code = 'champ' + code.charAt(0).toUpperCase() + code.slice(1);
  return code.slice(0, 40);
}

/** « Banque d'assurance » devient « banque_d_assurance » (code d'un service). */
export function codeServiceDepuisLibelle(libelle) {
  let c = String(libelle || '')
    .normalize('NFD')
    .replace(/\p{M}+/gu, '')
    .toLowerCase()
    .replace(/[^a-z0-9]+/g, '_')
    .replace(/^_+|_+$/g, '');
  if (c && !/^[a-z]/.test(c)) c = 's_' + c;
  return c.slice(0, 30).replace(/_+$/, '');
}

export const lignesVersListe = (t) =>
  String(t || '')
    .split('\n')
    .map((l) => l.trim())
    .filter(Boolean);

export const joli = (valeur) => JSON.stringify(valeur, null, 2);

/** Lit une valeur qui peut être un texte JSON ou déjà une valeur : { ok, valeur, erreur }. */
export function lireJson(valeur) {
  if (valeur == null) return { ok: true, valeur: null };
  if (typeof valeur !== 'string') return { ok: true, valeur };
  const t = valeur.trim();
  if (!t) return { ok: true, valeur: null };
  try {
    return { ok: true, valeur: JSON.parse(t) };
  } catch (e) {
    return { ok: false, valeur: null, erreur: e.message };
  }
}

let compteurUid = 0;
export const nouvelUid = () => 'u' + ++compteurUid;

/** Les étapes d'une commande, comme CommandeService les construit au moment de la commande. */
export function etapesEffectives(etapes) {
  const metier = etapes.map((e) => String(e).trim()).filter(Boolean);
  const plein = ['CREE', 'CONFIRMEE'];
  let idxLivraison = -1;
  for (let i = 0; i < metier.length; i++) {
    if (metier[i].toUpperCase().includes('LIVRAISON')) {
      idxLivraison = i;
      break;
    }
  }
  if (idxLivraison > 0) {
    plein.push(...metier.slice(0, idxLivraison), 'ATTENTE_PAIEMENT', ...metier.slice(idxLivraison));
  } else {
    plein.push(...metier, 'ATTENTE_PAIEMENT');
  }
  plein.push('CLOTUREE');
  return plein;
}

/** L'étape de la commande à laquelle se rattache une fiche (première étape citée que la commande possède). */
export function etapeDans(etapesDeLaFiche, etapesDeLaCommande) {
  for (const voulue of etapesDeLaFiche) {
    const k = cle(voulue);
    for (const possedee of etapesDeLaCommande) {
      if (k && k === cle(possedee)) return String(possedee).trim();
    }
  }
  return null;
}

// ── Lignes du formulaire de commande ─────────────────────────────────────

export function champVide() {
  return {
    uid: nouvelUid(),
    code: '',
    codeAuto: true,
    label: '',
    type: 'TEXT',
    requis: false,
    valeursTexte: '',
    adresseSi: [],
    aide: '',
    lignes: 1,
    extra: {},
  };
}

/** Une ligne d'édition à partir d'un champ JSON. Ce que le formulaire ne montre pas est gardé dans « extra ». */
export function champDepuisJson(c) {
  const { code, label, type, requis, valeurs, adresseSi, aide, lignes, ...extra } = c;
  return {
    uid: nouvelUid(),
    code: code == null ? '' : String(code),
    codeAuto: false,
    label: label == null ? '' : String(label),
    type: typeCanonique(type),
    requis: booleen(requis),
    valeursTexte: Array.isArray(valeurs) ? valeurs.map((v) => String(v)).join('\n') : '',
    adresseSi: Array.isArray(adresseSi) ? adresseSi.map((v) => String(v)) : [],
    aide: aide == null ? '' : String(aide),
    lignes: entierOu(lignes, 1),
    extra,
  };
}

/** Le champ tel qu'il est écrit dans une fiche. */
export function champVersJson(r) {
  const o = { code: r.code.trim(), label: r.label.trim(), type: r.type, requis: !!r.requis };
  if (r.type === 'LIST') {
    const valeurs = lignesVersListe(r.valeursTexte);
    o.valeurs = valeurs;
    const adresse = r.adresseSi.filter((v) => valeurs.includes(v));
    if (adresse.length) o.adresseSi = adresse;
  }
  if (r.aide.trim()) o.aide = r.aide.trim();
  if (r.type === 'TEXT' && r.lignes > 1) o.lignes = r.lignes;
  return { ...r.extra, ...o };
}

/** Le champ tel qu'il est écrit dans champsCommande (forme de base). */
export function champVersBase(r) {
  const o = { code: r.code.trim(), label: r.label.trim(), type: r.type };
  if (r.type === 'LIST') o.valeurs = lignesVersListe(r.valeursTexte);
  o.requis = !!r.requis;
  return o;
}

// ── Le modèle du formulaire ──────────────────────────────────────────────

export function modeleVide() {
  return {
    id: null,
    typeService: '',
    codeModifie: false,
    labelAffiche: '',
    avecAgent: false,
    exigeDevis: false,
    exigePreuve: true,
    acceptePaiementEnLigne: false,
    actif: true,
    etapes: [''],
    formulaireClient: true,
    demandeTitre: 'Votre demande',
    demandeDescription: 'Renseignez ces informations pour que le prestataire prépare sa prestation.',
    demandeBase: null,
    champs: [],
    prestationsTexte: '',
    prestationsExtras: {},
    missionsTexte: '',
    fichesTexte: '',
    constatTexte: '',
    origine: { missions: false, fiches: false, constat: false },
    alertesLecture: [],
  };
}

function tableauDe(valeur, nom, alertes) {
  const r = lireJson(valeur);
  if (!r.ok) {
    alertes.push(`« ${nom} » n'est pas un JSON lisible (${r.erreur}) : ignoré.`);
    return [];
  }
  return Array.isArray(r.valeur) ? r.valeur : [];
}

function listeEnveloppee(valeur, cleListe, nom, alertes) {
  const r = lireJson(valeur);
  if (!r.ok) {
    alertes.push(`« ${nom} » n'est pas un JSON lisible (${r.erreur}) : ignoré.`);
    return [];
  }
  if (Array.isArray(r.valeur)) return r.valeur;
  if (isObj(r.valeur) && Array.isArray(r.valeur[cleListe])) return r.valeur[cleListe];
  return [];
}

const estDemandeCreation = (f) => {
  if (!isObj(f) || cle(texte(f.code)) !== 'DEMANDE') return false;
  const noms = Array.isArray(f.etape) ? f.etape : [f.etape];
  return noms.some((n) => typeof n === 'string' && cle(n) === 'CREE');
};

/**
 * Lit un service (réponse de l'API, ou fichier JSON importé : les colonnes JSON peuvent être des
 * textes ou des valeurs) et en fait le modèle du formulaire. `copie` : on part de ce service pour
 * en créer un autre (pas d'identifiant, pas de code).
 */
export function depuisService(s, { copie = false } = {}) {
  const m = modeleVide();
  const alertes = [];
  m.id = copie ? null : (s.id ?? null);
  m.typeService = copie ? '' : String(s.typeService ?? '');
  m.codeModifie = !copie && !!m.typeService;
  const label = String(s.labelAffiche ?? s.typeService ?? '');
  m.labelAffiche = copie ? ('Copie de ' + label).trim() : String(s.labelAffiche ?? '');
  m.avecAgent = !!s.avecAgent;
  m.exigeDevis = !!s.exigeDevis;
  m.exigePreuve = s.exigePreuve == null ? true : !!s.exigePreuve;
  m.acceptePaiementEnLigne = !!s.acceptePaiementEnLigne;
  m.actif = s.actif == null ? true : !!s.actif;

  const etapes = tableauDe(s.etapes, 'etapes', alertes)
    .filter((e) => typeof e === 'string')
    .map((e) => e.trim())
    .filter(Boolean);
  m.etapes = etapes.length ? etapes : [''];

  // Prestations : { nom } ; ce que l'on ne montre pas (prix, etc.) est gardé pour ne rien perdre.
  const noms = [];
  const extras = {};
  for (const t of tableauDe(s.typesPrestation, 'typesPrestation', alertes)) {
    const nom = typeof t === 'string' ? t.trim() : isObj(t) && typeof t.nom === 'string' ? t.nom.trim() : '';
    if (!nom || noms.includes(nom)) continue;
    noms.push(nom);
    if (isObj(t)) {
      const { nom: _nom, ...reste } = t;
      if (Object.keys(reste).length) extras[nom] = reste;
    }
  }
  m.prestationsTexte = noms.join('\n');
  m.prestationsExtras = extras;

  // Fiches : la fiche DEMANDE de la commande est le formulaire du client ; les autres vont dans l'onglet avancé.
  const fiches = listeEnveloppee(s.fichesEtapes, 'fiches', 'fichesEtapes', alertes);
  const iDemande = fiches.findIndex(estDemandeCreation);
  let autres = fiches;
  if (iDemande >= 0) {
    const { champs, ...base } = fiches[iDemande];
    m.demandeBase = base;
    m.demandeTitre = base.titre != null ? String(base.titre) : m.demandeTitre;
    m.demandeDescription = base.description != null ? String(base.description) : '';
    m.formulaireClient = true;
    m.champs = (Array.isArray(champs) ? champs : []).filter(isObj).map(champDepuisJson);
    autres = fiches.filter((_, i) => i !== iDemande);
  } else {
    m.formulaireClient = false;
    m.champs = tableauDe(s.champsCommande, 'champsCommande', alertes).filter(isObj).map(champDepuisJson);
  }
  m.fichesTexte = autres.length ? joli({ fiches: autres }) : '';
  m.origine.fiches = fiches.length > 0;

  const missions = listeEnveloppee(s.missionsAgent, 'missions', 'missionsAgent', alertes);
  m.missionsTexte = missions.length ? joli({ missions }) : '';
  m.origine.missions = missions.length > 0;

  // Constat : texte libre (réservé aux services qui comptent des quantités).
  if (typeof s.constatQuantite === 'string' && s.constatQuantite.trim()) {
    const r = lireJson(s.constatQuantite);
    m.constatTexte = r.ok && r.valeur != null ? joli(r.valeur) : s.constatQuantite;
  } else if (isObj(s.constatQuantite)) {
    m.constatTexte = joli(s.constatQuantite);
  }
  m.origine.constat = !!m.constatTexte.trim();

  m.alertesLecture = alertes;
  return m;
}

// ── Corps à envoyer ──────────────────────────────────────────────────────

function compact(texteJson) {
  const r = lireJson(texteJson);
  return r.ok && r.valeur != null ? JSON.stringify(r.valeur) : String(texteJson).trim();
}

/** La liste des fiches « autres » saisie dans l'onglet avancé : { ok, liste, erreur }. */
export function fichesAutres(m) {
  const r = lireJson(m.fichesTexte);
  if (!r.ok) return { ok: false, liste: [], erreur: r.erreur };
  if (r.valeur == null) return { ok: true, liste: [] };
  if (Array.isArray(r.valeur)) return { ok: true, liste: r.valeur };
  if (isObj(r.valeur) && Array.isArray(r.valeur.fiches)) return { ok: true, liste: r.valeur.fiches };
  return { ok: false, liste: [], erreur: 'attendu : { "fiches": [ ... ] }' };
}

export function missionsSaisies(m) {
  const r = lireJson(m.missionsTexte);
  if (!r.ok) return { ok: false, liste: [], erreur: r.erreur };
  if (r.valeur == null) return { ok: true, liste: [] };
  if (Array.isArray(r.valeur)) return { ok: true, liste: r.valeur };
  if (isObj(r.valeur) && Array.isArray(r.valeur.missions)) return { ok: true, liste: r.valeur.missions };
  return { ok: false, liste: [], erreur: 'attendu : { "missions": [ ... ] }' };
}

/** La fiche DEMANDE fabriquée à partir du formulaire de commande. */
export function ficheDemande(m) {
  const base = m.demandeBase || {};
  const titre = m.demandeTitre.trim() || 'Votre demande';
  const description = m.demandeDescription.trim();
  const { code, etape, titre: _t, description: _d, icone, couleur, acteur, bloquante, champs: _c, ...reste } = base;
  const fiche = {
    code: code || 'DEMANDE',
    etape: etape || 'CREE',
    titre,
  };
  if (description) fiche.description = description;
  fiche.icone = icone || 'demande';
  fiche.couleur = couleur || 'bleu';
  fiche.acteur = acteur || 'CLIENT';
  fiche.bloquante = bloquante == null ? true : bloquante;
  Object.assign(fiche, reste);
  fiche.champs = m.champs.map(champVersJson);
  return fiche;
}

/** Le corps envoyé au serveur. En modification, un champ avancé vidé est remplacé par une liste vide. */
export function versPayload(m, { edition = false } = {}) {
  const etapes = m.etapes.map((e) => e.trim()).filter(Boolean);
  const prestations = lignesVersListe(m.prestationsTexte).map((nom) => ({ nom, ...(m.prestationsExtras[nom] || {}) }));
  const p = {
    typeService: m.typeService.trim(),
    labelAffiche: m.labelAffiche.trim(),
    avecAgent: !!m.avecAgent,
    etapes: JSON.stringify(etapes),
    champsCommande: JSON.stringify(m.champs.map(champVersBase)),
    typesPrestation: JSON.stringify(prestations),
    exigeDevis: !!m.exigeDevis,
    exigePreuve: !!m.exigePreuve,
    acceptePaiementEnLigne: !!m.acceptePaiementEnLigne,
  };

  const autres = fichesAutres(m);
  const fiches = [];
  if (m.formulaireClient && m.champs.length) fiches.push(ficheDemande(m));
  fiches.push(...(autres.ok ? autres.liste : []));
  if (!autres.ok && m.fichesTexte.trim()) {
    p.fichesEtapes = compact(m.fichesTexte);
  } else if (fiches.length) {
    p.fichesEtapes = JSON.stringify({ fiches });
  } else if (edition && m.origine.fiches) {
    p.fichesEtapes = '{"fiches":[]}';
  }

  const missions = missionsSaisies(m);
  if (!missions.ok && m.missionsTexte.trim()) {
    p.missionsAgent = compact(m.missionsTexte);
  } else if (missions.liste.length) {
    p.missionsAgent = JSON.stringify({ missions: missions.liste });
  } else if (edition && m.origine.missions) {
    p.missionsAgent = '{"missions":[]}';
  }

  if (m.constatTexte.trim()) p.constatQuantite = compact(m.constatTexte);
  return p;
}

const CLES_PAYLOAD = [
  'typeService',
  'labelAffiche',
  'avecAgent',
  'etapes',
  'champsCommande',
  'typesPrestation',
  'exigeDevis',
  'exigePreuve',
  'acceptePaiementEnLigne',
  'constatQuantite',
  'missionsAgent',
  'fichesEtapes',
];

/** Un service de la liste de l'API, réduit au corps qu'on peut renvoyer au serveur (export). */
export function payloadDepuisEntite(s) {
  const p = {};
  for (const k of CLES_PAYLOAD) {
    if (s[k] !== undefined && s[k] !== null && s[k] !== '') p[k] = s[k];
  }
  return p;
}

// ── Lecture des fiches comme le fait le serveur (FichesConfig) ───────────

function acteurDe(brut) {
  const c = cle(brut);
  return ACTEURS.includes(c) ? c : null;
}

const notifieDe = (brut) => {
  const c = cle(brut);
  return c === 'CLIENT' || c === 'PRESTATAIRE' ? c : null;
};

const preuveDe = (brut) => {
  const c = cle(brut, MAX_CODE_MISSION);
  return TYPES_PREUVE.includes(c) ? c : null;
};

const cleApparence = (brut) => {
  const v = texte(brut).toLowerCase();
  return CLE_VALIDE.test(v) ? v : null;
};

function copieDe(brut) {
  const point = brut.indexOf('.');
  if (point <= 0 || point === brut.length - 1) return null;
  const fiche = cle(brut.slice(0, point));
  const champ = trim(brut.slice(point + 1));
  return fiche && CODE_CHAMP.test(champ) ? fiche + '.' + champ : null;
}

function lireChamp(n) {
  const erreurs = [];
  const avert = [];
  if (!isObj(n)) return { champ: null, erreurs: ['ce n\'est pas un objet JSON : champ ignoré'], avert };
  const code = texte(n.code);
  if (!code) return { champ: null, erreurs: ['« code » absent : champ ignoré'], avert };
  if (!CODE_CHAMP.test(code)) {
    return {
      champ: null,
      erreurs: [`code « ${code} » invalide (une lettre puis des lettres, chiffres ou _, 40 caractères au plus) : champ ignoré`],
      avert,
    };
  }
  const typeBrut = texte(n.type);
  let type = typeCanonique(typeBrut);
  if (typeBrut && !typeConnu(typeBrut)) avert.push(`type « ${typeBrut} » inconnu : lu comme Texte`);

  const valeurs = [];
  if (Array.isArray(n.valeurs)) {
    for (const v of n.valeurs) {
      if (valeurs.length >= MAX_VALEURS) {
        avert.push(`plus de ${MAX_VALEURS} choix : la suite est ignorée`);
        break;
      }
      const brut = v == null || typeof v === 'object' ? '' : trim(String(v));
      const valeur = tronque(brut, LONGUEUR_VALEUR);
      if (valeur && !valeurs.some((x) => x.toLowerCase() === valeur.toLowerCase())) valeurs.push(valeur);
    }
  }
  if (type === 'LIST' && valeurs.length === 0) {
    avert.push('liste sans choix : lue comme un champ Texte');
    type = 'TEXT';
  }
  const adresseSi = [];
  if (type === 'LIST' && Array.isArray(n.adresseSi)) {
    for (const v of n.adresseSi) {
      const choisie = v == null || typeof v === 'object' ? '' : trim(String(v));
      let trouve = false;
      for (const valeur of valeurs) {
        if (valeur.toLowerCase() === choisie.toLowerCase()) {
          trouve = true;
          if (!adresseSi.includes(valeur)) adresseSi.push(valeur);
        }
      }
      if (!trouve) avert.push(`« adresseSi » cite « ${choisie} », qui n'est pas un des choix : ignoré`);
    }
  }
  let min = typeof n.min === 'number' ? n.min : null;
  let max = typeof n.max === 'number' ? n.max : null;
  if (min != null && max != null && min > max) {
    avert.push('« min » est plus grand que « max » : les deux bornes sont ignorées');
    min = null;
    max = null;
  }
  const lignes = type === 'TEXT' ? borne(1, 6, entierOu(n.lignes, 1)) : 1;
  const pas = borne(1, 240, entierOu(n.pas, 15));
  const copie = texte(n.copieDe);
  const copieLue = copie ? copieDe(copie) : null;
  if (copie && !copieLue) avert.push(`« copieDe » (« ${copie} ») mal formé, attendu FICHE.champ : ignoré`);
  const label = tronque(texte(n.label), MAX_LIBELLE);
  return {
    champ: {
      code,
      label: label || code,
      type,
      requis: booleen(n.requis),
      valeurs,
      unite: tronque(texte(n.unite), 20) || null,
      min,
      max,
      entier: type === 'NUMBER' && booleen(n.entier),
      lignes,
      aide: tronque(texte(n.aide), MAX_TEXTE) || null,
      adresseSi,
      futur: type === 'DATE' && booleen(n.futur),
      pas,
      copieDe: copieLue,
    },
    erreurs,
    avert,
  };
}

function lireEtapesFiche(v) {
  const noms = Array.isArray(v) ? v : [v];
  const etapes = [];
  const vues = new Set();
  for (const nom of noms) {
    if (etapes.length >= MAX_ETAPES_PAR_FICHE) break;
    if (typeof nom !== 'string') continue;
    const etape = tronque(trim(nom), MAX_CODE);
    const k = cle(etape);
    if (k && !vues.has(k)) {
      vues.add(k);
      etapes.push(etape);
    }
  }
  return etapes;
}

const champDeType = (champs, code, type) => champs.some((c) => c.code === code && c.type === type);

function lireFiche(n) {
  const erreurs = [];
  const avert = [];
  if (!isObj(n)) return { fiche: null, erreurs: ['ce n\'est pas un objet JSON : fiche ignorée'], avert };

  const code = cle(texte(n.code));
  const etapes = lireEtapesFiche(n.etape);
  const acteur = acteurDe(texte(n.acteur));
  if (!code) erreurs.push('« code » absent ou vide');
  if (!etapes.length) erreurs.push('« etape » absente (un nom d\'étape, ou une liste de noms)');
  if (!acteur) erreurs.push('« acteur » absent ou invalide (CLIENT, PRESTATAIRE ou AGENT)');
  if (erreurs.length) return { fiche: null, erreurs: erreurs.map((e) => e + ' : fiche ignorée'), avert };

  const champs = [];
  const vus = new Set();
  const liste = Array.isArray(n.champs) ? n.champs : [];
  for (let i = 0; i < liste.length; i++) {
    if (champs.length >= MAX_CHAMPS) {
      erreurs.push(`plus de ${MAX_CHAMPS} champs valides : les ${liste.length - i} derniers sont ignorés`);
      break;
    }
    const r = lireChamp(liste[i]);
    const nom = `champ n°${i + 1}` + (isObj(liste[i]) && texte(liste[i].code) ? ` « ${texte(liste[i].code)} »` : '');
    r.erreurs.forEach((e) => erreurs.push(`${nom} : ${e}`));
    r.avert.forEach((a) => avert.push(`${nom} : ${a}`));
    if (!r.champ) continue;
    if (vus.has(r.champ.code)) {
      erreurs.push(`${nom} : le code est déjà utilisé par un autre champ de la fiche : ignoré`);
      continue;
    }
    vus.add(r.champ.code);
    champs.push(r.champ);
  }
  if (!champs.length) {
    erreurs.push('aucun champ valide : une fiche sans champ est ignorée');
    return { fiche: null, erreurs, avert };
  }

  const visibles = [];
  if (Array.isArray(n.visiblePar)) {
    for (const r of n.visiblePar) {
      const role = typeof r === 'string' ? acteurDe(r) : null;
      if (role) {
        if (!visibles.includes(role)) visibles.push(role);
      } else {
        avert.push('« visiblePar » contient une valeur inconnue : ignorée');
      }
    }
  } else {
    visibles.push(...ACTEURS);
  }
  if (!visibles.includes(acteur)) visibles.push(acteur);

  const preuveBrute = texte(n.preuve);
  const preuve = preuveDe(preuveBrute);
  if (preuveBrute && !preuve) avert.push(`« preuve » (« ${preuveBrute} ») n'est pas un type de preuve connu : ignorée`);
  const notifieBrut = texte(n.notifie);
  const notifie = notifieDe(notifieBrut);
  if (notifieBrut && !notifie) avert.push('« notifie » doit valoir CLIENT ou PRESTATAIRE : ignoré');
  const icone = cleApparence(n.icone);
  const couleur = cleApparence(n.couleur);
  if (texte(n.icone) && !icone) avert.push('« icone » invalide (minuscules, chiffres, _) : ignorée');
  if (icone && !ICONES_FICHE.includes(icone)) avert.push(`« icone » « ${icone} » inconnue de l'application : icône par défaut`);
  if (texte(n.couleur) && !couleur) avert.push('« couleur » invalide : ignorée');
  if (couleur && !COULEURS_FICHE.includes(couleur)) avert.push(`« couleur » « ${couleur} » inconnue de l'application : couleur par défaut`);
  if (texte(n.titre).length > MAX_LIBELLE) avert.push(`titre plus long que ${MAX_LIBELLE} caractères : coupé`);
  if (texte(n.description).length > MAX_TEXTE) avert.push(`description plus longue que ${MAX_TEXTE} caractères : coupée`);
  if (texte(n.message).length > MAX_TEXTE) avert.push(`message plus long que ${MAX_TEXTE} caractères : coupé`);

  let agenda = null;
  if (isObj(n.agenda)) {
    const date = texte(n.agenda.date);
    const heure = texte(n.agenda.heure);
    const duree = texte(n.agenda.duree);
    if (champDeType(champs, date, 'DATE') && champDeType(champs, heure, 'TIME')) {
      agenda = { date, heure, duree: champDeType(champs, duree, 'DUREE') ? duree : null };
    } else {
      avert.push('« agenda » ignoré : « date » et « heure » doivent désigner un champ DATE et un champ TIME de cette fiche');
    }
  }

  return {
    fiche: {
      code,
      etapes,
      titre: tronque(texte(n.titre), MAX_LIBELLE) || joliCode(code),
      description: tronque(texte(n.description), MAX_TEXTE) || null,
      icone,
      couleur,
      acteur,
      visiblePar: visibles,
      bloquante: booleen(n.bloquante),
      notifie,
      message: tronque(texte(n.message), MAX_TEXTE) || null,
      preuve,
      preuveObligatoire: preuve != null && booleen(n.preuveObligatoire),
      agenda,
      champs,
    },
    erreurs,
    avert,
  };
}

/**
 * Lit une liste de fiches comme le serveur et dit ce qu'il garderait, ce qu'il ignorerait en silence
 * et ce qu'il changerait. `etapesCommande` : les étapes effectives du parcours.
 */
export function controlerFiches(liste, etapesCommande) {
  const erreurs = [];
  const avertissements = [];
  const fiches = [];
  const vus = new Set();
  for (let i = 0; i < liste.length; i++) {
    const n = liste[i];
    if (fiches.length >= MAX_FICHES) {
      erreurs.push(`Au-delà de ${MAX_FICHES} fiches valides, le serveur ignore les ${liste.length - i} suivantes.`);
      break;
    }
    const nom = `Fiche n°${i + 1}` + (isObj(n) && texte(n.code) ? ` « ${texte(n.code)} »` : '');
    const r = lireFiche(n);
    r.erreurs.forEach((e) => erreurs.push(`${nom} : ${e}.`));
    r.avert.forEach((a) => avertissements.push(`${nom} : ${a}.`));
    if (!r.fiche) continue;
    if (vus.has(r.fiche.code)) {
      erreurs.push(`${nom} : le code ${r.fiche.code} est déjà pris par une autre fiche : celle-ci est ignorée.`);
      continue;
    }
    vus.add(r.fiche.code);
    const rattachee = etapeDans(r.fiche.etapes, etapesCommande);
    if (!rattachee) {
      avertissements.push(
        `${nom} : l'étape « ${r.fiche.etapes.join(' / ')} » n'existe pas dans le parcours : la fiche ne s'affichera jamais.`,
      );
    }
    fiches.push({ ...r.fiche, rattachee, index: i });
  }
  return { erreurs, avertissements, fiches };
}

// ── Lecture des missions comme le fait le serveur (MissionConfig) ────────

function lireEtapeMission(e) {
  const erreurs = [];
  const avert = [];
  if (!isObj(e)) return { etape: null, erreurs: ['ce n\'est pas un objet JSON : étape ignorée'], avert };
  const code = cle(texte(e.code), MAX_CODE_MISSION);
  if (!code) return { etape: null, erreurs: ['« code » absent : étape ignorée'], avert };
  const preuveBrute = texte(e.preuve);
  const preuve = preuveDe(preuveBrute);
  if (preuveBrute && !preuve) avert.push(`« preuve » (« ${preuveBrute} ») n'est pas un type de preuve connu : ignorée`);
  const cibleBrute = texte(e.cible);
  const cible = notifieDe(cibleBrute);
  if (cibleBrute && !cible) avert.push('« cible » doit valoir CLIENT ou PRESTATAIRE : ignorée');
  const notifieBrut = texte(e.notifie);
  const notifie = notifieDe(notifieBrut);
  if (notifieBrut && !notifie) avert.push('« notifie » doit valoir CLIENT ou PRESTATAIRE : ignoré');
  return {
    etape: {
      code,
      libelle: tronque(texte(e.libelle), MAX_LIBELLE_MISSION) || joliCode(code),
      cible,
      arrivee: booleen(e.arrivee),
      preuve,
      preuveObligatoire: preuve != null && booleen(e.preuveObligatoire),
      chrono: booleen(e.chrono),
      notifie,
      message: tronque(texte(e.message), MAX_TEXTE_MISSION) || null,
    },
    erreurs,
    avert,
  };
}

/** Les modes de dépôt d'une mission (« Collecte domicile »…) : textes seulement, sans doublon, 10 au plus. */
function lireModesDepot(v) {
  const modes = [];
  const avert = [];
  if (v === undefined || v === null) return { modes, avert };
  if (!Array.isArray(v)) {
    avert.push('« modesDepot » doit être une liste de textes : ignoré');
    return { modes, avert };
  }
  for (const m of v) {
    if (modes.length >= MAX_MODES_DEPOT) {
      avert.push(`plus de ${MAX_MODES_DEPOT} modes de dépôt : la suite est ignorée`);
      break;
    }
    if (typeof m !== 'string') {
      avert.push('« modesDepot » contient une valeur qui n\'est pas un texte : ignorée');
      continue;
    }
    const mode = tronque(trim(m), MAX_LIBELLE_MISSION);
    if (mode && !modes.includes(mode)) modes.push(mode);
  }
  return { modes, avert };
}

function lireMission(n) {
  const erreurs = [];
  const avert = [];
  if (!isObj(n)) return { mission: null, erreurs: ['ce n\'est pas un objet JSON : mission ignorée'], avert };
  const code = cle(texte(n.code), MAX_CODE_MISSION);
  if (!code) return { mission: null, erreurs: ['« code » absent : mission ignorée'], avert };

  const etapes = [];
  const vus = new Set();
  const liste = Array.isArray(n.etapes) ? n.etapes : [];
  for (let i = 0; i < liste.length; i++) {
    if (etapes.length >= MAX_ETAPES_MISSION) {
      erreurs.push(`plus de ${MAX_ETAPES_MISSION} étapes valides : les ${liste.length - i} dernières sont ignorées`);
      break;
    }
    const r = lireEtapeMission(liste[i]);
    const nom = `étape n°${i + 1}` + (isObj(liste[i]) && texte(liste[i].code) ? ` « ${texte(liste[i].code)} »` : '');
    r.erreurs.forEach((e) => erreurs.push(`${nom} : ${e}`));
    r.avert.forEach((a) => avert.push(`${nom} : ${a}`));
    if (!r.etape) continue;
    if (vus.has(r.etape.code)) {
      erreurs.push(`${nom} : le code est déjà utilisé par une autre étape de la mission : ignorée`);
      continue;
    }
    vus.add(r.etape.code);
    etapes.push(r.etape);
  }
  if (!etapes.length) {
    erreurs.push('aucune étape valide : une mission sans étape est ignorée');
    return { mission: null, erreurs, avert };
  }
  const modesLus = lireModesDepot(n.modesDepot);
  modesLus.avert.forEach((x) => avert.push(x));
  const avantBilan = booleen(n.avantBilan);
  if (avantBilan && modesLus.modes.length === 0) {
    avert.push('« avantBilan » sans « modesDepot » : aucun effet (la règle ne s\'applique à aucun mode de dépôt)');
  }
  if (!avantBilan && modesLus.modes.length > 0) {
    avert.push('« modesDepot » sans « avantBilan » : aucun effet');
  }
  const icone = cleApparence(n.icone);
  const couleur = cleApparence(n.couleur);
  if (icone && !ICONES_MISSION.includes(icone)) avert.push(`« icone » « ${icone} » inconnue de l'application : icône par défaut`);
  if (couleur && !COULEURS_MISSION.includes(couleur)) avert.push(`« couleur » « ${couleur} » inconnue de l'application : couleur par défaut`);
  return {
    mission: {
      code,
      libelle: tronque(texte(n.libelle), MAX_LIBELLE_MISSION) || joliCode(code),
      icone,
      couleur,
      consignes: tronque(texte(n.consignes), MAX_TEXTE_MISSION) || null,
      etapeCommande: tronque(texte(n.etapeCommande), MAX_CODE_MISSION) || null,
      etapes,
      avantBilan,
      modesDepot: modesLus.modes,
    },
    erreurs,
    avert,
  };
}

export function controlerMissions(liste, etapesCommande) {
  const erreurs = [];
  const avertissements = [];
  const missions = [];
  const vus = new Set();
  for (let i = 0; i < liste.length; i++) {
    const n = liste[i];
    if (missions.length >= MAX_MISSIONS) {
      erreurs.push(`Au-delà de ${MAX_MISSIONS} missions valides, le serveur ignore les ${liste.length - i} suivantes.`);
      break;
    }
    const nom = `Mission n°${i + 1}` + (isObj(n) && texte(n.code) ? ` « ${texte(n.code)} »` : '');
    const r = lireMission(n);
    r.erreurs.forEach((e) => erreurs.push(`${nom} : ${e}.`));
    r.avert.forEach((a) => avertissements.push(`${nom} : ${a}.`));
    if (!r.mission) continue;
    if (vus.has(r.mission.code)) {
      erreurs.push(`${nom} : le code ${r.mission.code} est déjà pris par une autre mission : celle-ci est ignorée.`);
      continue;
    }
    vus.add(r.mission.code);
    let rattachee = null;
    if (r.mission.etapeCommande) {
      rattachee = etapeDans([r.mission.etapeCommande], etapesCommande);
      if (!rattachee) {
        avertissements.push(`${nom} : l'étape de commande « ${r.mission.etapeCommande} » n'existe pas dans le parcours.`);
      }
    }
    missions.push({ ...r.mission, rattachee });
  }
  return { erreurs, avertissements, missions };
}

// ── Vérification complète ────────────────────────────────────────────────

/**
 * Contrôle le modèle du formulaire. Rend les erreurs (qui empêchent d'enregistrer), les avertissements
 * et un aperçu de ce que verra l'application.
 *   ctx.edition        : vrai si on modifie un service existant ;
 *   ctx.codesExistants : les codes de service déjà pris (création).
 */
export function verifier(m, ctx = {}) {
  const erreurs = [];
  const avertissements = [];
  const infos = [];
  const E = (onglet, message) => erreurs.push({ onglet, message });
  const A = (onglet, message) => avertissements.push({ onglet, message });
  const I = (onglet, message) => infos.push({ onglet, message });

  // Identité
  const code = m.typeService.trim();
  if (!code) E('identite', 'Le code du service est obligatoire.');
  else if (!CODE_SERVICE.test(code)) {
    E('identite', 'Le code du service doit faire 2 à 30 caractères : une lettre minuscule puis minuscules sans accent, chiffres ou _ (exemple : plomberie).');
  } else if (!ctx.edition && (ctx.codesExistants || []).map((c) => String(c).toLowerCase()).includes(code)) {
    E('identite', `Un service « ${code} » existe déjà : choisissez un autre code.`);
  }
  if (!m.labelAffiche.trim()) E('identite', 'Le nom affiché est obligatoire.');
  m.alertesLecture.forEach((a) => A('identite', a));

  // Parcours
  const etapes = m.etapes.map((e) => e.trim()).filter(Boolean);
  if (!etapes.length) E('parcours', 'Ajoutez au moins une étape au parcours.');
  const clesEtapes = new Set();
  etapes.forEach((e) => {
    const k = cle(e);
    if (!k) E('parcours', `L'étape « ${e} » ne contient ni lettre ni chiffre.`);
    else if (ETAPES_RESERVEES.includes(k)) E('parcours', `« ${e} » est un nom réservé au système (CREE, CONFIRMEE, ATTENTE_PAIEMENT, CLOTUREE…) : choisissez un autre nom.`);
    else if (clesEtapes.has(k)) E('parcours', `L'étape « ${e} » est en double (la casse et les accents ne comptent pas).`);
    clesEtapes.add(k);
    if (e.length > MAX_CODE) A('parcours', `L'étape « ${e} » dépasse ${MAX_CODE} caractères : les fiches la liront coupée.`);
    if (!/^[a-z0-9_]+$/.test(e)) A('parcours', `Étape « ${e} » : préférez un mot court en minuscules, sans accent ni espace (exemple : diagnostic).`);
  });
  const livraison = etapes.findIndex((e) => e.toUpperCase().includes('LIVRAISON'));
  if (livraison === 0) A('parcours', 'La première étape contient LIVRAISON : le paiement sera demandé à la fin, pas avant elle.');
  if (livraison > 0) I('parcours', `L'étape « ${etapes[livraison]} » contient LIVRAISON : le paiement sera demandé juste avant elle.`);
  const effectives = etapesEffectives(etapes);

  // Prestations
  const prestations = lignesVersListe(m.prestationsTexte);
  if (!prestations.length) A('prestations', 'Aucune catégorie de prestation : le prestataire devra tout saisir lui-même.');
  const vuesPrestations = new Set();
  prestations.forEach((p) => {
    const k = p.toLowerCase();
    if (vuesPrestations.has(k)) A('prestations', `La prestation « ${p} » est en double.`);
    vuesPrestations.add(k);
  });

  // Formulaire de commande
  const codesChamps = new Set();
  let erreursChamps = 0;
  m.champs.forEach((c, i) => {
    const nom = `Champ n°${i + 1}` + (c.label.trim() ? ` « ${c.label.trim()} »` : '');
    if (!c.label.trim()) {
      E('formulaire', `${nom} : le libellé est obligatoire.`);
      erreursChamps++;
    }
    const cc = c.code.trim();
    if (!CODE_CHAMP.test(cc)) {
      E('formulaire', `${nom} : le code « ${cc} » est invalide (une lettre puis des lettres, chiffres ou _, 40 caractères au plus).`);
      erreursChamps++;
    } else if (codesChamps.has(cc)) {
      E('formulaire', `${nom} : le code « ${cc} » est déjà utilisé par un autre champ.`);
      erreursChamps++;
    }
    codesChamps.add(cc);
    if (c.type === 'LIST' && !lignesVersListe(c.valeursTexte).length) {
      E('formulaire', `${nom} : une liste de choix doit proposer au moins un choix.`);
      erreursChamps++;
    }
  });
  if (m.champs.length > MAX_CHAMPS) E('formulaire', `Pas plus de ${MAX_CHAMPS} champs dans un formulaire.`);
  if (m.formulaireClient && !m.champs.length) {
    I('formulaire', 'Aucun champ : le client commandera sans remplir de formulaire.');
  }
  if (!m.formulaireClient && m.champs.length) {
    A('formulaire', 'Ces champs ne seront pas montrés au client : cochez « Montrer ce formulaire au client » pour créer la fiche de demande.');
  }

  // Fiches : la fiche de demande (formulaire) puis les autres
  const autres = fichesAutres(m);
  if (!autres.ok) E('avance', `Autres fiches : le JSON est illisible (${autres.erreur}).`);
  const listeFiches = [];
  if (m.formulaireClient && m.champs.length) listeFiches.push(ficheDemande(m));
  listeFiches.push(...(autres.ok ? autres.liste : []));
  const controleFiches = controlerFiches(listeFiches, effectives);
  const nbDemande = m.formulaireClient && m.champs.length ? 1 : 0;
  controleFiches.erreurs.forEach((e) => {
    if (/Fiche n°1 /.test(e) && nbDemande && erreursChamps > 0) return;
    E(/Fiche n°1 /.test(e) && nbDemande ? 'formulaire' : 'avance', e);
  });
  controleFiches.avertissements.forEach((a) => A(/Fiche n°1 /.test(a) && nbDemande ? 'formulaire' : 'avance', a));

  // Missions
  const missionsSaisie = missionsSaisies(m);
  if (!missionsSaisie.ok) E('avance', `Missions de l'agent : le JSON est illisible (${missionsSaisie.erreur}).`);
  const controleMissions = controlerMissions(missionsSaisie.liste, effectives);
  controleMissions.erreurs.forEach((e) => E('avance', e));
  controleMissions.avertissements.forEach((a) => A('avance', a));
  if (m.avecAgent && !controleMissions.missions.length) {
    A('avance', 'Ce service utilise un agent mais aucune mission n\'est décrite : l\'agent aura une mission neutre (je pars, je suis arrivé, terminé).');
  }
  if (!m.avecAgent && controleMissions.missions.length) {
    I('avance', 'Des missions sont décrites mais le service n\'utilise pas d\'agent par défaut : elles servent si un prestataire active l\'agent chez lui.');
  }

  // Constat de quantité
  if (m.constatTexte.trim()) {
    const r = lireJson(m.constatTexte);
    if (!r.ok) E('avance', `Constat de quantité : le JSON est illisible (${r.erreur}).`);
    else if (!isObj(r.valeur)) E('avance', 'Constat de quantité : attendu un objet JSON { ... }.');
  }

  // En modification, un champ avancé vidé ne peut pas être effacé par le serveur sans valeur vide.
  if (ctx.edition && m.origine.constat && !m.constatTexte.trim()) {
    A('avance', 'Constat de quantité vidé : le serveur gardera l\'ancienne valeur (il ignore un champ absent).');
  }

  const payload = versPayload(m, { edition: !!ctx.edition });
  return {
    erreurs,
    avertissements,
    infos,
    apercu: {
      etapesEffectives: effectives,
      fiches: controleFiches.fiches,
      missions: controleMissions.missions,
      nbDemande,
    },
    payload,
  };
}

// ── Comparaison avec la réponse du serveur ───────────────────────────────

const LIBELLES_CLES = {
  typeService: 'Code du service',
  labelAffiche: 'Nom affiché',
  avecAgent: 'Utilise un agent',
  etapes: 'Parcours',
  champsCommande: 'Champs de commande',
  typesPrestation: 'Prestations',
  exigeDevis: 'Devis obligatoire',
  exigePreuve: 'Preuves exigées',
  acceptePaiementEnLigne: 'Paiement en ligne',
  constatQuantite: 'Constat de quantité',
  missionsAgent: 'Missions de l\'agent',
  fichesEtapes: 'Fiches',
};

const CLES_JSON = ['etapes', 'champsCommande', 'typesPrestation', 'constatQuantite', 'missionsAgent', 'fichesEtapes'];

function triee(valeur) {
  if (Array.isArray(valeur)) return valeur.map(triee);
  if (isObj(valeur)) {
    const o = {};
    Object.keys(valeur)
      .sort()
      .forEach((k) => {
        o[k] = triee(valeur[k]);
      });
    return o;
  }
  return valeur;
}

export function normaliserJson(valeur) {
  const r = lireJson(valeur);
  return r.ok ? JSON.stringify(triee(r.valeur)) : String(valeur);
}

/** Ce que le serveur n'a pas retenu parmi ce qu'on lui a envoyé : [{ cle, label }]. */
export function comparerAvecReponse(envoye, recu) {
  const ecarts = [];
  if (!isObj(recu)) return ecarts;
  Object.keys(envoye).forEach((k) => {
    const a = envoye[k];
    const b = recu[k];
    let different;
    if (CLES_JSON.includes(k)) different = normaliserJson(a) !== normaliserJson(b);
    else if (typeof a === 'boolean') different = !!b !== a;
    else different = String(a ?? '') !== String(b ?? '');
    if (different) ecarts.push({ cle: k, label: LIBELLES_CLES[k] || k });
  });
  return ecarts;
}

// ── Modèles de fiches et de missions (briques génériques, sans nom de service) ──

function derniere(etapes) {
  const e = etapes.map((x) => x.trim()).filter(Boolean);
  return e.length ? e[e.length - 1] : 'CREE';
}

function premiere(etapes) {
  const e = etapes.map((x) => x.trim()).filter(Boolean);
  return e.length ? e[0] : 'CREE';
}

export const EXTRAITS_FICHES = [
  {
    id: 'constat',
    label: 'Constat du prestataire',
    fabrique: (etapes) => ({
      code: 'CONSTAT',
      etape: premiere(etapes),
      titre: 'Constat',
      description: 'Ce que le prestataire constate et ce qu\'il prévoit de faire.',
      icone: 'diagnostic',
      couleur: 'ambre',
      acteur: 'PRESTATAIRE',
      visiblePar: ['CLIENT', 'PRESTATAIRE'],
      bloquante: true,
      notifie: 'CLIENT',
      message: 'Le constat du prestataire est disponible.',
      champs: [
        { code: 'constat', label: 'Constat', type: 'TEXT', requis: true, lignes: 3 },
        { code: 'travauxPrevus', label: 'Travaux prévus', type: 'TEXT', requis: true, lignes: 3 },
        { code: 'dureeEstimee', label: 'Durée estimée (heures)', type: 'NUMBER', unite: 'h', min: 0 },
      ],
    }),
  },
  {
    id: 'compte_rendu',
    label: 'Compte rendu du prestataire',
    fabrique: (etapes) => ({
      code: 'COMPTE_RENDU',
      etape: etapes.map((x) => x.trim()).filter(Boolean)[1] || premiere(etapes),
      titre: 'Compte rendu',
      description: 'Ce qui a été réalisé.',
      icone: 'outil',
      couleur: 'bleu',
      acteur: 'PRESTATAIRE',
      visiblePar: ['CLIENT', 'PRESTATAIRE'],
      bloquante: true,
      champs: [
        { code: 'realise', label: 'Travaux réalisés', type: 'TEXT', requis: true, lignes: 3 },
        { code: 'dureeReelle', label: 'Durée réelle', type: 'DUREE', pas: 15 },
      ],
    }),
  },
  {
    id: 'validation',
    label: 'Validation par le client',
    fabrique: (etapes) => ({
      code: 'VALIDATION',
      etape: derniere(etapes),
      titre: 'Validation',
      description: 'Le client confirme que la prestation est terminée.',
      icone: 'validation',
      couleur: 'vert',
      acteur: 'CLIENT',
      bloquante: true,
      champs: [
        { code: 'conforme', label: 'La prestation est conforme', type: 'LIST', requis: true, valeurs: ['Oui', 'Non'] },
        { code: 'note', label: 'Votre note', type: 'NOTE' },
        { code: 'commentaire', label: 'Commentaire', type: 'TEXT', lignes: 3 },
      ],
    }),
  },
];

export const EXTRAITS_MISSIONS = [
  {
    id: 'intervention',
    label: 'Intervention chez le client',
    fabrique: (etapes) => ({
      code: 'INTERVENTION',
      libelle: 'Intervention chez le client',
      icone: 'outil',
      couleur: 'bleu',
      etapeCommande: etapes.map((x) => x.trim()).filter(Boolean)[1] || premiere(etapes),
      consignes: 'Photographiez avant et après l\'intervention.',
      etapes: [
        { code: 'EN_ROUTE', libelle: 'Je pars chez le client', cible: 'CLIENT', notifie: 'CLIENT', message: 'Votre intervenant est en route.' },
        { code: 'SUR_PLACE', libelle: 'Je suis arrivé', cible: 'CLIENT', arrivee: true, preuve: 'AVANT_INTERVENTION', notifie: 'CLIENT', message: 'Votre intervenant est arrivé.' },
        { code: 'TRAVAUX', libelle: 'Début de l\'intervention', cible: 'CLIENT', chrono: true },
        { code: 'TERMINEE', libelle: 'Intervention terminée', cible: 'CLIENT', preuve: 'APRES_INTERVENTION', preuveObligatoire: true, notifie: 'PRESTATAIRE' },
      ],
    }),
  },
  {
    id: 'deplacement',
    label: 'Déplacement simple',
    fabrique: (etapes) => ({
      code: 'DEPLACEMENT',
      libelle: 'Déplacement',
      icone: 'domicile',
      couleur: 'vert',
      etapeCommande: premiere(etapes),
      etapes: [
        { code: 'EN_ROUTE', libelle: 'Je pars', cible: 'CLIENT', notifie: 'CLIENT' },
        { code: 'SUR_PLACE', libelle: 'Je suis arrivé', cible: 'CLIENT', arrivee: true },
        { code: 'TERMINEE', libelle: 'Mission terminée', cible: 'CLIENT', notifie: 'PRESTATAIRE' },
      ],
    }),
  },
];

/** Ajoute un élément à un texte JSON du type { "cleListe": [ ... ] } ; rend le nouveau texte, ou null si le texte est illisible. */
export function ajouterElement(texteJson, cleListe, element) {
  const r = lireJson(texteJson);
  if (!r.ok) return null;
  let liste = [];
  if (Array.isArray(r.valeur)) liste = r.valeur;
  else if (isObj(r.valeur) && Array.isArray(r.valeur[cleListe])) liste = r.valeur[cleListe];
  else if (r.valeur != null) return null;
  const el = { ...element };
  const pris = new Set(liste.filter(isObj).map((x) => cle(texte(x.code), MAX_CODE_MISSION)));
  let k = 2;
  const base = el.code;
  while (pris.has(cle(el.code, MAX_CODE_MISSION))) el.code = base + '_' + k++;
  return joli({ [cleListe]: [...liste, el] });
}