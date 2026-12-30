import { useCallback, useEffect, useState } from 'react';

// ── Chargement de données -------------------------------------------------------

/** Charge des données au montage : { data, erreur, chargement, recharger }. */
export function useCharge(fonction, deps = []) {
  const [etat, setEtat] = useState({ data: null, erreur: null, chargement: true });
  const [version, setVersion] = useState(0);

  useEffect(() => {
    let actif = true;
    setEtat((e) => ({ ...e, chargement: true, erreur: null }));
    fonction().then(
      (data) => {
        if (actif) setEtat({ data, erreur: null, chargement: false });
      },
      (erreur) => {
        if (actif) setEtat({ data: null, erreur, chargement: false });
      },
    );
    return () => {
      actif = false;
    };
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [...deps, version]);

  const recharger = useCallback(() => setVersion((v) => v + 1), []);
  return { ...etat, recharger };
}

// ── Petits composants -------------------------------------------------------

export function Alerte({ type = 'info', titre, children, onFermer }) {
  return (
    <div className={'alerte ' + type} role={type === 'erreur' ? 'alert' : 'status'}>
      <div className="alerte-corps">
        {titre && <strong>{titre}</strong>}
        {children && <div>{children}</div>}
      </div>
      {onFermer && (
        <button type="button" className="alerte-fermer" onClick={onFermer} aria-label="Fermer">
          ×
        </button>
      )}
    </div>
  );
}

export function Badge({ type = 'neutre', children }) {
  return <span className={'badge ' + type}>{children}</span>;
}

export function Chargement({ texte = 'Chargement…' }) {
  return <div className="chargement">{texte}</div>;
}

export function Vide({ children }) {
  return <div className="vide">{children}</div>;
}

export function Modal({ titre, onClose, children, pied, large = false }) {
  useEffect(() => {
    const surTouche = (e) => {
      if (e.key === 'Escape') onClose();
    };
    window.addEventListener('keydown', surTouche);
    return () => window.removeEventListener('keydown', surTouche);
  }, [onClose]);

  return (
    <div
      className="modal-fond"
      onMouseDown={(e) => {
        if (e.target === e.currentTarget) onClose();
      }}
    >
      <div className={'modal' + (large ? ' large' : '')} role="dialog" aria-modal="true" aria-label={titre}>
        <h3>{titre}</h3>
        <div className="modal-corps">{children}</div>
        {pied && <div className="modal-pied">{pied}</div>}
      </div>
    </div>
  );
}

export function Champ({ label, aide, erreur, obligatoire, children }) {
  return (
    <div className={'champ' + (erreur ? ' en-erreur' : '')}>
      <label>
        <span className="champ-label">
          {label}
          {obligatoire && <b className="etoile"> *</b>}
        </span>
        {children}
      </label>
      {aide && <small className="aide">{aide}</small>}
      {erreur && <small className="erreur-texte">{erreur}</small>}
    </div>
  );
}

export function Interrupteur({ label, aide, checked, onChange, disabled }) {
  return (
    <label className={'interrupteur' + (disabled ? ' desactive' : '')}>
      <input
        type="checkbox"
        checked={!!checked}
        disabled={disabled}
        onChange={(e) => onChange(e.target.checked)}
      />
      <span className="interrupteur-texte">
        <strong>{label}</strong>
        {aide && <small>{aide}</small>}
      </span>
    </label>
  );
}

/** Liste de textes modifiables : saisir, monter, descendre, supprimer, ajouter. */
export function ListeEditable({ valeurs, onChange, placeholder, ajouterLabel = 'Ajouter' }) {
  const maj = (i, v) => onChange(valeurs.map((x, j) => (j === i ? v : x)));
  const supprimer = (i) => {
    const reste = valeurs.filter((_, j) => j !== i);
    onChange(reste.length ? reste : ['']);
  };
  const deplacer = (i, delta) => {
    const k = i + delta;
    if (k < 0 || k >= valeurs.length) return;
    const copie = [...valeurs];
    [copie[i], copie[k]] = [copie[k], copie[i]];
    onChange(copie);
  };
  return (
    <div className="liste-editable">
      {valeurs.map((v, i) => (
        <div className="liste-ligne" key={i}>
          <span className="liste-numero">{i + 1}</span>
          <input
            type="text"
            value={v}
            placeholder={placeholder}
            onChange={(e) => maj(i, e.target.value)}
            aria-label={'Étape ' + (i + 1)}
          />
          <button type="button" className="btn fantome petit" onClick={() => deplacer(i, -1)} disabled={i === 0} title="Monter">
            ↑
          </button>
          <button
            type="button"
            className="btn fantome petit"
            onClick={() => deplacer(i, 1)}
            disabled={i === valeurs.length - 1}
            title="Descendre"
          >
            ↓
          </button>
          <button type="button" className="btn fantome petit" onClick={() => supprimer(i)} title="Supprimer">
            ✕
          </button>
        </div>
      ))}
      <button type="button" className="btn secondaire petit" onClick={() => onChange([...valeurs, ''])}>
        + {ajouterLabel}
      </button>
    </div>
  );
}

// ── Outils ───────────────────────────────────────────────────────────────

/** Fait télécharger un objet JSON par le navigateur. */
export function telechargerJson(nom, objet) {
  const blob = new Blob([JSON.stringify(objet, null, 2)], { type: 'application/json' });
  const url = URL.createObjectURL(blob);
  const lien = document.createElement('a');
  lien.href = url;
  lien.download = nom;
  document.body.appendChild(lien);
  lien.click();
  lien.remove();
  setTimeout(() => URL.revokeObjectURL(url), 1000);
}

export function dateFr(valeur) {
  if (!valeur) return '—';
  // Une date seule (« 2026-12-26 ») est lue telle quelle : le navigateur la décalerait d'un jour selon le fuseau horaire.
  const seule = /^(\d{4})-(\d{2})-(\d{2})$/.exec(String(valeur));
  if (seule) return `${seule[3]}/${seule[2]}/${seule[1]}`;
  const d = new Date(valeur);
  if (Number.isNaN(d.getTime())) return String(valeur);
  return d.toLocaleDateString('fr-FR', { day: '2-digit', month: '2-digit', year: 'numeric' });
}

export function dateHeureFr(valeur) {
  if (!valeur) return '—';
  // Sans heure dans la valeur, on n'invente pas « 00:00 ».
  if (/^\d{4}-\d{2}-\d{2}$/.test(String(valeur))) return dateFr(valeur);
  const d = new Date(valeur);
  if (Number.isNaN(d.getTime())) return String(valeur);
  return d.toLocaleString('fr-FR', {
    day: '2-digit',
    month: '2-digit',
    year: 'numeric',
    hour: '2-digit',
    minute: '2-digit',
  });
}

export function montantFr(valeur) {
  if (valeur == null || valeur === '') return '—';
  const n = Number(valeur);
  if (Number.isNaN(n)) return String(valeur);
  return n.toLocaleString('fr-FR') + ' FCFA';
}