import { useMemo, useState } from 'react';
import { api } from './api.js';
import { Alerte, Chargement, Vide, useCharge } from './ui.jsx';
import { DetailCommande, TableauCommandes } from './Commandes.jsx';
import { libellesServices, recentes, serviceDe, serviceParPrestataire } from './adminModel.js';

export default function Litiges() {
  const litiges = useCharge(() => api.litiges(), []);
  const prestataires = useCharge(() => api.prestataires(), []);
  const configs = useCharge(() => api.services(), []);
  const [detail, setDetail] = useState(null);

  const carte = useMemo(() => serviceParPrestataire(prestataires.data), [prestataires.data]);
  const libelles = useMemo(() => libellesServices(configs.data), [configs.data]);
  const liste = useMemo(
    () => recentes(Array.isArray(litiges.data) ? litiges.data : [], Infinity),
    [litiges.data],
  );

  const actualiser = () => {
    litiges.recharger();
    prestataires.recharger();
    configs.recharger();
  };

  return (
    <div className="page">
      <div className="page-entete">
        <div>
          <h1>Litiges</h1>
          <p>Les commandes pour lesquelles un client a signalé un problème. Lecture seule.</p>
        </div>
        <div className="actions">
          <button type="button" className="btn secondaire" onClick={actualiser}>
            Actualiser
          </button>
        </div>
      </div>

      <Alerte type="info" titre="Comment un litige est traité">
        Après la prestation, le client signale un problème : la commande passe en « Litige » et le prestataire est
        prévenu. Le prestataire décide depuis son application : « Résolu » (la commande est clôturée) ou « Remboursé »
        (la commande est annulée). Ici, l'administrateur suit les litiges en cours et peut contacter le client.
      </Alerte>

      {litiges.erreur && <Alerte type="erreur">{litiges.erreur.message}</Alerte>}
      {!litiges.erreur && prestataires.erreur && (
        <Alerte type="attention">
          La liste des prestataires n'a pas pu être chargée : le service de chaque commande n'est pas affiché.
        </Alerte>
      )}

      <div className="carte">
        {litiges.chargement && <Chargement />}
        {!litiges.chargement && !litiges.erreur && liste.length === 0 && <Vide>Aucun litige en cours. 👍</Vide>}
        {liste.length > 0 && (
          <>
            <p className="secondaire-texte compte-resultats" role="status">
              {liste.length} litige{liste.length > 1 ? 's' : ''} en cours
            </p>
            <TableauCommandes commandes={liste} carte={carte} libelles={libelles} onDetail={setDetail} />
          </>
        )}
      </div>

      {detail && (
        <DetailCommande commande={detail} service={serviceDe(detail, carte)} libelles={libelles} onClose={() => setDetail(null)} />
      )}
    </div>
  );
}