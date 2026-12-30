import { createContext, useCallback, useContext, useEffect, useMemo, useState } from 'react';
import { Navigate, useLocation } from 'react-router-dom';
import {
  api,
  ecrireSession,
  effacerSession,
  EVENEMENT_DECONNEXION,
  jetonExpire,
  lireSession,
} from './api.js';

const AuthContext = createContext(null);

function sessionValide() {
  const s = lireSession();
  if (s && s.token && !jetonExpire(s.token)) return s;
  if (s) effacerSession();
  return null;
}

export function AuthProvider({ children }) {
  const [session, setSession] = useState(sessionValide);
  const [info, setInfo] = useState('');

  // Le serveur a refusé le jeton (périmé ou compte non administrateur) : retour à la connexion.
  useEffect(() => {
    const surExpiration = () => {
      effacerSession();
      setSession(null);
      setInfo('Votre session a expiré ou n\'est plus valide. Reconnectez-vous.');
    };
    window.addEventListener(EVENEMENT_DECONNEXION, surExpiration);
    return () => window.removeEventListener(EVENEMENT_DECONNEXION, surExpiration);
  }, []);

  const login = useCallback(async (email, motDePasse) => {
    const r = await api.loginAdmin(email.trim(), motDePasse);
    if (!r || !r.token || r.role !== 'ADMIN') {
      throw new Error('Ce compte n\'est pas un compte administrateur.');
    }
    const s = {
      token: r.token,
      userId: r.userId,
      nom: r.nom || '',
      prenom: r.prenom || '',
      email: r.email || email.trim(),
    };
    ecrireSession(s);
    setSession(s);
    setInfo('');
    return s;
  }, []);

  const logout = useCallback(() => {
    effacerSession();
    setSession(null);
    setInfo('');
  }, []);

  const valeur = useMemo(() => ({ session, info, login, logout }), [session, info, login, logout]);
  return <AuthContext.Provider value={valeur}>{children}</AuthContext.Provider>;
}

export function useAuth() {
  const contexte = useContext(AuthContext);
  if (!contexte) throw new Error('useAuth doit être utilisé dans <AuthProvider>.');
  return contexte;
}

/** Protège une page : sans session, on est renvoyé vers /login. */
export function RequireAuth({ children }) {
  const { session } = useAuth();
  const emplacement = useLocation();
  if (!session) {
    return <Navigate to="/login" replace state={{ depuis: emplacement.pathname }} />;
  }
  return children;
}