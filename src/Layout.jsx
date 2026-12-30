import { NavLink, Outlet } from 'react-router-dom';
import { useAuth } from './auth.jsx';

// Les entrées du menu : une ligne par page. Ajouter une page = ajouter une ligne ici et une route dans App.jsx.
const MENU = [
  { to: '/', icone: '📊', label: 'Tableau de bord', fin: true },
  { to: '/services', icone: '🧩', label: 'Services' },
  { to: '/prestataires', icone: '🏪', label: 'Prestataires' },
  { to: '/commandes', icone: '📦', label: 'Commandes' },
  { to: '/litiges', icone: '⚠️', label: 'Litiges' },
  { to: '/avis', icone: '⭐', label: 'Avis' },
];

export default function Layout() {
  const { session, logout } = useAuth();
  const nom = [session?.prenom, session?.nom].filter(Boolean).join(' ') || session?.email || 'Administrateur';

  return (
    <div className="app">
      <aside className="barre-laterale">
        <div className="marque">
          <span className="marque-logo">S</span>
          <div>
            <strong>ServiProx</strong>
            <small>Administration</small>
          </div>
        </div>
        <nav className="menu">
          {MENU.map((m) => (
            <NavLink key={m.to} to={m.to} end={m.fin} className={({ isActive }) => (isActive ? 'actif' : '')}>
              <span aria-hidden="true">{m.icone}</span> {m.label}
            </NavLink>
          ))}
        </nav>
        <div className="utilisateur">
          <div className="utilisateur-nom" title={session?.email}>
            {nom}
          </div>
          <button type="button" className="btn fantome clair petit" onClick={logout}>
            Se déconnecter
          </button>
        </div>
      </aside>
      <main className="contenu">
        <Outlet />
      </main>
    </div>
  );
}