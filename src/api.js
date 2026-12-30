// Client HTTP du back-office : tout ce qui parle au serveur Spring Boot passe par ce fichier.
//
// En développement, le navigateur appelle /api/... sur le port 5173 et Vite transmet au serveur
// (voir vite.config.js). Pour un déploiement, définir VITE_API_URL=https://adresse-du-serveur.

const BASE = import.meta.env.VITE_API_URL || '';

export const EVENEMENT_DECONNEXION = 'serviprox:session-expiree';
const CLE_SESSION = 'serviprox_admin_session';

// ── Session (stockée dans le navigateur) -----------------------------------------

export function lireSession() {
  try {
    const brut = localStorage.getItem(CLE_SESSION);
    return brut ? JSON.parse(brut) : null;
  } catch {
    return null;
  }
}

export function ecrireSession(session) {
  try {
    localStorage.setItem(CLE_SESSION, JSON.stringify(session));
  } catch {
    /* navigateur sans stockage : la session ne survivra pas au rechargement */
  }
}

export function effacerSession() {
  try {
    localStorage.removeItem(CLE_SESSION);
  } catch {
    /* rien à faire */
  }
}

/** Vrai si le jeton JWT est périmé (lecture de la date « exp » du jeton, sans le vérifier). */
export function jetonExpire(jeton) {
  try {
    const milieu = String(jeton).split('.')[1];
    const json = atob(milieu.replace(/-/g, '+').replace(/_/g, '/'));
    const exp = JSON.parse(json).exp;
    return typeof exp === 'number' && exp * 1000 < Date.now();
  } catch {
    return false;
  }
}

// ── Appels ───────────────────────────────────────────────────────────────

export class ApiError extends Error {
  constructor(status, message, corps) {
    super(message);
    this.name = 'ApiError';
    this.status = status;
    this.corps = corps;
  }
}

function messagePour(status, corps) {
  const detail =
    corps && typeof corps === 'object' && typeof corps.message === 'string' ? corps.message.trim() : '';
  if (detail) return detail;
  if (status === 0 || status === 502 || status === 503 || status === 504) {
    return 'Le serveur ne répond pas. Vérifiez qu\'il tourne (docker-compose ps) sur le port 7090.';
  }
  if (status === 401 || status === 403) {
    return 'Accès refusé : session expirée ou compte non administrateur. Reconnectez-vous.';
  }
  if (status === 404) return 'Élément introuvable (404).';
  if (status === 400) return 'Demande refusée par le serveur (400) : une valeur est incorrecte ou manquante.';
  return (
    'Le serveur a refusé la demande (erreur ' + status + '). Consultez son journal : ' +
    'docker-compose logs --tail=50 serviprox-backend'
  );
}

async function appeler(methode, chemin, { corps, requete, auth = true } = {}) {
  let url = BASE + chemin;
  if (requete) url += '?' + new URLSearchParams(requete).toString();

  const entetes = { Accept: 'application/json' };
  if (corps !== undefined) entetes['Content-Type'] = 'application/json';
  if (auth) {
    const session = lireSession();
    if (session && session.token) entetes.Authorization = 'Bearer ' + session.token;
  }

  let reponse;
  try {
    reponse = await fetch(url, {
      method: methode,
      headers: entetes,
      body: corps !== undefined ? JSON.stringify(corps) : undefined,
    });
  } catch {
    throw new ApiError(0, messagePour(0, null), null);
  }

  const texte = await reponse.text();
  let donnees = null;
  if (texte) {
    try {
      donnees = JSON.parse(texte);
    } catch {
      donnees = texte;
    }
  }

  if (!reponse.ok) {
    if (auth && (reponse.status === 401 || reponse.status === 403)) {
      window.dispatchEvent(new Event(EVENEMENT_DECONNEXION));
    }
    throw new ApiError(reponse.status, messagePour(reponse.status, donnees), donnees);
  }
  return donnees;
}

export const api = {
  // Connexion : le serveur répond 500 (sans texte) quand l'email ou le mot de passe est faux.
  async loginAdmin(email, motDePasse) {
    try {
      return await appeler('POST', '/api/auth/login/admin', {
        corps: { email, motDePasse },
        auth: false,
      });
    } catch (e) {
      if (e instanceof ApiError && [400, 401, 403, 404, 500].includes(e.status)) {
        throw new ApiError(
          e.status,
          'Connexion refusée : email ou mot de passe incorrect, ou compte non administrateur.',
          e.corps,
        );
      }
      throw e;
    }
  },

  // Tableau de bord
  dashboard: () => appeler('GET', '/api/admin/dashbord'),
  statistiques: () => appeler('GET', '/api/admin/statistiques'),

  // Prestataires
  prestataires: () => appeler('GET', '/api/admin/prestataires'),
  prestatairesEnAttente: () => appeler('GET', '/api/admin/prestataires/en-attente'),
  validerPrestataire: (id) => appeler('PUT', `/api/admin/prestataires/${id}/valider`),
  rejeterPrestataire: (id, motif) =>
    appeler('PUT', `/api/admin/prestataires/${id}/rejeter`, { requete: { motif } }),
  suspendrePrestataire: (id, motif) =>
    appeler('PUT', `/api/admin/prestataires/${id}/suspendre`, { requete: { motif } }),
  reactiverPrestataire: (id) => appeler('PUT', `/api/admin/prestataires/${id}/reactiver`),

  // Commandes, litiges, avis
  commandes: () => appeler('GET', '/api/admin/commandes'),
  litiges: () => appeler('GET', '/api/admin/commandes/litiges'),
  evaluations: () => appeler('GET', '/api/admin/evaluations'),
  supprimerEvaluation: (id) => appeler('DELETE', `/api/admin/evaluations/${id}`),

  // Services (la « Couche 2 » du mémoire)
  services: () => appeler('GET', '/api/service-config'),
  service: (id) => appeler('GET', `/api/service-config/${id}`),
  creerService: (corps) => appeler('POST', '/api/service-config', { corps }),
  modifierService: (id, corps) => appeler('PUT', `/api/service-config/${id}/modifier`, { corps }),
  activerService: (id) => appeler('PUT', `/api/service-config/${id}/activer`),
  desactiverService: (id) => appeler('PUT', `/api/service-config/${id}/desactiver`),
};