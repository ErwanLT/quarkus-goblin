# Cahier des charges : Goblin, extension Quarkus de chaos engineering

## Contexte

L'écosystème Quarkus dispose de mécanismes de protection contre les pannes (MicroProfile Fault Tolerance, timeouts réactifs Mutiny, sondes de santé), mais d'aucun outil pour provoquer ces pannes et vérifier que les protections tiennent réellement. Spring Boot a `chaos-monkey-spring-boot` (codecentric) depuis 2017. Rien d'équivalent n'existe dans le Quarkiverse à ce jour.

Deux contraintes fixées dès le départ, non négociables :

1. **Dev mode uniquement.** Pas de mode prod, pas de toggle runtime à sécuriser en prod : le chaos n'existe que dans `quarkus:dev`. En dehors de ce mode, l'extension doit être invisible, pas juste désactivée.
2. **Zéro modification du code applicatif.** Pas d'annotation à poser sur les endpoints, pas de `@ChaosLatency` à semer dans le code. L'instrumentation doit être automatique et pilotée entièrement par configuration.

## Nommage

Nom retenu : **Goblin**. Repo Quarkiverse à terme : `quarkus-goblin` (convention Quarkiverse : `quarkus-<projet>`). "Chaos" reste dans la description plutôt que dans le nom, il devient redondant une fois l'esprit du projet connu (Chaos Monkey, Gremlin, Chaos Toolkit).

Deux options considérées :

- **`chaos-gremlin(s)`, écarté.** Double collision : un projet `dvnc0/chaos-gremlin` existe déjà sur GitHub (outil de chaos testing PHP), et "Gremlin" est surtout le nom d'une plateforme commerciale de chaos engineering bien installée ("Failure as a Service"). Pas un obstacle juridique bloquant pour un projet open source, mais confusion de recherche garantie et un nom qui évoque un produit commercial existant plutôt qu'une identité propre.
- **`Goblin`, retenu.** Aucune collision comparable identifiée. Cohérent avec le reste de l'univers narratif déjà construit (`la-taverne-en-flammes`, le grimoire de la guilde, les aventuriers) : un gobelin de chaos qui traîne dans les couloirs d'une extension Quarkus s'inscrit dans la continuité plutôt que d'être un nom générique plaqué dessus.

## Objectif

Permettre à un développeur d'injecter latence, exceptions et échecs de dépendances dans une application Quarkus en cours de développement, sans toucher au code source, pour vérifier que les mécanismes de résilience déclarés (timeouts, retries, fallbacks, sondes de santé) réagissent comme prévu.

## Prérequis techniques

- **Java 25 minimum.**
- **Quarkus 3.38.x minimum.**

Projet greenfield, sans historique à maintenir : pas de contrainte de compatibilité descendante à porter. Ces planchers de version doivent être vérifiés au build (échec explicite si le JDK ou la version de Quarkus du projet consommateur sont en dessous), pas seulement documentés dans le README.

## Principe d'architecture : pourquoi "zéro annotation" est faisable

Contrairement à Spring, qui pose ses assauts via des proxies AOP à l'exécution, une extension Quarkus fonctionne au build time. C'est cette différence qui rend le "zéro code" possible sans sacrifier la précision du ciblage :

- Au build, l'extension indexe le bytecode via Jandex et repère les endpoints JAX-RS/RESTEasy Reactive, les méthodes de beans CDI, et éventuellement les canaux SmallRye Reactive Messaging.
- Elle utilise `AnnotationsTransformerBuildItem` pour déclarer, de façon synthétique, qu'une méthode candidate se comporte comme si elle portait une interception chaos, sans que cette annotation existe dans le code source du développeur.
- Le ciblage (quels packages, quels endpoints, quelles méthodes sont éligibles au chaos) se fait entièrement par configuration (`application.properties` ou un fichier dédié `chaos.yml`), avec des règles d'inclusion/exclusion par expression de chemin ou de package.

C'est le même principe que l'auto-instrumentation utilisée par des extensions comme `quarkus-opentelemetry` : le développeur n'écrit rien, l'extension observe et enrichit à sa place.

## Périmètre fonctionnel (V1)

**Types d'assauts :**
- Latence artificielle (plage min/max configurable)
- Exception levée avant l'exécution de la méthode ciblée
- Réponse HTTP forcée à un statut donné (503, 500) sans exécuter la méthode
- Dégradation d'une dépendance externe simulée (utile pour tester `@Fallback`/`@Retry` sans dépendre d'un vrai service distant)

**Ciblage :**
- Par défaut : tous les endpoints REST exposés par l'application
- Configurable : inclusion/exclusion par package, par annotation existante (par exemple exclure tout ce qui porte déjà `@Timeout`, pour ne pas fausser des tests qui portent sur autre chose), par taux (pourcentage de requêtes touchées, à la manière du `level` de Chaos Monkey Spring)

**Pilotage :**
- Configuration statique au démarrage (`application.properties`)
- Panneau dans la Dev UI de Quarkus pour activer/désactiver le chaos à chaud, régler les taux et les types d'assauts en cours de session, et visualiser les assauts déclenchés en temps réel (historique, méthode touchée, type d'assaut). C'est l'endroit naturel : le développeur y est déjà pour ses health checks.

