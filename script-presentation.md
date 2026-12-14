# Stranger2Friend — scénario d’exécution animé

Le livrable principal est [presentation.html](presentation.html), un simulateur interactif piloté par les méthodes et les données trouvées dans le dépôt. Les paquets animés sont schématiques : ce n’est pas une capture en direct des processus.

## Commandes du simulateur

- **Vue architecture** : carte des modules, entrées, périmètre non actif et repères du sujet DAR.
- **Simulation détaillée** : parcourir les appels, méthodes, fichiers, données transmises et résultats.
- **▶ / pause**, **⟨ précédent**, **⟩ suivant**, **↺ rejouer** ; cliquer sur un numéro dans la timeline pour aller directement à une étape.
- Régler la vitesse avec le curseur. **Espace** lecture/pause, **← / →** précédent/suivant, **O** architecture, **S** simulation, **R** rejouer.
- Cliquer sur le chemin d’un fichier Java le copie dans le presse-papiers.

## Texte oral — environ 2 min 40

Bonjour. Cette simulation suit une inscription, une rencontre texte et le premier message avec deux navigateurs. Les étapes sont reliées aux classes et aux méthodes du projet.

Le démarrage commence par `RmiServerBootstrap`. Il construit les services Profil, Matchmaking et Amis, crée le registre RMI sur 1099, exporte les objets sur 1100 et publie leurs noms. `GatewayBootstrap` démarre ensuite Spark sur 8080 ; `ApiClientRmi` fait le lookup des interfaces. Enfin, Vite sert React sur 5173. `common` fournit les contrats RMI et les DTO partagés ; ce module n’est pas un serveur intermédiaire.

Dans `Onboarding`, l’utilisateur vérifie d’abord son pseudo. La route HTTP appelle `ProfileService.checkNickname`. À la soumission, `ApiRoutes` transforme le JSON en `Profile` puis appelle `ProfileService.register` par RMI. `ProfileServiceImpl` valide les champs, vérifie l’unicité et crée un identifiant et un jeton conservés en mémoire. La réponse `RegistrationResult` revient en JSON ; React la range dans `s2f.auth` et ouvre le WebSocket. Le serveur vérifie le jeton avec `getUserIdByToken`.

Quand A choisit le chat, `useCommunity.search` envoie `/api/matchmaking/search`. `MatchmakingServiceImpl.findStranger` met A dans la file. B répète l’action ; le serveur associe les deux profils, crée une session et renvoie un `MatchResult`. La passerelle enregistre la paire et envoie `match.found`. A reçoit l’événement WebSocket ; B reçoit la réponse HTTP et/ou l’événement. `acceptMatch` ouvre `Chat` dans les deux interfaces.

Enfin, `Chat.submit` envoie une trame `chat.send`. `GatewayWebSocket` vérifie que l’émetteur appartient à la session puis relaie `chat.message` aux deux clients. `useCommunity` vérifie la conversation, fusionne le message et React affiche la bulle. Ce message à un inconnu ne passe ni par RMI ni par une base de données. Merci.

## Parcours technique détaillé

### Démarrage

1. `server/src/main/java/server/rmi/RmiServerBootstrap.java` — `main()` appelle `start()` ; crée le registre `1099`, construit les trois services, exporte les objets sur `1100`, puis fait `rebind` des noms `s2f/ProfileService`, `s2f/MatchmakingService` et `s2f/FriendService`.
2. `gateway/src/main/java/gateway/GatewayBootstrap.java` — configure Spark sur `8080`, lance `ApiClientRmi.connect()`, enregistre `/ws` et les routes, initialise Spark.
3. `gateway/src/main/java/gateway/net/ApiClientRmi.java` — `LocateRegistry.getRegistry()` puis `lookup()` des stubs RMI.
4. `frontend/src/main.jsx` — monte `<App />`. `frontend/vite.config.js` sert le front sur `5173` et proxifie `/api` et `/ws` vers `8080`.

### Inscription et session

