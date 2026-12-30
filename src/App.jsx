import { Link, Route, Routes } from 'react-router-dom';
import { RequireAuth } from './auth.jsx';
import Avis from './Avis.jsx';
import Commandes from './Commandes.jsx';
import Dashboard from './Dashboard.jsx';
import Layout from './Layout.jsx';
import Litiges from './Litiges.jsx';
import Login from './Login.jsx';
import Prestataires from './Prestataires.jsx';
import ServiceForm from './ServiceForm.jsx';
import Services from './Services.jsx';

function Introuvable() {
  return (
    <div className="page">
      <h1>Page introuvable</h1>
      <p>
        <Link to="/">Retour au tableau de bord</Link>
      </p>
    </div>
  );
}

export default function App() {
  return (
    <Routes>
      <Route path="/login" element={<Login />} />
      <Route
        element={
          <RequireAuth>
            <Layout />
          </RequireAuth>
        }
      >
        <Route index element={<Dashboard />} />
        <Route path="services" element={<Services />} />
        <Route path="services/nouveau" element={<ServiceForm />} />
        <Route path="services/:id" element={<ServiceForm />} />
        <Route path="prestataires" element={<Prestataires />} />
        <Route path="commandes" element={<Commandes />} />
        <Route path="litiges" element={<Litiges />} />
        <Route path="avis" element={<Avis />} />
        <Route path="*" element={<Introuvable />} />
      </Route>
    </Routes>
  );
}