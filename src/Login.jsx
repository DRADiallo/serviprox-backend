import { useState } from 'react';
import { Navigate, useLocation, useNavigate } from 'react-router-dom';
import { useAuth } from './auth.jsx';
import { Alerte } from './ui.jsx';

export default function Login() {
  const { session, info, login } = useAuth();
  const navigate = useNavigate();
  const emplacement = useLocation();
  const [email, setEmail] = useState('');
  const [motDePasse, setMotDePasse] = useState('');
  const [erreur, setErreur] = useState('');
  const [envoi, setEnvoi] = useState(false);

  if (session) return <Navigate to={emplacement.state?.depuis || '/'} replace />;

  const soumettre = async (e) => {
    e.preventDefault();
    if (!email.trim() || !motDePasse) {
      setErreur('Saisissez votre email et votre mot de passe.');
      return;
    }
    setEnvoi(true);
    setErreur('');
    try {
      await login(email, motDePasse);
      navigate(emplacement.state?.depuis || '/', { replace: true });
    } catch (err) {
      setErreur(err.message || 'Connexion impossible.');
    } finally {
      setEnvoi(false);
    }
  };

  return (
    <div className="connexion">
      <form className="connexion-carte" onSubmit={soumettre}>
        <div className="marque grande">
          <span className="marque-logo">S</span>
          <div>
            <strong>ServiProx</strong>
            <small>Espace d'administration</small>
          </div>
        </div>
        {info && <Alerte type="info">{info}</Alerte>}
        {erreur && <Alerte type="erreur">{erreur}</Alerte>}
        <div className="champ">
          <label>
            <span className="champ-label">Email</span>
            <input
              type="email"
              autoComplete="username"
              value={email}
              onChange={(e) => setEmail(e.target.value)}
              placeholder="admin@serviprox.sn"
              autoFocus
            />
          </label>
        </div>
        <div className="champ">
          <label>
            <span className="champ-label">Mot de passe</span>
            <input
              type="password"
              autoComplete="current-password"
              value={motDePasse}
              onChange={(e) => setMotDePasse(e.target.value)}
            />
          </label>
        </div>
        <button type="submit" className="btn primaire plein" disabled={envoi}>
          {envoi ? 'Connexion…' : 'Se connecter'}
        </button>
      </form>
    </div>
  );
}