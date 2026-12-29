# forge-dashboard — Guide Claude

## Projet

Tableau de bord des orgs CodeFloe de l'écosystème Vidocq (`https://codefloe.com`, Forgejo 17 ; orgs
`Vidocq`, `VidocqTools`, d'autres ajoutées depuis l'UI) : état des projets, PR, runners Actions et
occupation, stats par commiter. Code sur CodeFloe (`VidocqTools/forge-dashboard`), image déployée sur
un VPS derrière Caddy (`forge-dashboard.vidocq.dev`, compose dans `Vidocq/infra`, privé). Codeberg et `forge.vidocq.dev` sont obsolètes.

Spec : `docs/superpowers/specs/` ; plan v2 : `docs/superpowers/plans/2026-11-14-forge-dashboard-v2.md`.

## Choix d'archi actés

- **Runtime** : Vidocq 0.4.0-SNAPSHOT — Vauban CDI Lite (build-time), Foy Servlet, Cyrano MP Rest Client,
  Ravel MP Config, Mansart Data + pool, VDSMLT, Cervantes MP JWT.
- **UI** : Vaadin Flow 25 (mode production), push par WebSocket (`WEBSOCKET_XHR`, Jakarta WebSocket de Foy ;
  en prod, « Websockets Support » activé sur le proxy host NPM), thème Lumo puis `styles/dashboard.css` par
  `@StyleSheet` (classes et parties de grille : constantes de `ui/Theme`, chacune a sa règle — `ThemeTest`), mise
  en page en Java, beans CDI via `ui/cdi/VaubanInstantiator`.
- **Connexion** : OIDC CodeFloe, code + PKCE, par `auth/OidcFilter` (en attendant Jakarta Security,
  vidocq#63) ; `id_token` vérifié par Cervantes ; accès et admin par groupes CodeFloe `org:team`.
- **Données** : boucles de collecte (`collect/`) sur l'API CodeFloe et Sonar, cadences étagées, stockage
  PostgreSQL (VDSMLT `db/migration`), état vivant en mémoire (`live/`) poussé à l'UI via un `ChangeBus`.
- **Runner ↔ job** : Forgejo 17 n'expose pas le runner d'un job ; il est lu dans l'en-tête du log
  (`<html_url>/logs`, Range).
- **Commiters** : humain = auteur git, agents = trailers `Co-Authored-By`.
- **Langues** : en (repli), de, es, fr, it, nl, pl ; textes dans `i18n/messages*.properties` lus par `i18n/Messages` (pas de
  `ResourceBundle`) ; langue du navigateur ou choix de l'avatar (`user_pref.language`) ; les vues prennent leur
  `Messages` à la construction (`ui/Texts.current()`), les modèles le reçoivent en paramètre.

## Packages (`io.vidocq.tools.dashboard`)

| Package | Rôle |
|---|---|
| `forge`, `forge/cyrano` | Port `ForgeApi` et clients Cyrano CodeFloe (API + pages web pour les logs) |
| `sonar`, `sonar/cyrano` | Port Sonar et client |
| `domain` | Règles pures : classification des commits, occupation, en-tête de log… |
| `security` | Scans de sécurité : portage de `status.py` du dépôt des scans, couverture par profil (onglet Sécurité) |
| `collect` | Boucles de collecte, backoff, ordonnanceur, admin des orgs |
| `live` | Snapshots en mémoire et `ChangeBus` |
| `store` | Entités et repositories Mansart, requêtes de stats |
| `auth` | OIDC, session, groupes |
| `ui`, `ui/model`, `ui/cdi` | Vues Vaadin, modèles de vue purs (testés sans Vaadin), instanciateur CDI |
| `config` | Alias et bots des commiters |
| `i18n` | Langues de l'interface et leurs textes (`Messages`) |
| `web` | `/healthz` |

## Convention écosystème (héritée du parent `vidocq/CLAUDE.md`)

- **JPMS strict** — `module-info.java` propre, `exports` minimaux, `opens` seulement quand Mansart, Vaadin
  ou Vidocq le demandent
- **Génération de code statique** — pas de réflexion runtime quand on peut générer
- **Peu de dépendances externes** — Jakarta/MicroProfile, Vaadin, JDK 25
- **TDD obligatoire** — rouge → vert → refactor
- **Virtual Threads** pour l'I/O
- **Pas de secret commité** — tokens et secret OIDC en variables (Portainer, `~/.config/vidocq/tokens.env`
  en local), jamais dans les fixtures

## Configuration runtime

Voir le tableau du README. L'essentiel : `FORGEJO_TOKEN`, `OIDC_CLIENT_ID`, `OIDC_CLIENT_SECRET`,
`DASHBOARD_PUBLIC_URL`, `DB_URL/DB_USER/DB_PASSWORD`, `DASHBOARD_PORT`. En local : `CODEFLOE_BOT_TOKEN`, `SONAR_USER_TOKEN`,
`DASHBOARD_OIDC_CLIENT_ID/SECRET` de `tokens.env`.

## Endpoints

| Path | Réponse |
|---|---|
| `/` | UI Vaadin (login CodeFloe requis) |
| `/oauth2/callback`, `/oauth2/logout` | Flux OIDC |
| `/healthz` | `OK`, sans login |

## Build & run

```sh
sdk env
./mvnw -ntp clean verify                                   # Docker requis (PostgreSQL des dev services)
./mvnw -ntp -pl forge-dashboard-app clean vidocq:dev -Dvidocq.dev.hotReload=false   # tests en continu, base à part
./mvnw -ntp -U clean package -DskipTests && docker build -t forge-dashboard:dev .
```

Toujours `clean` : jdtls réécrit `target/classes` et perd les services générés (Cyrano, Mansart).

## Docker / CI

- `Dockerfile` : `bellsoft/liberica-openjre-debian:25`, distribution `target/forge-dashboard-app-*/`,
  utilisateur non-root, healthcheck `/healthz`.
- `docker-compose.yml` : base pour le local, `forge-dashboard` + `postgres:17` (réseaux `dashboard-internal` et
  `reverseproxy_default`). `compose.local.yml` (non commité) pour la lancer en local.
- `.forgejo/workflows/build-deploy.yml` : runner `vidocq-dind` + catthehacker + détection `DOCKER_HOST`,
  `./mvnw verify` (les tests conditionnent l'image), push
  `registry.vidocq.dev/vidocq-tools/forge-dashboard:0.2.0-SNAPSHOT` et `main-<sha7>`. Le serveur tire l'image toutes les 5 minutes ;
  la CI n'appelle rien.
- Déploiement et push : uniquement avec l'accord explicite de l'utilisateur.