## Garde-fous

- **Absence physique en dehors du dev mode**, pas juste désactivation logique. Le `BuildStep` qui instrumente le bytecode ne doit s'exécuter que si `quarkus.profile=dev` (ou équivalent `LaunchMode.DEVELOPMENT`) : en profil prod ou test, aucun artefact de l'extension ne doit être tissé dans le jar final. Vérifiable par un test qui décompile le jar packagé en prod et constate l'absence de toute interception chaos.
- Aucune activation possible via une variable d'environnement runtime en prod, justement pour éviter la classe de bug "quelqu'un a oublié de désactiver le flag avant de déployer" que Spring doit gérer avec ses profils applicatifs.
- Un log explicite au démarrage quand le chaos est actif, pour qu'il ne passe jamais inaperçu même en dev (`WARN : chaos engineering actif, X% des requêtes REST sont sujettes à assaut`).

## Non-objectifs (hors périmètre V1)

- Chaos au niveau infrastructure (kill de pod, partition réseau) : c'est le terrain de Chaos Mesh, Litmus, Pumba, pas celui de cette extension. Elle reste au niveau applicatif.
- Chaos en environnement de staging ou prod : peut faire l'objet d'une V2 si la demande existe, avec un modèle de garde-fous entièrement différent (opt-in explicite, fenêtre de temps bornée, audit trail). Ne pas mélanger les deux modèles de sécurité dans une seule V1.
- Compilation native : à vérifier séparément une fois le mécanisme de base validé en JVM ; les build steps Quarkus fonctionnent normalement en mode natif, mais l'instrumentation bytecode dynamique doit être testée spécifiquement sous GraalVM.

## Compatibilité avec l'existant

L'extension doit coexister proprement avec MicroProfile Fault Tolerance : le cas d'usage central est justement de vérifier qu'un endpoint protégé par `@Timeout`/`@Fallback` réagit bien quand le chaos y injecte une latence ou une exception. Le mécanisme d'exclusion par annotation existante (voir ciblage) sert aussi à isoler les tests : chaos sur les dépendances externes non protégées, pas de double interception sur ce qui l'est déjà.

## Structure du projet

Découpage en quatre modules, structure standard d'une extension Quarkiverse plus une couche propre au fonctionnement build-time/runtime de Quarkus :

```
quarkus-goblin/
├── deployment/          # BuildSteps, indexation Jandex, AnnotationsTransformerBuildItem, garde-fou dev-mode-only
├── runtime/             # Moteur de sélection d'assaut, config, composant Dev UI
├── integration-tests/   # Appli Quarkus de test qui consomme l'extension en conditions réelles
└── docs/                # Site Quarkiverse (asciidoc)
```

**`deployment` et `runtime` plutôt qu'un `core` unique.** Ce n'est pas qu'une question de nom : le code `deployment` tourne uniquement au build (les `BuildStep`, l'indexation Jandex, la génération des transformateurs) et n'est jamais présent dans l'artefact final. Le code `runtime` est celui qui s'exécute réellement dans l'application packagée. Un `core` unique mélangerait les deux, ce qui casserait typiquement soit le classloading Quarkus, soit la compilation native (le code build-time ne doit pas fuiter dans le jar). C'est la structure qu'impose de facto toute extension Quarkiverse.

**`integration-tests` plutôt qu'un simple `test`.** Dans l'écosystème Quarkus, ce module est conventionnellement une vraie application Quarkus qui dépend de l'extension comme le ferait un utilisateur final, pas une suite de tests unitaires classique. Il sert notamment à vérifier concrètement le garde-fou "absent du jar en prod" en inspectant un artefact réellement packagé, plutôt qu'en mockant le build.

**`docs` dès le départ**, vu l'objectif de publication Quarkiverse : la documentation y est un module à part entière (site généré), pas seulement un README.

Candidat naturel pour le Quarkiverse Hub une fois le MVP stabilisé, sous le nom `quarkus-goblin`.

## Jalons proposés

1. **Preuve de concept** : instrumentation automatique d'un seul type d'assaut (latence) sur les endpoints REST, sans Dev UI, configuration minimale. Objectif : valider que `AnnotationsTransformerBuildItem` permet bien le ciblage sans annotation dans le code.
2. **MVP** : les quatre types d'assauts, ciblage par package/taux, garde-fou dev-mode-only vérifié par test.
3. **Dev UI** : panneau de contrôle et historique des assauts.
4. **Publication Quarkiverse** : documentation, README, exemples, proposition d'extension sur le repo Quarkus.

## Risques identifiés

- Jandex peut ne pas indexer certaines classes générées dynamiquement (proxies CDI, classes RESTEasy Reactive générées) : à vérifier tôt que les endpoints réels sont bien visibles à l'indexation, pas seulement les interfaces.
- Le réglage fin du ciblage (packages, taux, exclusions) est ce qui différenciera l'outil d'un simple gadget : à ne pas sous-investir au profit des seuls types d'assauts.
- Risque de confusion avec les mécanismes de test existants (`@QuarkusTest`, Dev Services) si le vocabulaire de configuration se recoupe : nommer clairement le préfixe de configuration (`quarkus.goblin.*`) pour éviter toute ambiguïté.