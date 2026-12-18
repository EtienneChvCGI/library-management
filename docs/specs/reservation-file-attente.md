# Spécification : réservations en file d'attente, limite et expiration du retrait

> **Note : remplacée en partie par [annulation-reservation.md](annulation-reservation.md).** Cette spécification ultérieure autorise l'annulation d'une réservation READY : `cancel()` est possible depuis WAITING ou READY, et `Library.cancelReservation(reservationId, memberId)` libère l'exemplaire mis de côté. Sur ce point, elle remplace les passages suivants de ce document : la question sur `cancel()` d'une réservation READY en 0.6, la liste des transitions de la section 2 (ajout de READY → CANCELLED), la règle R13, le cas limite C15, la partie `cancel` du critère CA4, et les commentaires sur `cancel()` en section 6 (`Reservation`) et en section 7 (CLAUDE.md). Le reste de ce document est inchangé.

Demande d'origine :

> Réservation de livres : un membre peut réserver un livre actuellement emprunté. Les réservations forment une file d'attente par ordre d'arrivée. Un membre a au maximum 3 réservations actives. Au retour du livre, la réservation la plus ancienne passe à « disponible » et expire si le livre n'est pas retiré sous 48 heures.

Décision de l'utilisateur, postérieure à la demande : **le délai de retrait est de 72 heures** (et non 48). Toute la spécification utilise 72 heures.

## 0. Points à trancher

### 0.1 Ce qui existe déjà, ce qui manque

| Élément de la demande | État actuel | Où |
|---|---|---|
| Un membre peut réserver un livre sans exemplaire disponible | **Existe.** La règle actuelle est « aucun exemplaire AVAILABLE » et non « emprunté » (voir 0.2). | `Library.reserve` |
| File d'attente par ordre d'arrivée | **Existe.** L'ordre est celui de la liste `reservations` (ordre de création). `copyBecameAvailable` sert la première réservation active du livre. | `Library.copyBecameAvailable`, tests `oldestReservationIsServedFirst`, `eachReturnedCopyServesTheNextWaitingReservation` |
| Au retour, la plus ancienne réservation est servie | **Existe.** `giveBack` appelle `copyBecameAvailable`, qui appelle `Reservation.fulfill(copy)` : exemplaire RESERVED, membre notifié. `Librarian.addCopy` sert aussi la file. | `Library.giveBack`, `Librarian.addCopy`, `Reservation.fulfill` |
| L'exemplaire mis de côté n'est prêté qu'au membre concerné | **Existe.** | `Library.borrow` / `copySetAsideFor` |
| Pas de doublon de réservation, pas de réservation d'un livre détenu | **Existe.** | `Library.reserve` |
| **Limite de 3 réservations actives par membre** | **Manque.** | — |
| **État « disponible » de la réservation** | **Partiel.** On sait qu'une réservation est satisfaite (`isFulfilled()`), mais pas si l'exemplaire a été retiré. `isActive()` devient faux dès `fulfill`. Aucun état ne distingue « disponible, en attente de retrait » de « retiré ». | `Reservation` |
| **Expiration du retrait (72 heures)** | **Manque.** Aucune date de mise à disposition ni échéance de retrait. Le modèle ne manipule que des `LocalDate`. | — |

### 0.2 « Actuellement emprunté » ou « aucun exemplaire disponible »

Aujourd'hui, `reserve` est autorisé dès que `book.availableCopies() == 0`. C'est aussi le cas d'un livre sans exemplaire, d'un livre dont tous les exemplaires sont LOST, et d'un livre dont tous les exemplaires sont RESERVED pour d'autres membres. Le test `bookWithoutAnyCopyCannotBeBorrowedButCanBeReserved` fixe ce comportement pour un livre sans exemplaire.