1. `frontend/src/Onboarding.jsx` vérifie le pseudo par `GET /api/auth/nickname/:nick`, puis appelle `register(...)` à l’envoi.
2. `frontend/src/useCommunity.js` → `register(profile)` → `api.js` transforme le profil en JSON.
3. `gateway/rest/ApiRoutes.java` reçoit `POST /api/auth/register`, construit `common.dto.Profile` et appelle `ProfileService.register(profile)`.
4. `server/rmi/ProfileServiceImpl.java` vérifie pseudo (3–18 caractères), prénom/nom, tags (maximum 6), unicité insensible à la casse ; produit un `userId` et un `token` ; remplit des `ConcurrentHashMap`.
5. `RegistrationResult` revient par RMI ; `ApiRoutes` renvoie HTTP 201 avec `userId` et `token`.
6. `useCommunity.register` met ces valeurs dans `localStorage` sous `s2f.auth`. L’effet React appelle `socketFor(userId, token)`.
7. `GatewayWebSocket.onConnect()` vérifie le jeton via `ProfileService.getUserIdByToken`, associe la socket et diffuse la présence.

### Matchmaking texte à deux utilisateurs

1. `frontend/src/Dashboard.jsx` appelle `app.search("chat")`.
2. `frontend/src/useCommunity.js` affiche la vue de recherche puis envoie `POST /api/matchmaking/search` avec `{mode:"chat"}`.
3. `ApiRoutes` exige un WebSocket en ligne et appelle `MatchmakingService.findStranger(userId, MatchMode.CHAT)`.
4. Premier utilisateur : `MatchmakingServiceImpl` ajoute l’utilisateur à `chatQueue` et renvoie `MatchResult.WAITING`.
5. Second utilisateur : sous `matchLock`, le serveur retire le premier de la file, crée un `sessionId`, calcule un score à partir des tags et enregistre les deux `MatchResult` ainsi que `SessionPartners`.
6. `ApiRoutes` enregistre la paire dans le routeur `GatewayWebSocket`, prépare les données de chaque partenaire, envoie `match.found` aux deux sockets et renvoie la réponse HTTP au client demandeur. L’ordre d’arrivée HTTP/WebSocket peut varier ; `acceptMatch` ignore l’ouverture en double de la même session.
7. `useCommunity.acceptMatch` renseigne la conversation et passe `view` à `conversation` ; `App.jsx` affiche `Chat.jsx`.

### Premier message à un inconnu

1. `Chat.jsx` appelle `app.send("chat.send", {scope, targetId, text})`.
2. `useCommunity.send` sérialise `{type,payload}` en JSON et l’envoie sur la socket.
3. `GatewayWebSocket.onMessage()` identifie l’utilisateur par la session socket, vérifie l’appartenance à la paire avec `partner(sender, sessionId)`, puis transmet `chat.message` au partenaire et l’écho à l’expéditeur.
4. Pour un message à un inconnu, il n’y a pas d’appel RMI ni d’écriture d’historique. Pour un ami, la passerelle passe aussi par `FriendService.sendMessage(ChatMessage)` et l’historique est conservé en mémoire.
5. `useCommunity` vérifie `belongsToConversation`, appelle `mergeMessages`, met `messages` à jour ; `Chat.jsx` rend les bulles avec `app.messages.map(...)`.

## Carte des composants et fichiers

| Partie | Fichiers principaux | Fonction dans l’exécution |
|---|---|---|
| `common` | `remote/ProfileService.java`, `MatchmakingService.java`, `FriendService.java` | Contrats distants qui étendent `Remote` |
| `common` | `dto/Profile.java`, `RegistrationResult.java`, `MatchResult.java`, `ChatMessage.java`, `FriendProfile.java`, `FriendRequestInfo.java`, autres DTO | Objets sérialisables échangés entre modules |
| `common` | `exception/*`, `config/AppConfig.java`, `net/Packet.java`, `net/PacketType.java` | Erreurs, configuration et modèle d’enveloppe TCP |
| `server` | `RmiServerBootstrap.java`, `ProfileServiceImpl.java`, `MatchmakingServiceImpl.java`, `FriendServiceImpl.java` | Registre RMI et logique métier en mémoire |
| `gateway` | `GatewayBootstrap.java`, `ApiClientRmi.java`, `ApiRoutes.java`, `GatewayWebSocket.java` | HTTP/JSON, lookup RMI, authentification et événements temps réel |
| `frontend` | `main.jsx`, `App.jsx`, `Onboarding.jsx`, `Dashboard.jsx`, `Chat.jsx`, `useCommunity.js`, `api.js`, `useVideoCall.js` | Écrans et orchestration navigateur |
| `client` | `RmiClient.java`, `RmiSmokeClient.java`, `client/src/main/java/client/jndi/JndiLocator.java` | Client RMI/diagnostic Java, distinct du navigateur React |

