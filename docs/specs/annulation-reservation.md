# Spécification : annulation d'une réservation par un membre

Demande d'origine :

> Un membre peut annuler sa réservation.

Elle s'appuie sur la fonctionnalité précédente ([reservation-file-attente.md](reservation-file-attente.md), commit f3dfbd5) : `ReservationStatus` (WAITING, READY, COLLECTED, CANCELLED, EXPIRED), délai de retrait `Reservation.PICKUP_DELAY` (72 h), `Library.expireReservations()` et limite `Library.MAX_ACTIVE_RESERVATIONS` (3).

## 0. Points à trancher

### 0.1 Ce qui existe déjà, ce qui manque

| Élément | État actuel | Où |
|---|---|---|
| Transition WAITING → CANCELLED | **Existe.** `Reservation.cancel()` est publique, sans notification, et lève ISE hors de WAITING. | `Reservation.cancel` |
| Annulation d'une réservation READY | **Interdite** (ISE). C'était la règle R13 de la spécification précédente (« hors périmètre »). Tests : `ReservationTest.cancelFulfilledReservationThrows`, `cancelReadyReservationKeepsStatusAndCopy`, ligne `READY, CANCEL, ISE` de `statusFollowsExactlyTheAllowedTransitions`. | `Reservation`, `ReservationTest` |
| **Opération d'annulation dans la façade** | **Manque.** `Library` n'a ni `cancelReservation` ni moyen de retrouver une réservation par son id. Aujourd'hui, seuls les tests appellent `reservation.cancel()` directement. | `Library` |
| Contrôle « seul le titulaire annule » | **Manque.** `Reservation.cancel()` ne connaît pas l'appelant. | — |
| Effet de l'annulation sur la limite de 3 | **Existe.** `reserve` ne compte que WAITING et READY (test `cancellingFreesASlot`). | `Library.reserve` |
| Effet sur le renouvellement | **Existe.** `renew` n'est bloqué que par une réservation WAITING (test `renewIsAllowedAgainOnceTheReservationIsCancelled`). | `Library.renew` |
| Opération côté bibliothécaire | **Absente.** `Librarian` n'a aucune méthode sur les réservations. | `Librarian` |

