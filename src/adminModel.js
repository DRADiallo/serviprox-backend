// Calculs du tableau de bord, des commandes et des avis.
// Ce sont des fonctions pures (sans React ni appel au serveur) : faciles à relire et à tester.

/** Statuts du cycle de vie d'une commande : les mêmes pour tous les services (Couche 1 du mémoire). */
export const STATUTS_COMMANDE = {
  CREE: { label: 'Créée', type: 'neutre' },
  CONFIRMEE: { label: 'Confirmée', type: 'info' },
  EN_COURS: { label: 'En cours', type: 'info' },
  ATTENTE_PAIEMENT: { label: 'Attente de paiement', type: 'attente' },
  CLOTUREE: { label: 'Clôturée', type: 'ok' },
  ANNULEE: { label: 'Annulée', type: 'neutre' },
  LITIGE: { label: 'Litige', type: 'erreur' },
};

export const SERVICE_INCONNU = 'Inconnu';

function estStatutConnu(statut) {
  return Object.prototype.hasOwnProperty.call(STATUTS_COMMANDE, statut);
}

// ── Petits outils ────────────────────────────────────────────────────────

/** Convertit en nombre ; tout ce qui n'est pas un nombre fini vaut 0. */
export function nombre(valeur) {
  if (typeof valeur === 'number') return Number.isFinite(valeur) ? valeur : 0;
  if (typeof valeur === 'string' && valeur.trim() !== '') {
    const n = Number(valeur);
    return Number.isFinite(n) ? n : 0;
  }
  return 0;
}

/** Pourcentage arrondi à une décimale (0 si le total est nul). */
export function pourcentage(part, total) {
  const t = nombre(total);
  if (t <= 0) return 0;
  return Math.round((nombre(part) / t) * 1000) / 10;
}

function premier(objet, cles) {
  if (!objet || typeof objet !== 'object') return undefined;
  for (const cle of cles) {
    if (objet[cle] !== undefined && objet[cle] !== null) return objet[cle];
  }
  return undefined;
}

function sansAccents(texte) {
  return String(texte ?? '')
    .normalize('NFD')
    .replace(/[\u0300-\u036f]/g, '')
    .toLowerCase();
}

// ── Tableau de bord -------------------------------------------------
/**
 * Lit la réponse de GET /api/admin/dashbord.
 * Le serveur a deux fautes de frappe (« totalPrstataires », « tauxLItiges ») : on accepte aussi la bonne
 * orthographe, et on recalcule les taux à partir des compteurs (donc ils restent justes si le serveur change).
 */
export function lireDashboard(d) {
  const commandes = nombre(premier(d, ['totalCommandes']));
  const cloturees = nombre(premier(d, ['commandesEnCloturees', 'commandesCloturees']));
  const litiges = nombre(premier(d, ['commandesLitiges']));
  const prestataires = nombre(premier(d, ['totalPrstataires', 'totalPrestataires']));
  const actifs = nombre(premier(d, ['prestatairesActifs']));
  const enAttente = nombre(premier(d, ['prestatairesEnAttente']));
  return {
    clients: nombre(premier(d, ['totalClients'])),
    prestataires,
    actifs,
    enAttente,
    // Suspendus ou rejetés : tout ce qui n'est ni actif ni en attente.
    autres: Math.max(0, prestataires - actifs - enAttente),
    commandes,
    cloturees,
    litiges,
    annulees: nombre(premier(d, ['commandesAnnulees'])),
    tauxCompletion: pourcentage(cloturees, commandes),
    tauxLitiges: pourcentage(litiges, commandes),
  };
}

/** Nombre de commandes par statut, dans l'ordre du cycle de vie (les statuts inconnus sont ajoutés à la fin). */
export function compterParStatut(commandes) {
  const liste = Array.isArray(commandes) ? commandes : [];
  const compte = new Map();
  for (const c of liste) {
    const statut = c && c.statut ? String(c.statut) : 'INCONNU';
    compte.set(statut, (compte.get(statut) || 0) + 1);
  }
  const connus = Object.keys(STATUTS_COMMANDE).map((statut) => ({
    statut,
    label: STATUTS_COMMANDE[statut].label,
    type: STATUTS_COMMANDE[statut].type,
    nombre: compte.get(statut) || 0,
  }));
  const autres = [...compte.keys()]
    .filter((statut) => !estStatutConnu(statut))
    .map((statut) => ({
      statut,
      label: statut === 'INCONNU' ? 'Statut inconnu' : statut,
      type: 'neutre',
      nombre: compte.get(statut),
    }));
  return [...connus, ...autres];
}

/** Table « n° du prestataire → type de service » (le service d'une commande se déduit de son prestataire). */
export function serviceParPrestataire(prestataires) {
  const carte = new Map();
  for (const p of Array.isArray(prestataires) ? prestataires : []) {
    if (p && p.id != null && p.typeService) carte.set(String(p.id), String(p.typeService));
  }
  return carte;
}

/** Table « code du service → nom affiché » (« reparation » → « Réparation »), lue dans la configuration des services. */
export function libellesServices(services) {
  const carte = new Map();
  for (const s of Array.isArray(services) ? services : []) {
    if (s && s.typeService) carte.set(String(s.typeService), String(s.labelAffiche || s.typeService));
  }
  return carte;
}

/** Nom à afficher pour un code de service (le code lui-même si on ne connaît pas son nom). */
export function libelleService(code, libelles) {
  if (code === null || code === undefined || code === '') return '';
  return (libelles && libelles.get(String(code))) || String(code);
}

export function serviceDe(commande, carte) {
  if (!commande || commande.prestataireId == null || !carte) return null;
  return carte.get(String(commande.prestataireId)) || null;
}