Les quatre modules Maven sont `common`, `server`, `client` et `gateway`. Le front React/Vite est un client séparé de ces modules. `RmiSmokeClient.main()`, `JndiLocator.main()` et `JmsContextFactory.main()` sont des points d’entrée de diagnostic ; la séquence principale lancée par le README utilise `RmiServerBootstrap.main()`, `GatewayBootstrap.main()` et le serveur Vite.

### Inventaire Java et configuration découverts

- `common.config` : `AppConfig`.
- `common.dto` : `ChatMessage`, `FriendProfile`, `FriendRequestInfo`, `MatchMode`, `MatchRequest`, `MatchResponse`, `MatchResult`, `MessageScope`, `NicknameAvailabilityResult`, `Profile`, `RegistrationResult`.
- `common.exception` : `InvalidRemoteRequestException`, `RequestExpiredException`.
- `common.net` : `Packet`, `PacketType` (déclarés, sans appel dans le scénario courant).
- `common.remote` : `ProfileService`, `MatchmakingService`, `FriendService`, ainsi que `MatchmakingRemote` et `FriendRemote` pour l’interface client historique.
- `gateway` : `GatewayBootstrap`; sous-packages `net/ApiClientRmi`, `rest/ApiRoutes`, `ws/GatewayWebSocket`.
- `server.rmi` : `RmiServerBootstrap`, `ProfileServiceImpl`, `MatchmakingServiceImpl`, `FriendServiceImpl`. `server.jms` : `JmsContextFactory`.
- `client.net` : `RmiClient`, `RmiSmokeClient`. `client.jndi` : `JndiLocator`.
- `tests/java/RegressionTests.java` : point d’entrée de régressions Java. Le projet a aussi `frontend/tests/api.test.js`, `frontend/tests/community.test.js`, `tests/browser.mjs` et `scripts/check-java.ps1`.
- Configuration/build : POM parent et POM des quatre modules, `common/.../app.properties`, `common/.../gateway-frame.schema.json`, `client/src/main/resources/jndi.properties`, `docker-compose.yml`, `frontend/package.json`, `frontend/vite.config.js`.

Le nombre recensé est de 36 fichiers `.java`, en comptant tests, diagnostics et copies situées hors des racines Maven habituelles. Le simulateur montre les chemins actifs `src/main`; les dossiers de dépendances et artefacts construits ne sont pas traités comme logique applicative.

### Maven, dépendances et autres configurations

- Le `pom.xml` parent compile les modules `common`, `server`, `client` et `gateway`, en ciblant Java 8. `server/pom.xml` déclare `server.rmi.RmiServerBootstrap` comme main de démarrage ; `gateway/pom.xml` déclare `gateway.GatewayBootstrap`. `client/pom.xml` fournit les clients/outils, sans main de service web.
- Dépendances remarquables : Spark et Gson dans `gateway`, ActiveMQ dans `server` et `client`, FlatLaf dans `client`, H2 déclaré dans le build mais sans usage JDBC détecté.
- `common/src/main/resources/config/app.properties` regroupe hôte et ports RMI, gateway et ActiveMQ, ainsi que quelques paramètres TCP/JNDI.
- `docker-compose.yml` ne démarre que le broker ActiveMQ, ses ports `61616` et `8161`, et le volume `activemq-data` ; ce service est optionnel pour le navigateur.
- `common/src/main/resources/schema/gateway-frame.schema.json` décrit une enveloppe de trame. La passerelle parse les frames avec Gson ; aucun branchement au validateur JSON Schema n’est présent dans le flux lu.
- `README.md` donne les commandes du scénario web ; `COPY-TO-ANOTHER-PC.md` décrit le lancement LAN ; `AUDIT.md` documente des contrôles antérieurs.