- **Option A : garder la règle actuelle** (aucun exemplaire AVAILABLE). La file reste utile si le bibliothécaire ajoute un exemplaire (`Librarian.addCopy` sert la file) ou si un exemplaire mis de côté expire. Aucun test existant ne change.
- **Option B : lecture stricte** (au moins un exemplaire BORROWED). Refuse la réservation pour un livre sans exemplaire, entièrement perdu, ou dont tous les exemplaires sont mis de côté. Le test cité ci-dessus doit changer. Le dernier cas est discutable : un exemplaire mis de côté peut expirer et revenir dans la file.
- **Option C : intermédiaire** (aucun exemplaire AVAILABLE et au moins un exemplaire BORROWED ou RESERVED). Refuse seulement quand aucun exemplaire ne peut revenir (aucun exemplaire, ou tous LOST). Le test cité doit changer.

**Recommandation : A.** La formulation « actuellement emprunté » décrit le cas courant, pas une restriction. A ne casse rien et reste cohérente avec `Librarian.addCopy`, qui sert la file.

### 0.3 Ce qui compte comme « réservation active » pour la limite de 3

- **Option A : en attente seulement** (WAITING). Un membre peut avoir 3 réservations en attente et, en plus, des exemplaires mis de côté non retirés.
- **Option B : en attente et disponible** (WAITING et READY, voir 0.6). Une réservation compte jusqu'au retrait, à l'annulation ou à l'expiration.

Questions liées :
- La limite est-elle la même pour tous les `MembershipType` ? La demande dit 3 pour tous.
- Où placer la valeur ? (i) une constante `Library.MAX_ACTIVE_RESERVATIONS = 3`, comme `REMINDER_DAYS_BEFORE_DUE` ; (ii) un 4e attribut de `LoanPolicy`. Avec (ii), il faut un constructeur à 4 arguments, garder celui à 3 arguments (utilisé par les tests, par exemple `new LoanPolicy(10, 14, 0)`) et décider de la valeur de `standard()`.

**Recommandation : B, même limite pour tous, constante `Library.MAX_ACTIVE_RESERVATIONS` (i).** Un exemplaire mis de côté bloque un livre pour les autres membres : il est logique qu'il compte jusqu'au retrait. La constante évite de modifier `LoanPolicy` et ses tests.

### 0.4 « 72 heures » alors que le modèle ne connaît que la date du jour