/** Commandes et montants clôturés par service, du plus demandé au moins demandé. */
export function compterParService(commandes, carte) {
  const groupes = new Map();
  for (const c of Array.isArray(commandes) ? commandes : []) {
    if (!c) continue;
    const service = serviceDe(c, carte) || SERVICE_INCONNU;
    const g = groupes.get(service) || { service, nombre: 0, cloturees: 0, montant: 0 };
    g.nombre += 1;
    if (c.statut === 'CLOTUREE') {
      g.cloturees += 1;
      g.montant += nombre(c.montantTotal);
    }
    groupes.set(service, g);
  }
  return [...groupes.values()].sort((a, b) => b.nombre - a.nombre || a.service.localeCompare(b.service));
}

/** Les n commandes les plus récentes (les numéros augmentent à chaque commande). */
export function recentes(commandes, n = 5) {
  const liste = Array.isArray(commandes) ? commandes.filter(Boolean) : [];
  return [...liste].sort((a, b) => nombre(b.id) - nombre(a.id)).slice(0, n);
}

// ── Commandes -------------------------------------------------------------------------

/** Les services qui apparaissent dans les commandes (pour la liste déroulante du filtre). */
export function servicesPresents(commandes, carte) {
  const ensemble = new Set();
  for (const c of Array.isArray(commandes) ? commandes : []) {
    if (c) ensemble.add(serviceDe(c, carte) || SERVICE_INCONNU);
  }
  return [...ensemble].sort((a, b) => a.localeCompare(b));
}

export function filtrerCommandes(commandes, filtres, carte) {
  const { statut = 'TOUS', service = 'TOUS', texte = '' } = filtres || {};
  const recherche = sansAccents(texte).trim();
  // « n° 12 », « #12 » ou « n12 » : le numéro exact de la commande (« 12 » seul cherche aussi dans les téléphones).
  const numero = /^(?:n°|no|n|#)\s*(\d+)$/.exec(recherche);
  const liste = Array.isArray(commandes) ? commandes : [];
  return liste.filter((c) => {
    if (!c) return false;
    if (statut !== 'TOUS' && c.statut !== statut) return false;
    if (service !== 'TOUS' && (serviceDe(c, carte) || SERVICE_INCONNU) !== service) return false;
    if (numero) return String(c.id) === numero[1];
    if (!recherche) return true;
    const foin = [c.id, c.nomClient, c.nomPrestataire, c.telephoneClient, c.descriptionColis, c.nomAgentCollecte, c.nomAgentLivraison]
      .map(sansAccents)
      .join(' ');
    return foin.includes(recherche);
  });
}

/** Les étapes de la commande (champ « etapesEffectives » : un tableau JSON écrit en texte). */
export function etapesDe(commande) {
  let liste = commande ? commande.etapesEffectives : null;
  if (typeof liste === 'string') {
    try {
      liste = JSON.parse(liste);
    } catch {
      return [];
    }
  }
  if (!Array.isArray(liste)) return [];
  return liste.filter((e) => typeof e === 'string' && e.trim() !== '').map((e) => e.trim());
}

/** Position de l'étape en cours dans la liste des étapes, ou -1 si on ne peut pas la déterminer. */
export function indexEtapeCourante(commande, etapes) {
  if (!commande || !Array.isArray(etapes) || etapes.length === 0) return -1;
  const egal = (a, b) => String(a).trim().toLowerCase() === String(b).trim().toLowerCase();
  const statut = commande.statut;
  if (statut === 'EN_COURS' || statut === 'LITIGE' || statut === 'ANNULEE') {
    if (!commande.etapeCourante) return -1;
    return etapes.findIndex((e) => egal(e, commande.etapeCourante));
  }
  if (!statut) return -1;
  return etapes.findIndex((e) => egal(e, statut));
}

// ── Avis ---------------------------------------------------------------

export function etoiles(note) {
  const n = Math.max(0, Math.min(5, Math.round(nombre(note))));
  return '★'.repeat(n) + '☆'.repeat(5 - n);
}

/** Nombre d'avis, note moyenne et répartition de 5 à 1 étoile. */
export function statsAvis(evaluations) {
  const liste = Array.isArray(evaluations) ? evaluations.filter(Boolean) : [];
  const notes = liste.map((e) => nombre(e.note)).filter((n) => n >= 1 && n <= 5);
  const somme = notes.reduce((a, b) => a + b, 0);
  return {
    total: liste.length,
    moyenne: notes.length ? Math.round((somme / notes.length) * 10) / 10 : 0,
    repartition: [5, 4, 3, 2, 1].map((note) => ({ note, nombre: notes.filter((n) => n === note).length })),
  };
}

/** Filtre par note (« TOUS », « 1 »…« 5 » ou « FAIBLES » = 1 ou 2 étoiles) et par texte. Plus récents d'abord. */
export function filtrerAvis(evaluations, filtres) {
  const { note = 'TOUS', texte = '' } = filtres || {};
  const recherche = sansAccents(texte).trim();
  const liste = Array.isArray(evaluations) ? evaluations.filter(Boolean) : [];
  return liste
    .filter((e) => {
      const n = nombre(e.note);
      if (note === 'FAIBLES' && !(n >= 1 && n <= 2)) return false;
      if (note !== 'TOUS' && note !== 'FAIBLES' && n !== Number(note)) return false;
      if (!recherche) return true;
      const foin = [e.nomClient, e.nomPrestataire, e.commentaire, e.commandeId].map(sansAccents).join(' ');
      return foin.includes(recherche);
    })
    .sort((a, b) => nombre(b.id) - nombre(a.id));
}