### API exposée par `ApiRoutes`

- `GET /api/auth/nickname/:nick` et `POST /api/auth/register`
- `POST /api/matchmaking/search` et `POST /api/matchmaking/skip`
- `GET /api/friends` et `GET /api/friends/:id/messages`
- `POST /api/friends/request`, `/api/friends/respond`, `/api/friends/request/:id/hold`, `/api/friends/:id/pin`
- `DELETE /api/friends/:id`, `POST /api/report`, `GET /api/stats`
- `GET /ws` est le handshake WebSocket ; les trames actives comprennent notamment `chat.send`, `chat.typing`, `match.found`, `chat.message`, `friend.request`, `presence.count`, `peer.left` et `video.signal`.

## Périmètre et éléments découverts hors chemin actif

- `server/src/main/java/server/jms/JmsContextFactory.java` et `client/src/main/java/client/jndi/JndiLocator.java` préparent les lookups JNDI (`ConnectionFactory`, queues dynamiques, topic de présence), l’ouverture JMS et le failover ActiveMQ ; ils ont des diagnostics, mais ne sont pas appelés par `GatewayBootstrap` dans le flux web.
- `client/src/main/resources/jndi.properties` et `docker-compose.yml` configurent ActiveMQ (`61616`, console `8161`, volume). ActiveMQ n’est pas requis pour le scénario web.
- Il existe aussi des copies différentes sous `server/jms/` et `client/jndi/`, hors chemins Maven standard `src/main` ; l’exécution Maven utilise les fichiers sous `src/main/java` et `src/main/resources`.
- `common.net.Packet` et `PacketType` ne sont référencés par aucun appel du flux actif. `tcp.port=5000` est configuré, mais aucun `ServerSocket` Java n’est démarré.
- H2 est une dépendance Maven, mais aucune connexion JDBC ou base active n’a été trouvée. Les profils, jetons, relations et historiques sont volatils.
- `useVideoCall.js` met en place `RTCPeerConnection` ; le WebSocket relaie la signalisation, tandis que les médias passent via WebRTC entre navigateurs. La vidéo distante demande HTTPS et dépend du réseau/STUN/TURN.
- Le module `common/src/main/resources/schema/gateway-frame.schema.json` décrit des trames possibles ; la passerelle actuelle parse les messages avec Gson et ne valide pas ce schéma.

## Repères du PDF conservés dans la vue architecture

- Travail en binôme ; JDK ≥ 1.8 ; Eclipse, IntelliJ IDEA ou VS Code ; Git/GitHub.
- Livrables : vidéo de 2–3 minutes et lien GitHub de l’application dans une archive.
- Calendrier fourni : suivi du 23 novembre au 5 décembre ; entretiens pendant la semaine du 30 novembre ; dépôt le 6 décembre à 23 h 59 ; pairs du 7 décembre à 08 h 15 au 10 décembre à 23 h 59.
- Technologies à choisir : au moins deux parmi Socket TCP/UDP, RMI, JNDI, CORBA, JMS. Le PDF donne les idées Chat (TCP/JMS Topic/JNDI), réservation (RMI/JMS), monitoring (UDP/CORBA) et jeu multi-utilisateurs (TCP/RMI/JMS).
- Barème : sujet 3 ; développement 15 (technologies 10, interface 3, qualité 2) ; gestion de projet 5 (commits 2, README 2, contribution équilibrée 1) ; capsule 5 (clarté/démo 2, architecture/choix 2, délai 1) ; entretien 5 (réponses 2, maîtrise 2, présence 1) ; pairs 5 ; distinction 2.
- Distinction : plus de deux technologies, CORBA interopérable avec un langage non Java, ou fonctionnalité avancée (API externe, SSL, Docker).

## Exécution réelle pour une démonstration

Après `mvn install` à la racine, lancer dans trois terminaux :

```powershell
mvn -pl server exec:java
```

```powershell
mvn -pl gateway exec:java
```

```powershell
cd frontend
npm ci
npm run dev
```

Ouvrir **http://localhost:5173** dans deux profils navigateur distincts. Le simulateur s’ouvre localement en ouvrant `presentation.html`.
