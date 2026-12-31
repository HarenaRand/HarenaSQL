# Phase 1 — Rapport de la partie 1

Date : 31 décembre 2026

Branche de développement : `storage-phase-1`

## Périmètre livré

Cette partie couvre les étapes **1 à 4 du plan révisé en sept étapes**, proposé lors de la discussion :

1. Contrats et format binaire.
2. Pages à slots en mémoire.
3. Schéma et codec de tuples.
4. Accès disque avec `DiskManager`.

Le plan révisé place donc le codec avant le gestionnaire de disque, contrairement à la numérotation initiale de `Phase 1.md`. Le cache `BufferPoolManager` et `HeapTable` restent prévus pour la partie 2, puis la validation globale pour la partie 3. Les tests livrés ici valident les composants de la partie 1 ; ils ne remplacent pas cette future validation globale.

La nouvelle couche se trouve dans `src/myobjects/storage/`. Elle est indépendante des requêtes SQL, de la génération de classes et des fichiers texte existants. Aucun README, fichier du moteur SQL ou fichier de données existant n'a été modifié. Aucune migration automatique n'est exécutée.

## 1. Contrats et identifiants

- Compatibilité conservée avec Java 8 ; les objets immuables sont des classes classiques.
- Pages de **4 096 octets**, version de format **1**, ordre des octets **BIG_ENDIAN**.
- `PageId(fileId, pageNumber)` identifie une page dans un fichier précis.
- `RecordId(PageId, slotId)` identifie un enregistrement physique.
- Les identifiants disposent de `equals`, `hashCode` et `toString` ; ils peuvent servir de clés du futur cache.
- Les valeurs négatives sont refusées. `INVALID_PAGE_ID = -1` reste une constante sentinelle, pas une adresse valide.
- La page 0 est réservée aux métadonnées ; les pages de données commencent à 1.

Le numéro de fichier est attribué par l'appelant et enregistré dans l'en-tête. Le futur registre partagé devra garantir son unicité entre les tables ouvertes. Le gestionnaire livré ici possède un fichier de table à la fois.

## 2. Pages à slots

`SlottedPage` gère les opérations en mémoire. Son format est le suivant, les positions étant relatives au début de la page :

| Position | Taille | Contenu |
| --- | --- | --- |
| 0 | 4 octets | Signature `HSPG` |
| 4 | 4 octets | Version du format |
| 8 | 4 octets | Identifiant du fichier |
| 12 | 4 octets | Numéro de la page |
| 16 | 4 octets | Nombre de slots, suppressions comprises |
| 20 | 4 octets | Début de la zone allouée aux enregistrements |
| 24 | 4 octets | Nombre d'enregistrements vivants |
| 28 | 4 octets | Drapeaux réservés, à zéro en version 1 |
| 32 et suivantes | 8 octets par slot | Position et longueur de l'enregistrement |
| Fin de page, vers les adresses décroissantes | Variable | Octets des enregistrements |

Un slot supprimé est représenté par une position `0` et une longueur `-1`. Les slots supprimés ne sont pas recyclés dans cette version : une nouvelle insertion reçoit un nouveau numéro, et un ancien `RecordId` supprimé reste invalide. Ce choix simplifie la stabilité des identifiants ; les entrées supprimées continuent donc d'occuper de la place dans le répertoire.

Opérations disponibles :

- `create`, `fromBytes`, `toBytes` : création, chargement validé et export par copie.
- `insert`, `read`, `delete`, `update` : manipulation d'enregistrements bruts.
- `compact` : récupération des trous dans la zone de données.
- `getRecordIds`, `getLiveCount`, `getSlotCount` : parcours des adresses vivantes et comptage.
- `getContiguousFreeSpace`, `getTotalFreeSpace` : distinction entre espace immédiatement disponible et espace après compaction, avant le coût éventuel d'un nouveau slot.

Une insertion tient compte des huit octets nécessaires à son nouveau slot. Elle compacte la page si l'espace total suffit, mais que l'espace contigu est insuffisant. Une mise à jour reconstruit la zone des enregistrements sans modifier leurs numéros de slots. Si la nouvelle valeur ne tient pas, une `PageFullException` est levée avant toute modification.

La capacité maximale d'un premier enregistrement est de **4 056 octets**, codec compris. Les enregistrements vides et les enregistrements dépassant la capacité d'une page sont refusés. Les débordements sur plusieurs pages et le déplacement automatique d'une ligne ne font pas partie de cette livraison.

