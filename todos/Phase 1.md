## Phase 1 : Stockage & mémoire — les étapes détaillées

L'objectif de cette phase est de construire un **moteur de pages** fiable en Java, capable de lire et d'écrire des octets sur disque via un cache mémoire contrôlé.
  
**1.Définir les identifiants et constantes de base :**
Commence par poser les types simples et immuables (ex. `record` en Java moderne) :
  

- `PAGE_SIZE = 4096` (4 Ko, aligné sur les blocs disque/OS).
    
- `INVALID_PAGE_ID = -1`.
    
- `PageId(int fileId, int pageNumber)` (ou `int pageId` si un fichier par table).
    
- `RecordId(int pageId, int slotId)` pour identifier une ligne précise.

**2.Concevoir le format binaire d'une page (Slotted Page) :**L'en-tête et le répertoire de slots doivent rester compacts.
Encapsule un `byte[]` (ou `ByteBuffer` en ordre `BIG_ENDIAN` explicite) dans une classe `Page` :
  

- **En-tête** : `pageId`, `slotCount` (nombre d'entrées), `freeSpaceOffset` (début de la zone libre), `flags` / checksum optionnel.
    
- **Slots (vers l'avant)** : chaque slot contient `(offset, length)` ; `length = -1` (ou tombstone) peut marquer un emplacement supprimé.
    
- **Tuples (vers l'arrière)** : les données brutes des lignes sont écrites depuis la fin de la page pour éviter de déplacer toutes les lignes à chaque insertion.
    
- **Compaction locale** : quand l'espace libre total suffit mais est fragmenté, réorganiser les tuples à l'intérieur de la page sans changer les `slotId` (seuls les `offset` des slots changent).

**3.Implémenter le DiskManager :**Évite les fuites de descripteurs de fichiers.
Responsable unique des entrées/sorties bas niveau :
  

- Ouvrir/créer un fichier de données par table (ou tablespace) avec `RandomAccessFile` / `FileChannel`.
    
- `readPage(pageId, byte[] dest)` : positionne le curseur à `pageId * PAGE_SIZE` et lit exactement `PAGE_SIZE` octets.
    
- `writePage(pageId, byte[] src)` : écrit `PAGE_SIZE` octets puis gère le `force(true)` (`fsync`) quand nécessaire.
    
- `allocatePage()` : étend le fichier d'une page et retourne le nouvel identifiant.

**4.Construire le BufferPoolManager (cache + pin/unpin) :**Ne jamais évincer une page dont pinCount est supérieur à 0.
C'est le cœur mémoire de la phase 1 :
  

- Table de correspondance `pageId -> frameId` et tableau de cadres (`Frame[]` contenant `byte[] data`, `pinCount`, `isDirty`).
    
- Politique d'éviction simple (ex. **LRU** ou **Clock**) pour choisir un cadre _unpinned_ (`pinCount == 0`) quand le pool est plein.
    
- `fetchPage(pageId)` : retourne la page depuis le cache si présente, sinon évince un cadre, charge depuis `DiskManager`, incrémente `pinCount`.
    
- `unpinPage(pageId, isDirty)` : décrémente `pinCount` et marque `isDirty = true` si la page a été modifiée.
    
- `flushPage(pageId)` / `flushAll()` : écrit les pages _dirty_ sur disque via `DiskManager`.

**5.Écrire le sérialiseur / désérialiseur de tuples :**
Transforme une ligne métier (`Object[]` ou `Tuple`) en suite d'octets déterministe :
  

- **Null bitmap** : 1 bit par colonne pour gérer `NULL` proprement.
    
- **Types fixes** : `INT` (4 octets), `BIGINT` (8 octets), `BOOLEAN` (1 octet).
    
- **Types variables** : longueur encodée (ex. `int` ou `short`) suivie des octets UTF-8.
    
- Prévois une méthode `estimatedSize(tuple)` pour vérifier avant écriture si la page a assez de place (en-tête + nouveau slot + tuple).

**6.Valider avec des tests de robustesse (sans SQL) :**
Avant d'écrire le moindre `SELECT`, vérifie :
  

- Insertion de lignes jusqu'à saturation d'une page, puis allocation d'une 2e page.
    
- Suppression au milieu + réinsertion (test de fragmentation et compaction).
    
- Cache plein avec pages _pinned_ (vérifier qu'une exception ou un refus d'éviction est bien levé).
    
- Écriture _dirty_ + `flushAll()` + fermeture + réouverture du `DiskManager` : les données sont identiques à l'octet près.

## Repère mental par rapport à MySQL / PostgreSQL

- Ce que tu appelles un **buffer pool** (InnoDB) ou **shared buffers** (PostgreSQL) correspond exactement à ton `BufferPoolManager`.
    
- L'identifiant physique `(pageId, slotId)` joue le rôle d'un **CTID** simplifié dans PostgreSQL : pratique pour savoir où vit une ligne, mais à ne pas exposer directement comme clé métier.
    

