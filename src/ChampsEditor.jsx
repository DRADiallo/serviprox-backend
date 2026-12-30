import { TYPES_CHAMP, champVide, codeDepuisLibelle, lignesVersListe } from './serviceModel.js';

/**
 * Éditeur des champs d'un formulaire (le formulaire que le client remplit en commandant).
 * `champs` : les lignes d'édition (voir champVide dans serviceModel.js) ; `onChange` reçoit la nouvelle liste.
 */
export default function ChampsEditor({ champs, onChange }) {
  const maj = (i, patch) => onChange(champs.map((c, j) => (j === i ? { ...c, ...patch } : c)));

  const changerLibelle = (i, label) => {
    const c = champs[i];
    maj(i, c.codeAuto ? { label, code: codeDepuisLibelle(label) } : { label });
  };

  const deplacer = (i, delta) => {
    const k = i + delta;
    if (k < 0 || k >= champs.length) return;
    const copie = [...champs];
    [copie[i], copie[k]] = [copie[k], copie[i]];
    onChange(copie);
  };

  const basculerAdresse = (i, valeur) => {
    const c = champs[i];
    const deja = c.adresseSi.includes(valeur);
    maj(i, { adresseSi: deja ? c.adresseSi.filter((v) => v !== valeur) : [...c.adresseSi, valeur] });
  };

  return (
    <div>
      {champs.length === 0 && <p className="aide">Aucun champ pour l'instant.</p>}
      {champs.map((c, i) => {
        const choix = c.type === 'LIST' ? lignesVersListe(c.valeursTexte) : [];
        return (
          <div className="ligne-champ" key={c.uid}>
            <div className="ligne-champ-entete">
              <strong>Champ n°{i + 1}</strong>
              <span className="actions">
                <button type="button" className="btn fantome petit" onClick={() => deplacer(i, -1)} disabled={i === 0} title="Monter">
                  ↑
                </button>
                <button
                  type="button"
                  className="btn fantome petit"
                  onClick={() => deplacer(i, 1)}
                  disabled={i === champs.length - 1}
                  title="Descendre"
                >
                  ↓
                </button>
                <button
                  type="button"
                  className="btn fantome petit"
                  onClick={() => onChange(champs.filter((_, j) => j !== i))}
                  title="Supprimer ce champ"
                >
                  ✕
                </button>
              </span>
            </div>
            <div className="ligne-champ-grille">
              <div className="champ">
                <label>
                  <span className="champ-label">Libellé affiché</span>
                  <input
                    type="text"
                    value={c.label}
                    placeholder="Exemple : Type de problème"
                    onChange={(e) => changerLibelle(i, e.target.value)}
                  />
                </label>
              </div>
              <div className="champ">
                <label>
                  <span className="champ-label">Code technique</span>
                  <input
                    type="text"
                    value={c.code}
                    className="mono"
                    placeholder="typeProbleme"
                    onChange={(e) => maj(i, { code: e.target.value, codeAuto: false })}
                  />
                </label>
              </div>
              <div className="champ">
                <label>
                  <span className="champ-label">Type</span>
                  <select value={c.type} onChange={(e) => maj(i, { type: e.target.value })}>
                    {TYPES_CHAMP.map((t) => (
                      <option key={t.valeur} value={t.valeur}>
                        {t.label}
                      </option>
                    ))}
                  </select>
                </label>
              </div>
              <div className="champ">
                <label className="cases">
                  <input type="checkbox" checked={c.requis} onChange={(e) => maj(i, { requis: e.target.checked })} /> Obligatoire
                </label>
              </div>
            </div>

            {c.type === 'LIST' && (
              <div className="grille-2">
                <div className="champ">
                  <label>
                    <span className="champ-label">Choix proposés (un par ligne)</span>
                    <textarea
                      value={c.valeursTexte}
                      rows={4}
                      placeholder={'Choix 1\nChoix 2'}
                      onChange={(e) => maj(i, { valeursTexte: e.target.value })}
                    />
                  </label>
                </div>
                <div className="champ">
                  <span className="champ-label">Demander une adresse si le client choisit…</span>
                  {choix.length === 0 && <small className="aide">Saisissez d'abord les choix.</small>}
                  <div className="cases">
                    {choix.map((v) => (
                      <label key={v}>
                        <input type="checkbox" checked={c.adresseSi.includes(v)} onChange={() => basculerAdresse(i, v)} /> {v}
                      </label>
                    ))}
                  </div>
                </div>
              </div>
            )}

            <div className="grille-2">
              <div className="champ">
                <label>
                  <span className="champ-label">Texte d'aide (facultatif)</span>
                  <input type="text" value={c.aide} onChange={(e) => maj(i, { aide: e.target.value })} />
                </label>
              </div>
              {c.type === 'TEXT' && (
                <div className="champ">
                  <label>
                    <span className="champ-label">Hauteur de la zone (1 à 6 lignes)</span>
                    <input
                      type="number"
                      min={1}
                      max={6}
                      value={c.lignes}
                      onChange={(e) => maj(i, { lignes: Math.max(1, Math.min(6, Number(e.target.value) || 1)) })}
                    />
                  </label>
                </div>
              )}
            </div>
          </div>
        );
      })}
      <button type="button" className="btn secondaire petit" onClick={() => onChange([...champs, champVide()])}>
        + Ajouter un champ
      </button>
    </div>
  );
}