Le chargement vérifie les signatures, la version, les identifiants, les limites des zones, le nombre d'enregistrements vivants et l'absence de chevauchement entre les enregistrements. Les données fournies et retournées sont copiées pour éviter une modification indirecte de la page. Une instance mutable doit être protégée par son futur propriétaire lorsqu'elle est partagée entre threads.

## 3. Schéma et codec de tuples

`Schema` conserve une liste ordonnée et immuable de `Column`. Les noms doivent être des identifiants simples, uniques dans le schéma. Le nombre de colonnes est compris entre 1 et 256. Le format ne dépend pas de l'ordre des champs renvoyés par la réflexion Java.

`Tuple` contient des valeurs immuables et protège son tableau interne par copie. Toutes les colonnes sont nullable dans cette première version.

| Type de stockage | Valeur Java | Encodage non nul |
| --- | --- | --- |
| `INT` | `Integer` | Entier signé de 4 octets |
| `DOUBLE` | `Double` | IEEE 754 sur 8 octets ; représentation canonique des NaN |
| `STRING` | `String` | Longueur signée sur 4 octets, suivie des octets UTF-8 |
| `DATE` | `LocalDate` | Nombre signé de jours depuis le 1er janvier 1970, sur 8 octets |

Le tuple commence par un bitmap de nullité de `ceil(nombreColonnes / 8)` octets. Le bit de poids faible correspond à la première colonne de chaque groupe de huit ; un bit à `1` signifie `NULL`. Aucune charge utile n'est écrite pour une valeur nulle. `NULL`, la chaîne vide et la chaîne littérale `"null"` restent distincts.

`TupleCodec.encodedSize` retourne la taille exacte, en octets, après validation des types. L'encodage UTF-8 est strict : un caractère Unicode invalide ou une séquence d'octets mal formée est refusé. Le décodage refuse aussi les données tronquées, les longueurs impossibles, les bits inutilisés non nuls et les octets surnuméraires.

Les dates sont indépendantes du fuseau horaire. Une conversion explicite depuis les anciennes valeurs `java.util.Date` sera nécessaire lors du raccordement ou de la migration. L'ajout de types comme `BIGINT` et `BOOLEAN`, ainsi que la sémantique SQL de `NULL`, est différé.

## 4. Gestionnaire de disque

`DiskManager` fournit `create`, `open`, `allocatePage`, `readPage`, `writePage`, `force`, `getPageCount` et `close`. Il implémente `AutoCloseable`.

La page 0 rend le fichier reconnaissable et conserve son schéma :

| Position | Taille | Contenu |
| --- | --- | --- |
| 0 | 8 octets | Signature ASCII `HARENA01` |
| 8 | 4 octets | Version |
| 12 | 4 octets | Taille des pages |
| 16 | 4 octets | Identifiant du fichier |
| 20 | 4 octets | Longueur du schéma encodé |
| 24 | 8 octets | Réservés, à zéro |
| 32 et suivantes | Variable | Nombre de colonnes, puis type, longueur et nom UTF-8 de chaque colonne |

Les octets restants de cette page sont à zéro. Les codes des types sont explicites (`INT=1`, `DOUBLE=2`, `STRING=3`, `DATE=4`) et ne dépendent pas de la position des éléments de l'énumération.

Garanties de fonctionnement :

- Une création utilise `CREATE_NEW` : un fichier existant n'est jamais remplacé.
- L'ouverture reconnaît le format et restaure le schéma ; elle refuse les anciens fichiers texte, les versions inconnues et les longueurs de fichier incohérentes.
- Les accès utilisent `FileChannel` avec une position explicite et un calcul d'offset en `long` : `pageNumber × 4096`.
- Les lectures et écritures bouclent jusqu'au transfert complet ; une lecture incomplète produit une erreur.
- L'allocation ajoute une page vide déjà initialisée. Après réouverture, elle reprend après la dernière page existante.
- Une page non allouée, une page d'un autre fichier ou une page structurellement invalide est refusée.
- Le tableau de destination d'une lecture reste inchangé si la page est invalide ou tronquée.
- Les méthodes d'accès disque sont synchronisées et un verrou exclusif de fichier est demandé à l'ouverture.
- `force()` synchronise explicitement les écritures. La fermeture normale synchronise également les écritures et tente toujours de fermer le canal.

