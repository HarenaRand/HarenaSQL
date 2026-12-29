# HarenaSQL

HarenaSQL est un projet pédagogique de base de données relationnelle écrit en Java. Il propose un langage de requêtes inspiré de SQL, un stockage sur fichiers et un affichage des résultats sous forme de tableaux dans le terminal.

## Fonctionnalités

- Création de bases et de tables, sélection de la base active et consultation des bases et tables disponibles.
- Définition de colonnes de type `String`, `int`, `double` et `Date`.
- Insertion d'enregistrements et conservation des données entre les exécutions.
- Lecture de toutes les colonnes ou projection sur des colonnes choisies, avec des alias d'affichage.
- Filtrage par égalité avec `where`, `and` et `or`.
- Tri croissant ou décroissant avec `order by` et sélection d'une plage avec `limite`.
- Calculs `sum`, `avg`, `min` et `max` sur les colonnes numériques.
- Client Java interactif connecté à un serveur TCP local.

Les tables sont représentées par des classes Java générées et compilées lors de leur création. Le moteur utilise la réflexion pour convertir les lignes stockées en objets et accéder à leurs colonnes.

## Prérequis

Un **JDK 8 ou supérieur**, avec `java` et `javac` disponibles dans le `PATH`, et un shell POSIX, par exemple sous Linux ou macOS. Les scripts utilisent aussi `JAVA_HOME` lorsqu'il est défini.

Le projet utilise la bibliothèque standard Java. Aucune base de données externe ni dépendance à télécharger n'est nécessaire.

## Démarrage

Depuis le dossier du projet, lancer le serveur dans un premier terminal :

```sh
sh scripts/run.sh server
```

Puis lancer le client dans un second terminal :

```sh
sh scripts/run.sh client
```

Les deux programmes sont lancés séparément. Le script compile les sources dans `build/classes` et prépare le dossier `runtime/`. Le serveur écoute sur `127.0.0.1:5000` et le client affiche l'invite sur la même ligne que la saisie :

```text
[HarenaSQL]> show databases
```

Saisir `exit` ou `quit` pour fermer le client. `Ctrl+C` arrête le serveur. Pour compiler uniquement :

```sh
sh scripts/build.sh
```

## Exemple de session

Saisir une commande par ligne. Les mots-clés s'écrivent en minuscules, les types Java et les noms de tables conservent leur casse. La création d'une table indique le type avant le nom de chaque colonne. Les valeurs sont séparées par des virgules ; les chaînes sont saisies directement et les dates suivent le format `AAAA-MM-JJ`.

```sql
create database boutique
use boutique
create table Produit (String nom, double prix, int stock, Date ajout)
insert into Produit values (Clavier,49.90,12,2026-01-10)
insert into Produit values (Souris,19.50,25,2026-01-11)
insert into Produit values (Ecran,179.99,7,2026-01-12)
show databases
show tables
select * from Produit
select nom article,prix from Produit
select * from Produit where stock=12
select * from Produit where stock=12 or stock=7
select * from Produit where nom=Clavier and stock=12
select nom,prix from Produit order by prix asc
select nom,prix from Produit order by prix desc
select * from Produit limite 1 2
select sum(prix) total from Produit
select avg(prix) moyenne from Produit
select min(prix) minimum from Produit
select max(prix) maximum from Produit
exit
```

`limite 1 2` affiche les lignes 1 à 2 incluses. Les alias se placent immédiatement après le nom de colonne ou la fonction : `nom article`, `sum(prix) total`.

Une démonstration utilisant uniquement des données fictives est fournie dans `examples/demo.sql`. Sur une installation neuve, une fois le serveur lancé, l'exécuter dans un second terminal avec :

```sh
sh scripts/run.sh client < examples/demo.sql
```

Pour relire une base existante lors d'une session suivante :

```sql
use boutique
select * from Produit
```

## Sessions client

Chaque connexion dispose de sa propre base active : commencer par `use boutique`, ou créer une base, puis saisir les requêtes après l'invite `[HarenaSQL]> `. Les requêtes des clients sont exécutées successivement sur le stockage partagé.

## Organisation

```text
src/
  Server.java               Serveur TCP local
  Client.java               Client terminal
  myobjects/
    query/                  Analyse et exécution des requêtes
    database/               Gestion des bases et tables
    classcreator/           Génération et compilation des classes de tables
    writer/                 Lecture et écriture des enregistrements
    table/                  Affichage des résultats
    colonne/                Colonnes et agrégats
    comparaison/            Comparaison d'objets
    dual/                   Résultats à une colonne
    inserable/              Classe de base des enregistrements
  partieSocket/             Gestion des connexions client et serveur
scripts/                    Compilation, lancement et tests
examples/demo.sql           Session de démonstration
tests/                     Vérifications automatisées
```

Les scripts créent `runtime/db.db` pour le catalogue des bases, puis un sous-dossier par base avec son catalogue `.tb`, ses enregistrements `.data` et ses classes de tables `.class`. Les champs sont séparés par `#!#` dans les fichiers de stockage. Le premier enregistrement d'une table est réservé au fonctionnement interne du moteur.

`runtime/` et `build/` sont ignorés par Git. Pour sauvegarder les bases locales, copier `runtime/` dans un emplacement privé.

## Vérifications

```sh
sh scripts/test.sh
```

Les tests utilisent une base fictive dans un dossier temporaire. Ils couvrent la création, les types, les insertions, les projections, les filtres, le tri, les plages, les agrégats, les erreurs de saisie et la relecture des données dans un second processus Java.

Pour vérifier aussi le serveur et le client Java, avec Python 3 installé et le port 5000 disponible :

```sh
python3 tests/socket_test.py
```