**Recouvrement :** `Reservation.cancel()` (méthode du PNG d'origine) recouvre en partie la demande. La nouvelle opération de façade s'appuie dessus au lieu de la dupliquer (voir 0.4).

**CLAUDE.md est périmé** sur les réservations. Il décrit encore une réservation « active until it is cancelled or fulfilled », `fulfill(copy)` sans instant, « Both throw ISE once the reservation is no longer active », et `renew` refusé « when the book has an active reservation ». Il ne mentionne ni `ReservationStatus`, ni `PICKUP_DELAY`, ni `expireReservations()`, ni `MAX_ACTIVE_RESERVATIONS`, ni `Library.now()`, ni `MutableClock.setNow` / `advanceHours`. Les mises à jour prévues à la section 7 de la spécification précédente n'ont pas été appliquées. `src/docs/DIAGRAMME.md`, lui, est à jour.

### 0.2 Opération de façade : signature et identification

- **Option A : `Library.cancelReservation(String reservationId, String memberId): Reservation`.** La réservation est désignée par son id (`R1`, `R2`… renvoyé par `reserve`), le membre par son id. Si le membre n'est pas le titulaire : refus. Aucune ambiguïté possible.
- **Option B : `Library.cancelReservation(String isbn, String memberId): Reservation`.** On annule la réservation WAITING ou READY du membre sur ce livre, ce qui est symétrique de `reserve(isbn, memberId)`. Le titulaire est vérifié de fait. Mais l'unicité n'est pas garantie : si l'exemplaire d'une réservation READY est marqué LOST, `readyReservationOf` ne la voit plus, et `reserve` accepte une réservation WAITING sur le même livre. Le membre a alors deux réservations « actives » sur ce livre, et il faut une règle de choix.
- **Option C : `Library.cancelReservation(String reservationId)`**, sans membre. Pas de contrôle du titulaire : tout appelant, y compris un autre membre, peut annuler.

Questions liées :
- **Membre qui n'est pas le titulaire** (option A) : (i) `IllegalArgumentException`, puisque le couple (réservation, membre) est une donnée invalide, comme `Librarian.collectFine` avec une amende d'une autre bibliothèque ; (ii) `IllegalStateException`. Recommandation : (i).
- **Valeur de retour** : la réservation annulée (comme `giveBack` et `renew` qui renvoient le `Loan`) ou `void`. Recommandation : la réservation.
- **Recherche par id** : ajouter `Library.findReservation(String id): Optional<Reservation>`, sur le modèle de `findBook` et `findMember`. Recommandation : oui.
- **Annulation par le bibliothécaire** (`Librarian.cancelReservation(reservationId)`, sans contrôle du titulaire) : recommandation, hors périmètre. La demande ne parle que du membre.

**Recommandation : A, IAE si le membre n'est pas le titulaire, retour de la réservation, `findReservation` ajoutée.**

### 0.3 Annulation d'une réservation READY

- **Option A : interdite** (comportement actuel, ISE). Le membre qui ne veut plus du livre bloque l'exemplaire jusqu'à l'expiration (72 h), et le membre suivant attend pour rien.
- **Option B : autorisée, l'exemplaire passe à la réservation WAITING suivante.** L'exemplaire est libéré (`releaseReservation`), puis `copyBecameAvailable` le donne à la première réservation WAITING du livre. Celle-ci passe à READY avec une échéance `now() + 72 h` et son membre est notifié par `fulfill`. S'il n'y a personne, l'exemplaire reste AVAILABLE. C'est exactement le chemin de `expireReservations()`.
- **Option C : autorisée, l'exemplaire redevient AVAILABLE** même si d'autres membres attendent. Cela contredit l'ordre d'arrivée (même raison que l'option E de 0.5 de la spécification précédente).

Si B ou C est retenue, il faut aussi trancher :
- **Ce que la réservation annulée garde.** (i) Elle garde l'historique : `isFulfilled()` reste vrai, et `getFulfilledBy()`, `getReadyAt()` et `getPickupDeadline()` restent renseignés, comme pour EXPIRED et COLLECTED ; (ii) on les efface. Recommandation : (i). C'est cohérent avec la définition actuelle de `isFulfilled()` (« un exemplaire a été mis de côté, même s'il a ensuite… »). La Javadoc de `getReadyAt` / `getPickupDeadline` (« empty … if it was cancelled ») devient « vide si la réservation a été annulée alors qu'elle était WAITING ».
- **Exemplaire qui n'est plus RESERVED** (marqué LOST entre-temps) : son statut n'est pas modifié et la file n'est pas servie, comme R9.4 de la spécification précédente.

**Recommandation : B avec (i).** Libérer tout de suite l'exemplaire profite au membre suivant, et la logique existe déjà dans `expireReservations()`. Les deux chemins partagent une méthode privée de `Library` (voir section 6).

### 0.4 Où vit la transition READY → CANCELLED

Si 0.3 B est retenue :

- **Option A : étendre `Reservation.cancel()`** (publique) à WAITING et READY. Elle ne change que le statut et laisse l'exemplaire à `Library`, comme `expire(now)`. Un appel direct sur une réservation READY laisse un exemplaire RESERVED orphelin : personne ne peut l'emprunter et `Librarian.removeCopy` le refuse. Ce risque existe déjà avec `expire(now)`, qui est publique. On le documente comme pour `Loan.renew` : « préférer `Library.cancelReservation` ».
- **Option B : comme A, mais `cancel()` devient package-private.** Supprime le risque. Les tests compilent toujours (même package). Mais `cancel()` figure en public dans le PNG : c'est un nouvel écart à documenter.
- **Option C : garder `cancel()` publique et limitée à WAITING**, et ajouter une méthode package-private pour READY (par exemple `withdraw()`). Deux méthodes pour la même transition vers CANCELLED.

**Recommandation : A.** C'est cohérent avec `expire(now)` et avec la convention « préférer la méthode de la façade ».

### 0.5 Statuts finaux

COLLECTED, CANCELLED et EXPIRED sont définitifs (R1 de la spécification précédente). Les annuler lève `IllegalStateException`, sans changer la réservation ni l'exemplaire, et sans notification. Pour COLLECTED, l'emprunt n'est pas touché : le membre rend le livre par `giveBack`.

- **Option A : ISE** (règle du projet : opération interdite dans l'état courant).
- **Option B : no-op silencieux** pour CANCELLED (annulation idempotente). Contredit la règle du projet et le test existant `cancelTwiceThrows`.

**Recommandation : A.**

### 0.6 Traitement préalable des expirations

- **Option A : `cancelReservation` appelle d'abord `expireReservations()`**, après les contrôles qui lèvent IAE, comme `borrow`, `reserve`, `giveBack` et `renew` (R11 de la spécification précédente). Une réservation READY dont l'échéance est strictement dépassée devient EXPIRED (son membre est notifié de l'expiration, l'exemplaire passe au suivant), puis l'annulation lève ISE parce que la réservation est EXPIRED.
- **Option B : pas de traitement préalable.** Une réservation READY périmée mais pas encore traitée est annulée (CANCELLED) au lieu d'expirer, sans message d'expiration. Les autres réservations périmées restent en attente du prochain appel.
- **Option C : A, puis annulation d'une réservation devenue EXPIRED pendant l'appel traitée comme un succès.** Règle d'exception difficile à justifier.

Avec A, l'appel a un effet (l'expiration) même s'il se termine par une ISE. C'est déjà le cas de `borrow` et `reserve`.

**Recommandation : A.** Une seule règle pour toutes les opérations de la façade.

### 0.7 Notification

- **Option A : aucune notification au membre qui annule.** C'est lui qui agit. C'est le comportement actuel de `cancel()` (tests `cancelDoesNotNotify`, `cancelDeactivatesReservationWithoutNotification`). Si l'exemplaire passe au membre suivant, celui-ci est notifié par `fulfill`.
- **Option B : message de confirmation au membre qui annule**, envoyé par `Reservation.cancel()` avec le `Notifier` injecté. Les deux tests cités doivent changer.
- **Option C : confirmation envoyée par `Library.cancelReservation`** seulement. `Reservation.cancel()` reste silencieuse et les tests de `Reservation` ne changent pas.

**Recommandation : A.**

### 0.8 Effet sur la limite de 3 et sur le renouvellement

- **Limite** : une réservation CANCELLED ne compte plus (comportement existant, aucun changement). Annuler une réservation READY libère donc aussi une place.
- **Renouvellement** : la règle de `Library.renew` ne change pas (refus seulement si le livre a une réservation WAITING). Annuler une réservation WAITING peut débloquer un renouvellement. Annuler une réservation READY peut aussi le débloquer, puisque l'exemplaire libéré fait passer le WAITING suivant à READY (cas K14).
- **Nouvelle réservation du même livre après annulation** : autorisée par les règles actuelles de `reserve` (le membre repasse en fin de file). Option : délai de carence avant de pouvoir réserver de nouveau le même livre. Recommandation : pas de délai, rien dans la demande ne le justifie.

**Recommandation : aucun changement de règle.**

### 0.9 Tests existants qui changeraient

Avec les recommandations (0.3 B, 0.4 A, 0.7 A) :

| Test | Changement |
|---|---|
| `ReservationTest.cancelFulfilledReservationThrows` | À inverser : `cancel()` sur une réservation READY réussit (CANCELLED), l'exemplaire reste RESERVED (c'est `Library` qui le libère), aucune notification. |
| `ReservationTest.StatusAndPickupDeadline.statusFollowsExactlyTheAllowedTransitions` | Ligne `"READY, CANCEL, ISE"` → `"READY, CANCEL, CANCELLED"`. |
| `ReservationTest.StatusAndPickupDeadline.cancelReadyReservationKeepsStatusAndCopy` (C15, R13 de la spécification précédente) | À supprimer ou à remplacer par le test du point précédent. |
| `ReservationTest.activeAndFulfilledFlagsFollowTheStatus` | Inchangé (la ligne CANCELLED passe par WAITING). Ajouter un cas « annulée depuis READY » : `isFulfilled()` vrai, `getReadyAt()` présent. |
| `ReservationNotifierMockTest.cancelDoesNotNotify`, `failedSecondCancelDoesNotNotify`, `ReservationTest.cancelDeactivatesReservationWithoutNotification`, `cancelTwiceThrows` | Inchangés (0.7 A). À adapter si 0.7 B est retenue. |
| `LibraryTest` : `cancelledReservationIsSkipped`, `renewIsAllowedAgainOnceTheReservationIsCancelled`, `memberCanReserveAgainAfterCancelling`, `collectedCancelledAndExpiredReservationsDoNotCount`, `cancellingFreesASlot` | Toujours valides : ils appellent `reservation.cancel()` sur une réservation WAITING. Option : les faire passer par `library.cancelReservation(...)`. Recommandation : les laisser tels quels et ajouter de nouveaux tests de façade. |
| `LibraryAppTest`, `LibraryScenarioTest` | Inchangés : la démo n'annule rien. Option : ajouter une étape d'annulation dans `LibraryApp`. Recommandation : non, la fonctionnalité est couverte par les tests unitaires. |

La spécification précédente (R13, C15 et la question liée de 0.6) est contredite par 0.3 B. Voir la section 7.

## 1. Objectif

Permettre à un membre d'annuler, par la façade `Library`, une de ses réservations encore en cours : en attente (WAITING) ou disponible (READY). Si un exemplaire était mis de côté pour lui, il passe tout de suite au membre suivant de la file, ou redevient disponible. Les réservations terminées (COLLECTED, CANCELLED, EXPIRED) ne peuvent pas être annulées.

Cette spécification applique les recommandations de la section 0. Une règle qui dépend d'un choix différent le signale entre crochets.

## 2. Règles métier

- **R1** `Library.cancelReservation(reservationId, memberId)` annule la réservation `reservationId` du membre `memberId` et renvoie cette réservation [0.2 A].
- **R2** Contrôles de données, dans cet ordre, chacun levant `IllegalArgumentException` sans rien modifier, sans traiter les expirations et sans notification :
  1. `reservationId` est null ou vide (`Validation.requireText`), ou aucune réservation de la bibliothèque n'a cet id ;
  2. aucun membre n'a l'id `memberId` ;
  3. la réservation n'appartient pas à ce membre [0.2 (i)].
- **R3** Après ces contrôles, `cancelReservation` appelle `expireReservations()` [0.6 A].
- **R4** Seules les réservations WAITING et READY peuvent être annulées [0.3 B]. Une réservation COLLECTED, CANCELLED ou EXPIRED (y compris devenue EXPIRED à l'étape R3) lève `IllegalStateException`. Rien n'est modifié par l'annulation refusée, et aucune notification n'est envoyée à son titre [0.5 A].
- **R5** Annulation d'une réservation WAITING : elle passe à CANCELLED et quitte la file d'attente du livre. Aucun exemplaire n'est touché.
- **R6** Annulation d'une réservation READY : elle passe à CANCELLED. Puis, si son exemplaire est encore RESERVED et qu'aucune autre réservation READY ne le détient (même garde que `expireReservations()`), l'exemplaire est libéré (`releaseReservation`) et donné à la première réservation WAITING du livre. Celle-ci passe à READY avec `readyAt = now()` et `pickupDeadline = now() + PICKUP_DELAY`, et son membre est notifié par `fulfill`. Sans réservation WAITING, l'exemplaire reste AVAILABLE. Si l'exemplaire n'est plus RESERVED (par exemple LOST), son statut n'est pas modifié et la file n'est pas servie.
- **R7** Une réservation annulée depuis READY garde son historique : `isFulfilled()` reste vrai, et `getFulfilledBy()`, `getReadyAt()` et `getPickupDeadline()` restent renseignés [0.3 (i)]. Une réservation annulée depuis WAITING n'en a pas, comme aujourd'hui. `isActive()` est faux dans les deux cas.
- **R8** Le membre qui annule ne reçoit aucune notification [0.7 A]. Seul le membre suivant, s'il y en a un, est notifié (R6).
- **R9** `Reservation.cancel()` reste publique et passe à CANCELLED depuis WAITING ou READY. Elle lève `IllegalStateException` depuis tout autre statut, ne notifie personne et ne touche pas à l'exemplaire [0.4 A]. Il faut préférer `Library.cancelReservation`, qui libère l'exemplaire et sert la file.
- **R10** Une réservation CANCELLED ne compte plus dans la limite `MAX_ACTIVE_RESERVATIONS` et ne bloque plus `Library.renew` (règles existantes, inchangées). Le membre peut ensuite réserver de nouveau le même livre selon les règles existantes de `reserve` [0.8].
- **R11** `Library.findReservation(reservationId)` renvoie `Optional.empty()` pour un id inconnu ou null. Une réservation annulée reste dans `getReservations()` (historique), qui reste non modifiable.
- **R12** Le temps vient de la `Clock` injectée dans `Library` (`now()`), jamais d'une horloge lue par `Reservation`.

## 3. Cas limites

Horloge de départ : 2026-01-05T00:00 (UTC, `MutableClock`). Le livre EJ a un exemplaire C, emprunté par Alice (M1). Sam (M2) réserve EJ (R1), puis Paul (M3) réserve EJ (R2). Quand Alice rend C le 2026-01-05T00:00, R1 passe à READY avec `pickupDeadline` = 2026-01-08T00:00.

| # | Situation | Résultat attendu |
|---|---|---|
| K1 | `cancelReservation("R1", "M2")`, R1 WAITING | Renvoie R1, CANCELLED. R2 toujours WAITING. C toujours BORROWED. Aucune notification. |
| K2 | K1, puis Alice rend C | C est mis de côté pour Paul (R2 READY), Paul notifié, Sam non. |
| K3 | Alice rend C (R1 READY). Le 2026-01-06T12:00, `cancelReservation("R1", "M2")` | R1 CANCELLED, `isFulfilled()` vrai, `getFulfilledBy()` = C, `getReadyAt()` = 2026-01-05T00:00 et `getPickupDeadline()` = 2026-01-08T00:00 conservés. C RESERVED pour Paul : R2 READY, `readyAt` = 2026-01-06T12:00, `pickupDeadline` = 2026-01-09T12:00. Une seule notification nouvelle, à Paul ; aucune à Sam. |
| K4 | Comme K3, sans Paul | R1 CANCELLED, C AVAILABLE, aucune notification. `reserve(EJ, M2)` lève ISE (un exemplaire est disponible), `borrow(EJ, M2)` ou `borrow(EJ, M3)` réussit. |
| K5 | R1 READY, annulation le 2026-01-08T00:00 (exactement à l'échéance) | Acceptée, comme K3 (borne stricte de l'expiration). |
| K6 | R1 READY, annulation le 2026-01-08T00:01, Paul attend | `expireReservations()` d'abord : R1 EXPIRED, Sam reçoit le message d'expiration, C mis de côté pour Paul (échéance 2026-01-11T00:01, Paul notifié). Puis ISE. R1 reste EXPIRED. |
| K7 | `cancelReservation("R1", "M2")` deux fois | La seconde lève ISE. R1 reste CANCELLED, aucune notification de plus. |
| K8 | R1 COLLECTED (Sam a emprunté C) | ISE. R1 reste COLLECTED, l'emprunt de Sam reste ACTIVE, C reste BORROWED. |
| K9 | `cancelReservation("R1", "M3")` (Paul annule la réservation de Sam) | IAE. R1 inchangée. Aucune expiration traitée, même si une échéance est dépassée. |
| K10 | `cancelReservation("R99", "M2")`, `cancelReservation(null, "M2")`, `cancelReservation("", "M2")`, `cancelReservation("R1", "M99")`, `cancelReservation("R1", null)` | IAE dans tous les cas, rien ne change. |
| K11 | R1 READY, C marqué LOST, puis `cancelReservation("R1", "M2")` | R1 CANCELLED, C reste LOST, R2 reste WAITING, aucune notification. |
| K12 | Sam a 2 réservations WAITING et 1 READY sur 3 livres, et une 4e réservation est refusée | Après l'annulation de la READY, la 4e réservation est acceptée. |
| K13 | Alice détient C, R1 WAITING (pas de Paul) | `renew(C)` lève ISE. Après `cancelReservation("R1", "M2")`, `renew(C)` est accepté. |
| K14 | EJ a deux exemplaires C1 et C2, empruntés par Alice. R1 (Sam) puis R2 (Paul). Alice rend C1, donc R1 READY | `renew(C2)` lève ISE (R2 WAITING). Après `cancelReservation("R1", "M2")`, C1 passe à Paul (R2 READY), plus aucune réservation WAITING, et `renew(C2)` est accepté. |
| K15 | K3, puis `reserve(EJ, M2)` | Acceptée : nouvelle réservation WAITING, en fin de file. |
| K16 | `findReservation("R1")`, `findReservation("R99")`, `findReservation(null)` | R1 présente ; vide ; vide. |
| K17 | `reservation.cancel()` appelé directement sur une réservation READY | CANCELLED, l'exemplaire reste RESERVED, aucune notification (R9). |

## 4. Critères d'acceptation

- **CA1** `cancelReservation` sur une réservation WAITING de ce membre la passe à CANCELLED, la renvoie, ne touche à aucun exemplaire et n'envoie aucune notification (K1).
- **CA2** Une réservation annulée n'est plus servie : au retour de l'exemplaire, c'est la réservation WAITING suivante qui passe à READY (K2).
- **CA3** `cancelReservation` sur une réservation READY la passe à CANCELLED et donne l'exemplaire à la réservation WAITING suivante. Celle-ci est READY, avec `readyAt = library.now()` et `pickupDeadline = readyAt + 72 h`, et son membre est notifié une fois (K3).
- **CA4** Sans réservation WAITING sur le livre, l'exemplaire libéré est AVAILABLE (K4).
- **CA5** Une réservation annulée depuis READY garde `isFulfilled()` vrai et `getFulfilledBy()`, `getReadyAt()` et `getPickupDeadline()` renseignés. `isActive()` est faux (K3).
- **CA6** L'annulation exactement à `pickupDeadline` est acceptée (K5). Une minute après, la réservation expire au début de l'appel (message d'expiration envoyé, exemplaire passé au suivant) et l'annulation lève ISE (K6).
- **CA7** L'annulation d'une réservation COLLECTED, CANCELLED ou EXPIRED lève ISE sans changer la réservation, l'exemplaire ou l'emprunt, et sans notification (K7, K8). Test paramétré sur les trois statuts.
- **CA8** Un id de réservation null, vide ou inconnu, un membre inconnu ou null, ou un membre qui n'est pas le titulaire lève IAE, sans modification ni expiration traitée (K9, K10). Vérifié avec le `Notifier` mocké (`verifyNoInteractions`) et une réservation READY dont l'échéance est dépassée, qui reste READY.
- **CA9** Si l'exemplaire d'une réservation READY n'est plus RESERVED, l'annulation ne change pas son statut et ne sert pas la file (K11).
- **CA10** Le membre qui annule ne reçoit aucune notification, que la réservation soit WAITING ou READY (K1, K3).
- **CA11** Annuler une réservation READY libère une place dans la limite `MAX_ACTIVE_RESERVATIONS` (K12).
- **CA12** L'annulation peut débloquer `Library.renew` : celle d'une réservation WAITING (K13), et celle d'une réservation READY quand l'exemplaire libéré passe au dernier membre en attente (K14).
- **CA13** Après l'annulation d'une réservation READY dont l'exemplaire est passé à un autre membre, le membre peut réserver de nouveau le livre (K15).
- **CA14** `findReservation` renvoie la réservation pour un id connu, et `Optional.empty()` pour un id inconnu ou null (K16).
- **CA15** `Reservation.cancel()` passe WAITING et READY à CANCELLED, sans notification et sans toucher à l'exemplaire (K17). Le test paramétré des transitions attend `READY --CANCEL--> CANCELLED` ; toutes les autres lignes restent inchangées.
- **CA16** `getReservations()` contient toujours la réservation annulée et reste non modifiable (`UnsupportedOperationException` sur `add`).
- **CA17** Les tests existants passent, sauf les trois tests de `ReservationTest` listés en 0.9, qui sont adaptés. `LibraryAppTest` et `LibraryScenarioTest` passent sans modification.

## 5. Classes et interfaces existantes réutilisées

| Élément | Usage |
|---|---|
| `Clock` (injectée dans `Library`) | `now()` donne l'instant de la nouvelle mise de côté (R6). Aucune autre source de temps. |
| `Reservation.cancel()` | Transition vers CANCELLED, étendue à READY (R9). Pas de nouvelle méthode dans `Reservation`. |
| `ReservationStatus` | Inchangée (aucune nouvelle valeur). Seule la Javadoc des transitions change. |
| `Reservation.fulfill(copy, now)` | Mise de côté pour le membre suivant et sa notification (R6). |
| `Library.expireReservations()` | Appelée au début de `cancelReservation` (R3). Sa logique de libération de l'exemplaire (garde « RESERVED et pas détenu par une autre READY », `releaseReservation`, `copyBecameAvailable`) est factorisée pour servir aussi l'annulation (R6). |
| `Library.copyBecameAvailable` | Sert la file après l'annulation d'une READY (R6). |
| `BookCopy.releaseReservation()` | Libération de l'exemplaire mis de côté. `CopyStatus` inchangé. |
| `Notifier` (injecté dans `Library`, transmis à `Reservation`) | Notification du membre suivant par `fulfill`. Aucun nouveau message, aucun nouveau notifier. |
| `Validation.requireText` | Contrôle de `reservationId` (R2). |
| `Library.requireMember` (privée) | Contrôle de `memberId` (R2). |
| Fixtures `MutableClock` (`setNow`, `advanceHours`), `RecordingNotifier`, `TestBooks`, `TestMembers`, Mockito dans `LibraryTest` | Tests de la fonctionnalité |
| `LoanPolicy`, `FineCalculator`, `Money`, `Loan` | Non concernés : aucun montant, aucune règle d'emprunt nouvelle. |

## 6. Classes et méthodes publiques à ajouter ou modifier

### `Library` (modifiée)

```java
/**
 * Finds a reservation of this library by its id.
 *
 * @return the reservation, or empty if the id is null or unknown
 */
public Optional<Reservation> findReservation(String reservationId);

/**
 * Cancels a WAITING or READY reservation on behalf of its member.
 * Expired reservations are processed first (see expireReservations()), after the argument checks.
 * If a copy was set aside, it goes to the oldest WAITING reservation of the book (pickup deadline
 * starting now), or becomes available.
 *
 * @return the cancelled reservation
 * @throws IllegalArgumentException if the reservation id is blank or unknown, the member is unknown,
 *                                  or the reservation belongs to another member
 * @throws IllegalStateException    if the reservation is COLLECTED, CANCELLED or EXPIRED
 */
public Reservation cancelReservation(String reservationId, String memberId);
```

Changement interne, sans effet sur l'API : la boucle de `expireReservations()` délègue la libération de l'exemplaire à une méthode privée, par exemple `private void releaseSetAsideCopy(Reservation reservation, LocalDateTime now)`, appelée aussi par `cancelReservation`.

### `Reservation` (modifiée)

```java
/**
 * Cancels a WAITING or READY reservation. Does not notify anyone and leaves the copy set aside
 * untouched: prefer Library.cancelReservation, which releases it and serves the waiting list.
 *
 * @throws IllegalStateException if the reservation is COLLECTED, CANCELLED or EXPIRED
 */
public void cancel();
```

Signature inchangée, précondition élargie [0.4 A]. Javadoc à ajuster :
- Javadoc de la classe : « A waiting or ready reservation can also be CANCELLED » ;
- `getReadyAt()` et `getPickupDeadline()` : « empty while the reservation is waiting, or if it was cancelled while waiting ».

### `ReservationStatus` (Javadoc seulement)

Transitions : ajouter `READY -> CANCELLED`. Commentaire de `CANCELLED` : « Cancelled by the member, while waiting or ready ».

### `Librarian`

Aucun changement [0.2, hors périmètre].

## 7. Impact sur la documentation

### src/docs/DIAGRAMME.md

- **Section 1 (Mermaid)**, classe `Library` : ajouter `+cancelReservation(reservationId, memberId) Reservation` et `+findReservation(id) Optional~Reservation~`. Dans `Reservation`, `+cancel()` ne change pas.
- **Section 2.1**, ligne `ReservationStatus` : transitions « WAITING → READY ou CANCELLED, READY → COLLECTED, EXPIRED ou CANCELLED ».
- **Section 2.5**, ligne `Reservation` : remplacer « `cancel()` n'est possible que depuis WAITING » par « `cancel()` est possible depuis WAITING ou READY, ne notifie pas et laisse l'exemplaire à `Library` ; une réservation annulée depuis READY garde son historique (`isFulfilled()`, `readyAt`, `pickupDeadline`) ».
- **Section 2.6**, ligne `Library` :
  - ajouter `cancelReservation(reservationId, memberId)` : contrôle du titulaire (IAE), traitement préalable des expirations, refus des statuts finaux (ISE), exemplaire d'une réservation READY donné au WAITING suivant ou rendu disponible ;
  - ajouter `findReservation` ;
  - compléter la liste des opérations qui appellent d'abord `expireReservations()`.
  - Mettre à jour en conséquence la Javadoc de `expireReservations()`, qui liste ces opérations.
- **Section 4.2** :
  - nouvel écart `Library.cancelReservation(reservationId, memberId)` et `findReservation` : absents du PNG. Ils donnent au membre un point d'entrée qui vérifie qu'il est le titulaire, et libèrent l'exemplaire mis de côté ;
  - nouvel écart `Reservation.cancel()` : présente dans le PNG sans précondition, possible ici depuis WAITING ou READY seulement.

### CLAUDE.md

CLAUDE.md est périmé sur les réservations (voir 0.1). Proposition, à valider par l'utilisateur :

- Puce `Reservation` à réécrire :
  - statuts `ReservationStatus` et transitions, dont READY → CANCELLED ;
  - `isActive()` signifie WAITING ;
  - `fulfill(copy, now)` met l'exemplaire de côté avec une échéance de retrait `now + PICKUP_DELAY` (72 h) ;
  - `expire(now)` ;
  - `cancel()` depuis WAITING ou READY, sans notification ; préférer `Library.cancelReservation`.
- Puce `Library` :
  - `now()` = `LocalDateTime.now(clock)` ;
  - `reserve` limité à `MAX_ACTIVE_RESERVATIONS` (3) réservations WAITING ou READY ;
  - `renew` refusé seulement par une réservation WAITING ;
  - `expireReservations()` et les opérations qui l'appellent d'abord ;
  - nouvelle sous-puce `cancelReservation(reservationId, memberId)` (IAE pour un id inconnu ou un membre qui n'est pas le titulaire, ISE pour COLLECTED, CANCELLED ou EXPIRED, exemplaire libéré pour le membre suivant) et `findReservation`.
- Énumérations : ajouter `ReservationStatus`.
- Fixtures : `MutableClock.setNow(dateTime)` et `advanceHours(n)`.
- `LibraryApp` et `LibraryAppTest` : aucun changement.

### docs/specs/reservation-file-attente.md

Hors du périmètre demandé, mais à signaler : R13, C15 et la question liée de 0.6 (« `cancel()` sur une réservation READY : … garder l'ISE ») sont remplacés par cette spécification si 0.3 B est retenue. Option : ajouter en tête de cette spécification une note qui renvoie ici.
