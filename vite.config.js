import { defineConfig, loadEnv } from 'vite';
import react from '@vitejs/plugin-react';

// Le navigateur appelle /api/... sur le port 5173 ; Vite transmet la demande au serveur Spring Boot.
// Pour viser un autre serveur, créer un fichier .env à la racine avec la ligne :
//   VITE_PROXY_CIBLE=http://adresse:port
export default defineConfig(({ mode }) => {
  const env = loadEnv(mode, process.cwd(), '');
  const cible = env.VITE_PROXY_CIBLE || 'http://localhost:7090';
  return {
    plugins: [react()],
    server: {
      port: 5173,
      proxy: {
        '/api': {
          target: cible,
          changeOrigin: true,
          // Serveur arrêté : on répond 503 avec une phrase claire (sinon Vite répond 500 sans texte,
          // impossible à distinguer d'un refus du serveur Spring).
          configure: (proxy) => {
            proxy.on('error', (_erreur, _requete, reponse) => {
              if (!reponse || typeof reponse.writeHead !== 'function' || reponse.headersSent) return;
              reponse.writeHead(503, { 'Content-Type': 'application/json' });
              reponse.end(
                JSON.stringify({
                  message:
                    'Le serveur ne répond pas (' + cible + '). Lancez-le : docker-compose up -d postgres serviprox-backend',
                }),
              );
            });
          },
        },
      },
    },
  };
});