La fermeture est idempotente. Les ouvertures ayant échoué libèrent leur canal. Le schéma doit tenir dans la page de métadonnées ; cette condition est vérifiée avant la création du fichier.

Le verrou de fichier ne remplace pas les futurs mécanismes de concurrence du cache, et les verrous de fichiers restent dépendants du système. Les vérifications structurelles ne sont pas une somme de contrôle du contenu des tuples. Aucun journal de reprise, aucune transaction et aucune garantie d'écriture atomique d'une page en cas de panne brutale ne sont annoncés pour cette partie.

## Fichiers ajoutés

| Fichier ou groupe | Rôle |
| --- | --- |
| `src/myobjects/storage/StorageConstants.java` | Constantes du format |
| `PageId.java`, `RecordId.java` | Identifiants immuables |
| `ColumnType.java`, `Column.java`, `Schema.java`, `Tuple.java` | Modèle des tuples |
| `BinaryFormat.java`, `TupleCodec.java` | Encodage UTF-8 et sérialisation |
| `SlottedPage.java` | Pages à slots |
| `TableFileHeader.java`, `DiskManager.java` | Métadonnées persistantes et accès disque |
| `StorageFormatException.java`, `PageFullException.java` | Erreurs de format et de capacité |
| `tests/StoragePart1Test.java` | Tests du stockage sans SQL |
| `scripts/test-storage.sh` | Exécution dans un dossier temporaire et deux JVM |
| `todos/phase-1-partie-1-rapport.md` | Présent rapport |

Tous les noms de classes de stockage abrégés dans le tableau se trouvent sous `src/myobjects/storage/`.

## Vérifications effectuées

Environnement : JDK et javac 1.8.0_333 sous Linux. Aucune dépendance supplémentaire n'a été installée.

```sh
sh scripts/test-storage.sh
sh scripts/test.sh
```

| Vérification | Résultat |
| --- | --- |
| Compilation complète du projet | Réussie |
| Tests de stockage de cette partie | 2 020 contrôles réussis |
| Réouverture du stockage dans une seconde JVM | 9 contrôles réussis |
| Régression du moteur SQL existant | 120 contrôles réussis |
| Persistance du moteur SQL dans une seconde JVM | Réussie |
| Modification des README | Aucune |

Les tests de stockage comprennent une référence binaire connue, des caractères UTF-8 sur plusieurs octets, les dates limites, les valeurs nulles, les bitmaps sur plusieurs octets, les tailles maximales, la fragmentation, la stabilité des identifiants et les refus d'opérations sans modification des pages. Une séquence déterministe de 300 opérations est comparée à un modèle en mémoire.

Les contrôles disque couvrent plusieurs fichiers, les pages de données et de métadonnées, le refus d'écraser un fichier, la fermeture, les schémas trop grands, les en-têtes invalides, la corruption structurelle des pages et la troncature avant ou après ouverture. Un second processus Java compare aussi le fichier complet à sa référence binaire, relit les tuples et vérifie la reprise de l'allocation.

Tous les fichiers d'essai sont fictifs et créés dans des dossiers temporaires nettoyés par les scripts. Les tests ne modifient pas `runtime/`. Ils valident la persistance après synchronisation et fermeture normales, pas la récupération après panne matérielle. Les erreurs d'E/S au milieu d'une écriture ne font pas encore l'objet d'une injection de panne dédiée.

## Suite prévue

La partie 2 couvrira le cache et `HeapTable` : registre partagé des fichiers, politique Clock, pages retenues/libérées, suivi des pages sales et parcours des enregistrements sur plusieurs pages. Elle devra conserver les contrats binaires définis ici. Son rapport sera un fichier distinct ; les README resteront inchangés pendant cette deuxième partie.

La partie 3 apportera la validation globale, notamment avec un cache de capacité réduite et des cycles répétés de fermeture/réouverture. Le raccordement au SQL et la migration des anciennes données devront être décidés explicitement avant de remplacer le stockage actuel.

## Message de commit proposé

```text
feat: add binary storage pages and disk manager

- define immutable page and record identifiers
- implement slotted pages and schema-driven tuple encoding
- persist versioned table files with explicit synchronization
- add standalone storage tests and a part one report
```

Le message est fourni pour utilisation ; aucun commit n'a été créé automatiquement.