Le délai de retrait vaut 72 heures (décision de l'utilisateur). Il reste à choisir comment le mesurer. `Library.today()` renvoie `LocalDate.now(clock)`. `MutableClock` et `DemoClock` (dans `LibraryApp`) se placent toujours à minuit UTC et n'avancent que par jours.

- **Option A : en heures.** L'instant de mise à disposition est `LocalDateTime.now(clock)` (nouvelle méthode `Library.now()`), et l'échéance de retrait est cet instant + `Duration.ofHours(72)`. C'est fidèle à la décision. `MutableClock` reçoit une méthode `advanceHours(long)` (fixture de test). Avec une horloge à minuit, 72 h valent exactement 3 jours. Variante : stocker un `Instant`, ce qui donne exactement 72 h même lors d'un changement d'heure, mais il faut alors la zone de la `Clock` pour afficher l'échéance au membre.
- **Option B : en jours.** L'échéance est `today() + 3` jours, sans heure. Selon l'heure réelle du retour, cela laisse 48 à 72 h (si l'expiration a lieu le jour J+3) ou 72 à 96 h (si elle a lieu le jour J+4). Aucun changement d'horloge n'est nécessaire.

Borne, pour les deux options : la réservation expire quand le moment courant est **strictement après** l'échéance. Le retrait exactement à l'échéance est encore accepté, comme `Loan.isOverdue` (en retard seulement après l'échéance).

**Recommandation : A avec `LocalDateTime`**, borne stricte. C'est cohérent avec `LocalDate.now(clock)`, puisque la zone est celle de la `Clock`. Le décalage d'une heure lors d'un changement d'heure est accepté et documenté. Aucune nouvelle dépendance : `java.time` suffit.

### 0.5 Détection de l'expiration et sort de l'exemplaire

Il n'y a pas de planificateur. Une réservation périmée reste READY tant que rien ne la traite.

Détection :
- **Option A : méthode explicite** `Library.expireReservations()`, appelée par l'application (comme `sendReminders()`). Tant qu'elle n'est pas appelée, le membre en retard peut encore retirer son exemplaire et le suivant reste bloqué.
- **Option B : à la demande, implicite.** Chaque opération de la façade qui touche aux réservations ou aux exemplaires (`borrow`, `reserve`, `giveBack`, `renew`) traite d'abord les réservations périmées.
- **Option C : A et B.** La méthode publique existe et les opérations de la façade l'appellent en premier.

Sort de l'exemplaire à l'expiration :
- **Option D : il passe à la réservation suivante.** L'exemplaire est libéré (`releaseReservation`), puis `copyBecameAvailable` le donne au premier WAITING du livre, qui est notifié et reçoit sa propre échéance de 72 h. S'il n'y a personne, l'exemplaire reste AVAILABLE. C'est le même chemin que `giveBack`.
- **Option E : il redevient AVAILABLE**, même si d'autres membres attendent. Cela contredit l'ordre d'arrivée.

Départ de l'échéance du membre suivant, quand l'expiration est détectée en retard (par exemple 3 jours après l'échéance) : (i) à l'instant de détection ; (ii) à l'échéance théorique de la réservation expirée. Avec (ii), la réservation du suivant peut être déjà expirée au moment où il est notifié.

**Recommandation : C + D, échéance du suivant à l'instant de détection (i).** Le membre est notifié à cet instant, il doit donc avoir 72 h pleines.

### 0.6 États de la réservation

Aujourd'hui, `Reservation` porte `active` (booléen) et `fulfilledBy`. Le PNG d'origine a `active: boolean`. Cela ne permet pas de distinguer « disponible », « retirée » et « expirée ».

**Bug latent de l'existant**, qui justifie un état « retirée » : `copySetAsideFor` retrouve une réservation satisfaite (`isFulfilled()`) dont l'exemplaire est RESERVED, sans vérifier que ce RESERVED vient encore de cette réservation. Scénario :
1. A réserve, l'exemplaire C est mis de côté pour A, A l'emprunte puis le rend.
2. B attendait : C est mis de côté pour B (RESERVED).
3. A appelle `borrow` sur le même livre. `copySetAsideFor(A)` retrouve l'ancienne réservation de A, dont `fulfilledBy` vaut C et C est RESERVED. **A obtient l'exemplaire réservé pour B.** De même, `reserve` par A est refusé à tort (« already reserved »).

Options :
- **Option A : enum `ReservationStatus`** { `WAITING`, `READY`, `COLLECTED`, `CANCELLED`, `EXPIRED` }, avec `getStatus()`. On garde `isActive()` (vrai si WAITING, sens actuel), `isFulfilled()` et `getFulfilledBy()` (sens actuel : un exemplaire a été mis de côté, même s'il a été ensuite retiré ou si la réservation a expiré). `copySetAsideFor` ne retient que READY, ce qui corrige le bug.
- **Option B : booléens supplémentaires** (`collected`, `expired`) sans enum. Moins lisible, combinaisons incohérentes possibles.
- **Option C : redéfinir `isActive()`** comme WAITING ou READY. Change le sens utilisé par `renew`, `reserve`, `copyBecameAvailable` et les tests existants (`cancelFulfilledReservationThrows`, `newReservationIsActiveAndNotFulfilled`, « Réservation R1 … active = true » dans la démo).

Questions liées :
- `cancel()` sur une réservation READY : aujourd'hui interdit (ISE, test `cancelFulfilledReservationThrows`). Faut-il permettre au membre de renoncer à un exemplaire mis de côté (libération immédiate, puis la file) ? Recommandation : hors périmètre, garder l'ISE.
- `Library.renew` est refusé quand le livre a une réservation active. Recommandation : garder WAITING seulement. Une réservation READY a déjà son exemplaire et n'attend pas celui de l'emprunteur.

**Recommandation : A**, 4e énumération, écart documenté par rapport au PNG.

### 0.7 Notification à l'expiration

- **Option A : notifier le membre** dont la réservation expire, par le `Notifier` déjà injecté dans `Reservation`.
- **Option B : ne pas notifier.**

**Recommandation : A.** Sinon le membre ne sait pas pourquoi l'exemplaire n'est plus là. Le membre suivant est notifié dans tous les cas par `fulfill`.

### 0.8 Signature de `Reservation.fulfill`

Pour calculer l'échéance, `fulfill` doit connaître le moment courant. `Reservation` n'a pas de `Clock`.

- **Option A : remplacer** `fulfill(copy)` par `fulfill(copy, now)`. Les appels dans `ReservationTest` et `ReservationNotifierMockTest` doivent être adaptés.
- **Option B : ajouter** `fulfill(copy, now)` et garder `fulfill(copy)`. Il faudrait alors une réservation READY sans échéance, ce qui crée un état incohérent.
- **Option C : injecter une `Clock`** dans le constructeur de `Reservation`. Le constructeur change aussi, et la date devient lisible à deux endroits.

**Recommandation : A.** Le temps reste fourni par `Library`, comme pour `Loan.renew(today)` et `Loan.close(returnDate, …)`.

### 0.9 Impact sur les énumérations existantes, `LibraryApp` et `LibraryAppTest`

- `CopyStatus` : aucun changement. RESERVED représente l'exemplaire d'une réservation READY.
- `LoanStatus` : aucun changement, OVERDUE et LOST restent inutilisés.
- `LibraryApp` : le scénario actuel n'est pas modifié par la fonctionnalité, puisque Paul retire l'exemplaire le jour même. Options :
  - (i) ne rien changer ;
  - (ii) ajouter une étape qui montre l'expiration. Il faut alors faire avancer `DemoClock` d'au moins 73 h (4 jours, puisqu'elle avance par jours), et mettre à jour `LibraryAppTest` et `LibraryScenarioTest` si le scénario doit rester identique.

  Si le message de `fulfill` mentionne l'échéance de retrait (recommandé, R10), la sortie de la démo change, mais `LibraryAppTest` ne vérifie que l'en-tête de l'e-mail : il reste vert.

  **Recommandation : (i).** L'expiration est couverte par les tests unitaires.

## 1. Objectif

Compléter le cycle de réservation existant :
- limiter chaque membre à 3 réservations actives ;
- donner à la réservation un état explicite, dont « disponible » (exemplaire mis de côté) ;
- faire expirer une réservation disponible dont l'exemplaire n'est pas retiré sous **72 heures**, puis passer l'exemplaire au membre suivant de la file.

Le reste du comportement (file par ordre d'arrivée, mise de côté au retour, priorité du membre servi dans `borrow`) est conservé.

Cette spécification applique les recommandations de la section 0. Une règle qui dépend d'un choix différent le signale entre crochets.

## 2. Règles métier

- **R1** Une réservation a un statut `ReservationStatus` :
  - `WAITING` : en attente, état initial ;
  - `READY` : disponible, un exemplaire est mis de côté ;
  - `COLLECTED` : l'exemplaire a été emprunté par le membre ;
  - `CANCELLED` ;
  - `EXPIRED`.

  Transitions autorisées : WAITING → READY (`fulfill`), WAITING → CANCELLED (`cancel`), READY → COLLECTED (emprunt), READY → EXPIRED (expiration). COLLECTED, CANCELLED et EXPIRED sont définitifs. Toute autre transition lève `IllegalStateException`.
- **R2** `isActive()` est vrai si et seulement si le statut est WAITING (sens actuel inchangé). `isFulfilled()` est vrai dès qu'un exemplaire a été mis de côté (READY, COLLECTED ou EXPIRED), comme aujourd'hui.
- **R3** `reserve(isbn, memberId)` reste possible seulement si aucun exemplaire du livre n'est AVAILABLE [0.2 option A]. Les refus existants sont conservés : le membre détient le livre, attend déjà ce livre (WAITING), ou a une réservation READY sur ce livre.
- **R4** Un membre a au plus `Library.MAX_ACTIVE_RESERVATIONS` (3) réservations dont le statut est WAITING ou READY, tous livres confondus [0.3 option B]. Une 4e réservation lève `IllegalStateException` et ne crée rien (pas de réservation, pas de numéro consommé, pas de notification). La limite est vérifiée après les contrôles de R3.
- **R5** La file d'attente d'un livre est formée de ses réservations WAITING, dans l'ordre de création. Quand un exemplaire devient AVAILABLE (retour, ajout par le bibliothécaire, expiration), il est donné à la première réservation WAITING du livre (comportement existant).
- **R6** Quand une réservation passe à READY, elle enregistre `readyAt` (le moment courant `Library.now()`, soit `LocalDateTime.now(clock)`) et `pickupDeadline` = `readyAt + Reservation.PICKUP_DELAY` (**72 heures**) [0.4 option A]. L'exemplaire passe à RESERVED et le membre est notifié (comportement existant).
- **R7** `borrow(isbn, memberId)` utilise d'abord l'exemplaire d'une réservation **READY** du membre pour ce livre. La réservation passe alors à COLLECTED. Une réservation COLLECTED ou EXPIRED ne donne plus droit à aucun exemplaire, ce qui corrige le bug décrit en 0.6.
- **R8** Une réservation READY est périmée quand `now` est strictement après `pickupDeadline`. Le retrait exactement à l'échéance est accepté.
- **R9** `Library.expireReservations()` traite toutes les réservations READY périmées, dans l'ordre de création. Pour chacune :
  1. la réservation passe à EXPIRED ;
  2. le membre est notifié de l'expiration [0.7 option A] ;
  3. si l'exemplaire est encore RESERVED, il est libéré (`releaseReservation`) puis donné à la réservation WAITING suivante du livre (R5), dont l'échéance part de l'instant de traitement [0.5 option D (i)] ; sinon il reste AVAILABLE ;
  4. si l'exemplaire n'est plus RESERVED (par exemple marqué LOST entre-temps), son statut n'est pas modifié.

  La méthode renvoie le nombre de réservations expirées.
- **R10** Le message de mise à disposition (`fulfill`) contient le titre, l'id de l'exemplaire (déjà le cas) et l'échéance de retrait. Le message d'expiration contient le titre du livre.
- **R11** `borrow`, `reserve`, `giveBack` et `renew` appellent `expireReservations()` avant tout autre traitement [0.5 option C]. Les contrôles d'arguments (ISBN, membre ou exemplaire inconnu, IAE) restent prioritaires : une donnée invalide lève IAE sans traiter les expirations.
- **R12** `Library.renew` reste refusé seulement si le livre a une réservation WAITING. Une réservation READY ne bloque pas le renouvellement.
- **R13** `cancel()` n'est possible que depuis WAITING (comportement actuel). Une réservation READY ne peut pas être annulée.
- **R14** Le temps vient toujours de la `Clock` injectée dans `Library` (`today()` pour les dates, `now()` pour les instants). `Reservation` ne lit jamais l'horloge elle-même.

## 3. Cas limites

Horloge de départ : 2026-01-05T00:00 (UTC, `MutableClock`). Un exemplaire C du livre EJ est emprunté par Alice (M1). Sam (M2) réserve EJ. Alice rend C le 2026-01-05T00:00, donc la réservation de Sam est READY avec `pickupDeadline` = **2026-01-08T00:00** (+72 h).

| # | Situation | Résultat attendu |
|---|---|---|
| C1 | Sam emprunte EJ le 2026-01-08T00:00 (exactement à l'échéance) | Emprunt de C accepté, réservation COLLECTED |
| C2 | Sam emprunte EJ le 2026-01-08T00:01 (1 minute après) | Réservation EXPIRED, C redevient AVAILABLE (personne d'autre n'attend) et Sam l'emprunte comme un exemplaire libre. Sam reçoit le message d'expiration. |
| C3 | Comme C2, mais Paul (M3) attendait aussi EJ | Au premier appel de façade après l'échéance, la réservation de Sam expire et C est mis de côté pour Paul (échéance = instant de traitement + 72 h, Paul notifié). `borrow(EJ, M2)` lève ISE (aucun exemplaire disponible pour Sam). |
| C4 | `expireReservations()` le 2026-01-07T23:59 | Renvoie 0, rien ne change, aucune notification |
| C5 | `expireReservations()` le 2026-01-10T00:00 (détection tardive), Paul attend | Renvoie 1. Échéance de Paul = 2026-01-13T00:00. |
| C6 | `expireReservations()` appelé deux fois de suite après l'échéance | 1 puis 0 ; une seule notification d'expiration |
| C7 | Sam a 3 réservations WAITING (3 livres) et en demande une 4e | ISE, aucune réservation créée |
| C8 | Sam a 2 WAITING + 1 READY et en demande une 4e | ISE [0.3 option B] |
| C9 | Sam a 2 WAITING + 1 COLLECTED + 1 CANCELLED + 1 EXPIRED | 3e réservation active acceptée, une 4e refusée |
| C10 | Sam a 3 réservations actives, l'une est annulée | Une nouvelle réservation est acceptée |
| C11 | Sam a 3 réservations actives, l'une expire au début de `reserve` | La nouvelle réservation est acceptée, puisque l'expiration est traitée d'abord (R11) |
| C12 | A emprunte C via sa réservation, le rend ; C est mis de côté pour B ; A appelle `borrow(EJ)` | ISE (aucun exemplaire disponible pour A), C reste RESERVED pour B. `reserve(EJ, A)` est accepté (A n'a plus de réservation active sur EJ). |
| C13 | L'exemplaire d'une réservation READY est marqué LOST, puis l'échéance passe | Réservation EXPIRED, C reste LOST, la file n'est pas servie |
| C14 | Livre sans exemplaire, ou tous ses exemplaires LOST | `reserve` accepté [0.2 option A] |
| C15 | `cancel()` sur une réservation READY | ISE, statut et exemplaire inchangés |
| C16 | Réservation READY sur le livre, Alice détient un autre exemplaire et demande `renew` | Accepté (R12) |
| C17 | `fulfill(copy, null)` ou `expire(null)` | IAE |
| C18 | `expire(now)` sur une réservation READY avec `now` ≤ `pickupDeadline`, ou sur une réservation qui n'est pas READY | ISE |
| C19 | Avec `advanceDays` seulement : retrait le 2026-01-07, puis le 2026-01-08 | Accepté les deux fois (avant puis à l'échéance). Le 2026-01-09, la réservation est expirée. |

## 4. Critères d'acceptation

- **CA1** Une nouvelle réservation a le statut WAITING, `isActive()` vrai, `isFulfilled()` faux, et `getReadyAt()` et `getPickupDeadline()` vides.
- **CA2** `fulfill(copy, now)` passe la réservation à READY, l'exemplaire à RESERVED, `readyAt` à `now` et `pickupDeadline` à `now + 72h`. Il notifie une fois le membre avec un message qui contient le titre, l'id de l'exemplaire et l'échéance.
- **CA3** `Reservation.PICKUP_DELAY` vaut `Duration.ofHours(72)`.
- **CA4** `fulfill` et `cancel` sur une réservation qui n'est pas WAITING lèvent ISE sans changer son statut ni celui de l'exemplaire. `fulfill(copy, null)` lève IAE.
- **CA5** `Library.giveBack` d'un exemplaire attendu passe la plus ancienne réservation WAITING du livre à READY, avec `readyAt` = `library.now()`.
- **CA6** `borrow` par le membre d'une réservation READY lui prête l'exemplaire mis de côté et passe la réservation à COLLECTED.
- **CA7** (régression du bug 0.6) Après C12, `borrow(EJ, A)` lève ISE, l'exemplaire reste RESERVED pour B et la réservation de B reste READY. `reserve(EJ, A)` crée une réservation WAITING.
- **CA8** `reserve` lève ISE quand le membre a déjà 3 réservations WAITING ou READY (C7, C8). Aucune réservation n'est ajoutée à `getReservations()`.
- **CA9** Les réservations COLLECTED, CANCELLED et EXPIRED ne comptent pas dans la limite (C9, C10).
- **CA10** Le retrait exactement à `pickupDeadline` (readyAt + 72 h) est accepté (C1). Une minute après, la réservation est EXPIRED (C2).
- **CA11** `expireReservations()` renvoie le nombre de réservations expirées, passe chacune à EXPIRED et notifie son membre une fois (C4, C6).
- **CA12** À l'expiration, l'exemplaire est mis de côté pour la réservation WAITING suivante du livre, dont le membre est notifié et dont l'échéance part de l'instant de traitement (C3, C5). S'il n'y a personne, l'exemplaire est AVAILABLE.
- **CA13** `borrow`, `reserve`, `giveBack` et `renew` traitent les expirations avant leur propre logique (C3, C11). Avec un ISBN, un membre ou un id d'exemplaire inconnu, ils lèvent IAE sans expirer de réservation.
- **CA14** L'expiration d'une réservation dont l'exemplaire n'est plus RESERVED ne change pas le statut de cet exemplaire (C13).
- **CA15** `Library.renew` est accepté quand le livre n'a que des réservations READY (C16) et reste refusé avec une réservation WAITING (test existant).
- **CA16** `reserve` reste accepté pour un livre sans exemplaire disponible, y compris sans exemplaire du tout (test existant `bookWithoutAnyCopyCannotBeBorrowedButCanBeReserved`).
- **CA17** `Library.now()` renvoie `LocalDateTime.now(clock)` dans la zone de la `Clock`.
- **CA18** `getStatus()` suit exactement les transitions de R1. Un test paramétré vérifie que chaque transition non listée lève ISE.
- **CA19** Les tests existants passent, après adaptation des seuls appels `fulfill(copy)` en `fulfill(copy, now)`. `LibraryAppTest` et `LibraryScenarioTest` passent sans modification.

## 5. Classes et interfaces existantes réutilisées

| Élément | Usage |
|---|---|
| `Clock` (injectée dans `Library`) | Seule source du temps : `today()` existant, `now()` ajouté |
| `Notifier` (injecté dans `Library`, transmis à `Reservation`) | Message de mise à disposition (existant) et message d'expiration (nouveau). Aucun nouveau notifier. |
| `BookCopy.markReserved()` / `releaseReservation()` | Mise de côté et libération : aucune nouvelle transition, `CopyStatus` inchangé |
| `Library.copyBecameAvailable(copy)` | Sert la file après un retour, un ajout ou une expiration (R5, R9) |
| `Library.copySetAsideFor` (privée) | Restreinte aux réservations READY |
| `Librarian.addCopy` | Inchangé, sert la file via `copyBecameAvailable` |
| `Validation.requireNonNull` | Validation de `now` dans `fulfill`, `expire` et `isExpiredAt` |
| Fixtures `MutableClock`, `RecordingNotifier`, `TestBooks`, `TestMembers`, Mockito dans `LibraryTest` | Tests de la fonctionnalité |
| `LoanPolicy`, `FineCalculator`, `Money` | Non concernés : pas de montant ni de règle d'emprunt nouvelle. `LoanPolicy` n'est pas modifiée [0.3 option (i)]. |

## 6. Classes et méthodes publiques à ajouter ou modifier

### Nouvelle énumération `ReservationStatus`

```java
public enum ReservationStatus { WAITING, READY, COLLECTED, CANCELLED, EXPIRED }
```

### `Reservation` (modifiée)

```java
public static final Duration PICKUP_DELAY = Duration.ofHours(72);

public ReservationStatus getStatus();
public boolean isActive();                            // inchangé : status == WAITING
public boolean isFulfilled();                         // inchangé : un exemplaire a été mis de côté
public Optional<BookCopy> getFulfilledBy();           // inchangé
public Optional<LocalDateTime> getReadyAt();
public Optional<LocalDateTime> getPickupDeadline();
public boolean isExpiredAt(LocalDateTime now);        // READY et now.isAfter(pickupDeadline) ; IAE si now est null

public void cancel();                                 // inchangé : ISE sauf depuis WAITING
public void fulfill(BookCopy copy, LocalDateTime now); // remplace fulfill(BookCopy) [0.8 option A]
public void expire(LocalDateTime now);                // READY -> EXPIRED, notifie ; IAE si null,
                                                      // ISE si pas READY ou si now <= pickupDeadline
void markCollected();                                 // package-private, READY -> COLLECTED, ISE sinon
```

Le champ `active` est remplacé par `status`. `expire` ne touche pas à l'exemplaire : c'est `Library` qui le libère et sert la file (R9). `toString()` affiche `status` à la place de `active`.

### `Library` (modifiée)

```java
public static final int MAX_ACTIVE_RESERVATIONS = 3;

public LocalDateTime now();                 // LocalDateTime.now(clock)
public int expireReservations();            // R9

public Loan borrow(String isbn, String memberId);         // R7, R11
public Reservation reserve(String isbn, String memberId); // R3, R4, R11
public Loan giveBack(String copyId);                      // R11
public Loan renew(String copyId);                         // R11, R12 (signatures inchangées)

void copyBecameAvailable(BookCopy copy);    // appelle fulfill(copy, now())
```

`Librarian` : pas de changement de signature.

### Fixture de test

`MutableClock` : ajouter `void advanceHours(long hours)` et `void setNow(LocalDateTime now)`, sans changer `setToday` ni `advanceDays`.

## 7. Impact sur la documentation

### src/docs/DIAGRAMME.md

- **Section 1 (Mermaid)** :
  - ajouter l'énumération `ReservationStatus` ;
  - dans `Reservation`, remplacer `-active : boolean` par `-status : ReservationStatus`, et ajouter `-readyAt : LocalDateTime`, `-pickupDeadline : LocalDateTime`, `+PICKUP_DELAY = 72h$`, `+fulfill(copy, now)`, `+expire(now)`, `+isExpiredAt(now) boolean`, `+getStatus() ReservationStatus` ;
  - dans `Library`, ajouter `+MAX_ACTIVE_RESERVATIONS = 3$`, `+now() LocalDateTime`, `+expireReservations() int` ;
  - ajouter la relation `Reservation --> ReservationStatus`.
- **Section 2.1** : ajouter une ligne `ReservationStatus` (WAITING, READY, COLLECTED, CANCELLED, EXPIRED).
- **Section 2.5** : réécrire la ligne `Reservation` (statuts, échéance de retrait de 72 h, expiration notifiée).
- **Section 2.6** : ligne `Library`, ajouter :
  - la limite de 3 réservations WAITING ou READY ;
  - `expireReservations()` et son appel au début de `borrow`, `reserve`, `giveBack` et `renew` ;
  - le passage de l'exemplaire expiré à la réservation suivante ;
  - `now()`.
- **Section 4.1** : écart « `ReservationStatus` ajoutée », absente du PNG (3 énumérations), avec la justification de 0.6.
- **Section 4.2** :
  - écart « `Reservation.active` remplacé par `status` » ;
  - écart « `fulfill(copy, now)` au lieu de `fulfill(copy)` » ;
  - ajout de `expire`, `isExpiredAt`, `getReadyAt`, `getPickupDeadline`, `Library.now()`, `expireReservations()` et `MAX_ACTIVE_RESERVATIONS`.
- **Section 4.3** : ajouter la relation `Reservation → ReservationStatus`.

### CLAUDE.md

- Liste des énumérations : ajouter `ReservationStatus`, en précisant qu'il s'ajoute aux 3 énumérations du diagramme d'origine.
- Puce `Reservation` :
  - statuts et transitions ;
  - `fulfill(copy, now)` fixe une échéance de retrait de 72 h (`PICKUP_DELAY`) ;
  - `expire(now)` ;
  - `isActive()` signifie WAITING ;
  - `cancel` depuis WAITING seulement.
- Puce `Library` :
  - `now()` = `LocalDateTime.now(clock)` ;
  - `reserve` limité à `MAX_ACTIVE_RESERVATIONS` (3) réservations WAITING ou READY ;
  - `borrow` passe la réservation à COLLECTED ;
  - `expireReservations()`, appelée au début de `borrow`, `reserve`, `giveBack` et `renew`, et l'exemplaire expiré qui va à la réservation suivante.
- Fixtures : `MutableClock.advanceHours(n)` et `setNow(dateTime)`.
- `LibraryApp` et `LibraryAppTest` : aucun changement si 0.9 (i) est retenu.
