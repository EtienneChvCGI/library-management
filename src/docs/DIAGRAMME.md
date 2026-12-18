# Diagramme de classes — Gestion de bibliothèque

Ce document décrit le modèle **tel qu'il est implémenté** dans le package `com.example.library`. Le diagramme d'origine est [4ff5628ea0244ec3f86b242955e4117a.png](4ff5628ea0244ec3f86b242955e4117a.png). La section 4 liste les écarts avec ce diagramme et leur justification.

Conventions du code :

- `IllegalArgumentException` signale une donnée invalide ou introuvable, `IllegalStateException` une opération interdite dans l'état courant.
- Les montants sont des `BigDecimal` arrondis à 2 décimales en `HALF_EVEN`, jamais des `double`.
- Aucune classe ne redéfinit `equals` : les objets sont comparés par identité.
- La date du jour (`today()`) et l'instant courant (`now()`) viennent d'une `java.time.Clock` injectée dans `Library`.
- Les listes exposées sont non modifiables.

## 1. Diagramme du code final

```mermaid
classDiagram
    direction LR

    class MembershipType {
        <<enumeration>>
        REGULAR
        STUDENT
        PREMIUM
    }
    class LoanStatus {
        <<enumeration>>
        ACTIVE
        RETURNED
        OVERDUE
        LOST
    }
    class CopyStatus {
        <<enumeration>>
        AVAILABLE
        BORROWED
        RESERVED
        LOST
    }
    class ReservationStatus {
        <<enumeration>>
        WAITING
        READY
        COLLECTED
        CANCELLED
        EXPIRED
    }

    class Library {
        +REMINDER_DAYS_BEFORE_DUE = 2$
        +MAX_ACTIVE_RESERVATIONS = 3$
        -name : String
        +addBook(book)
        +registerMember(member)
        +borrow(isbn, memberId) Loan
        +giveBack(copyId) Loan
        +renew(copyId) Loan
        +reserve(isbn, memberId) Reservation
        +cancelReservation(reservationId, memberId) Reservation
        +findReservation(id) Optional~Reservation~
        +search(criteria) List~Book~
        +sendReminders() int
        +expireReservations() int
        +today() LocalDate
        +now() LocalDateTime
    }
    class Librarian {
        -id : String
        -name : String
        +addCopy(book) BookCopy
        +removeCopy(copyId)
        +collectFine(fine)
        +getCollectedFines() BigDecimal
    }
    class SearchCriteria {
        <<record>>
        titleContains : String
        authorName : String
        categoryCode : String
        availableOnly : boolean
        +any()$ SearchCriteria
        +withTitle(text) SearchCriteria
        +withAuthor(name) SearchCriteria
        +withCategory(code) SearchCriteria
        +onlyAvailable() SearchCriteria
    }
    class LoanPolicy {
        -maxLoans : int
        -loanDays : int
        -maxRenewals : int
        +standard()$ LoanPolicy
        +canBorrow(member) boolean
        +dueDate(from) LocalDate
    }

    class Author {
        -id : String
        -name : String
        -birthYear : int
        +getBooks() List~Book~
    }
    class Category {
        -code : String
        -label : String
        +getBooks() List~Book~
    }
    class Book {
        -isbn : String
        -title : String
        -publicationYear : int
        +addAuthor(author)
        +addCopy(copyId) BookCopy
        +availableCopies() int
    }
    class BookCopy {
        -copyId : String
        -status : CopyStatus
        +markBorrowed()
        +markReturned()
        +markReserved()
        +releaseReservation()
        +markLost()
    }

    class Member {
        <<abstract>>
        -id : String
        -name : String
        -email : String
        -type : MembershipType
        +maxLoans()* int
        +unpaidFines() BigDecimal
        +getLoans() List~Loan~
        +getBorrowedBooks() List~Book~
    }
    class RegularMember {
        +MAX_LOANS = 3$
        +maxLoans() int
    }
    class StudentMember {
        +MAX_LOANS = 5$
        -school : String
        +maxLoans() int
    }
    class PremiumMember {
        +MAX_LOANS = 10$
        -subscriptionEnd : LocalDate
        +maxLoans() int
    }

    class Loan {
        -id : String
        -borrowedAt : LocalDate
        -dueDate : LocalDate
        -returnedAt : LocalDate
        -status : LoanStatus
        -renewals : int
        +renew(today)
        +isOverdue(date) boolean
        +close(returnDate, calculator)
        +sendReminder(today, notifier)
        +getFine() Optional~Fine~
    }
    class Fine {
        -id : String
        -amount : BigDecimal
        -paid : boolean
        +pay()
    }
    class FineCalculator {
        <<interface>>
        +compute(daysLate) BigDecimal
    }
    class StandardFineCalculator {
        -ratePerDay : BigDecimal = 0.20
        -cap : BigDecimal = 10.00
        +compute(daysLate) BigDecimal
    }

    class Notifier {
        <<interface>>
        +send(member, message)
    }
    class EmailNotifier {
        -smtpHost : String
        +send(member, message)
    }
    class Reservation {
        -id : String
        -createdAt : LocalDate
        -status : ReservationStatus
        -readyAt : LocalDateTime
        -pickupDeadline : LocalDateTime
        +PICKUP_DELAY = 72h$
        +cancel()
        +fulfill(copy, now)
        +expire(now)
        +isExpiredAt(now) boolean
        +getStatus() ReservationStatus
        +isFulfilled() boolean
    }

    Library "1" o-- "*" Member : membres
    Library "1" o-- "*" Book : catalogue
    Library "1" --> "1" LoanPolicy : applique
    Library "1" --> "*" Loan : emprunts
    Library "1" --> "*" Reservation : réservations
    Library --> FineCalculator : calcule les amendes
    Library --> Notifier : notifie
    Library ..> SearchCriteria : search
    Librarian "*" -- "1" Library : travaille dans

    Author "1..*" -- "*" Book : écrit
    Book "*" -- "1" Category : classé dans
    Book "1" *-- "*" BookCopy : exemplaires

    Member <|-- RegularMember
    Member <|-- StudentMember
    Member <|-- PremiumMember
    Member --> MembershipType

    Loan "*" --> "1" BookCopy : concerne
    Member "1" -- "*" Loan : emprunte
    Loan --> LoanPolicy : règles
    Loan "1" *-- "0..1" Fine : génère
    Loan ..> FineCalculator : close
    Loan ..> Notifier : rappel d'échéance

    Reservation "*" --> "1" Member : réserve
    Reservation "*" --> "1" Book : porte sur
    Reservation --> Notifier : notifie
    Reservation --> ReservationStatus

    FineCalculator <|.. StandardFineCalculator
    Notifier <|.. EmailNotifier
```

`Money`, `Validation` et `LibraryApp` n'apparaissent pas dans ce diagramme. Ce sont des classes techniques (voir la section 2.7).

## 2. Classes

### 2.1 Énumérations

| Énumération | Valeurs | Usage |
|---|---|---|
| `MembershipType` | REGULAR, STUDENT, PREMIUM | Type d'un membre, fixé par sa sous-classe |
| `LoanStatus` | ACTIVE, RETURNED, OVERDUE, LOST | Statut d'un emprunt. Seuls ACTIVE et RETURNED sont utilisés. |
| `CopyStatus` | AVAILABLE, BORROWED, RESERVED, LOST | Statut d'un exemplaire |
| `ReservationStatus` | WAITING, READY, COLLECTED, CANCELLED, EXPIRED | Statut d'une réservation. Transitions : WAITING → READY ou CANCELLED, READY → COLLECTED, EXPIRED ou CANCELLED. COLLECTED, CANCELLED et EXPIRED sont finaux. |

### 2.2 Catalogue

| Classe | Rôle | Points clés |
|---|---|---|
| `Author` | Auteur (`id`, `name`, `birthYear`) | `getBooks()` en lecture seule. La liste est remplie par `Book`. |
| `Category` | Catégorie (`code`, `label`) | `getBooks()` en lecture seule. La liste est remplie par `Book`. |
| `Book` | Livre (`isbn`, `title`, `publicationYear`) | Le constructeur exige un auteur et une catégorie. `addAuthor` refuse les doublons. `addCopy(copyId)` crée l'exemplaire et refuse un id déjà présent dans le livre. `availableCopies()` compte les exemplaires AVAILABLE. |
| `BookCopy` | Exemplaire (`copyId`, `book`, `status`) | `markBorrowed` et `markReserved` partent de AVAILABLE. `markReturned` part de BORROWED, `releaseReservation` de RESERVED. `markLost` part de tout statut sauf LOST. Un exemplaire réservé doit être libéré avant d'être emprunté. |

### 2.3 Membres

| Classe | Rôle | Points clés |
|---|---|---|
| `Member` (abstraite) | `id`, `name`, `email`, `type` | L'id et le nom ne doivent pas être vides. L'e-mail ne doit pas être vide et doit contenir `@`. `maxLoans()` est abstraite. `unpaidFines()` additionne les amendes impayées. `getLoans()` et `getBorrowedBooks()` sont en lecture seule. Ces listes ne sont modifiées que par `Loan`. |
| `RegularMember` | Membre standard | `maxLoans()` = 3 |
| `StudentMember` | Étudiant (`school`) | `maxLoans()` = 5 |
| `PremiumMember` | Abonné (`subscriptionEnd`) | `maxLoans()` = 10 |

### 2.4 Emprunts et amendes

| Classe | Rôle | Points clés |
|---|---|---|
| `LoanPolicy` | Règles d'emprunt | `standard()` vaut 10 emprunts, 14 jours et 2 renouvellements. `dueDate(from)` renvoie `from + loanDays`. `canBorrow(member)` est faux si le membre a une amende impayée ou détient déjà `min(maxLoans, member.maxLoans())` livres. |
| `Loan` | Emprunt d'un exemplaire par un membre | Le constructeur marque l'exemplaire BORROWED et inscrit l'emprunt chez le membre. `renew(today)` ajoute `loanDays` à l'échéance ; il est refusé si l'emprunt est clos, en retard, ou déjà renouvelé `maxRenewals` fois. `isOverdue(date)` est vrai pour un emprunt actif quand la date dépasse l'échéance. `close(returnDate, calculator)` remet l'exemplaire en rayon, passe l'emprunt à RETURNED et crée une `Fine` si le montant est positif. `sendReminder(today, notifier)` envoie un rappel ou un avis de retard. |
| `Fine` | Amende (`id`, `amount`, `paid`) | `pay()` lève une ISE si l'amende est déjà payée. |
| `FineCalculator` (interface) | Calcul d'une amende | `compute(long daysLate): BigDecimal` |
| `StandardFineCalculator` | Implémentation par défaut | 0,20 par jour de retard, plafonné à 10,00. Le taux garde sa précision ; seul le résultat est arrondi. |

### 2.5 Notification et réservation

| Classe | Rôle | Points clés |
|---|---|---|
| `Notifier` (interface) | Envoi d'un message à un membre | `send(member, message)`. L'implémentation est toujours injectée. |
| `EmailNotifier` | E-mail simulé (`smtpHost`) | Écrit le message sur `System.out`, ou sur un `PrintStream` fourni. N'envoie rien. |
| `Reservation` | Réservation d'un livre par un membre (`status` : `ReservationStatus`) | Elle naît WAITING. `isActive()` est vrai seulement en WAITING (file d'attente) ; `isFulfilled()` est vrai dès qu'un exemplaire a été mis de côté, même s'il a ensuite été retiré, si la réservation a expiré ou si elle a été annulée depuis READY. `fulfill(copy, now)` exige le statut WAITING et un exemplaire AVAILABLE du même livre : elle le passe à RESERVED, passe à READY avec `readyAt = now` et `pickupDeadline = now + PICKUP_DELAY` (72 h), puis notifie le membre. `isExpiredAt(now)` est vrai pour une réservation READY quand `now` est strictement après l'échéance (le retrait à l'échéance exacte reste permis). `expire(now)` passe une réservation READY dont l'échéance est dépassée à EXPIRED et notifie le membre ; l'exemplaire est laissé à `Library`. `cancel()` est possible depuis WAITING ou READY ; elle ne notifie personne et conserve l'historique (`readyAt`, `pickupDeadline`, `isFulfilled()`, `getFulfilledBy()`). L'exemplaire mis de côté est laissé à `Library` (`cancelReservation`). Le passage à COLLECTED est fait par `Library.borrow` (méthode package-private `markCollected`). Toute transition interdite lève une ISE. |

### 2.6 Façade

| Classe | Rôle | Points clés |
|---|---|---|
| `Library` | Point d'entrée : `name`, `LoanPolicy`, `FineCalculator`, `Notifier` et `Clock` injectés | Le catalogue est indexé par ISBN et les membres par id, sans doublons. `today()` et `now()` lisent la `Clock`. `borrow`, `reserve`, `giveBack`, `renew` et `cancelReservation` appellent d'abord `expireReservations()`, juste après les contrôles qui lèvent une IAE. `borrow` vérifie ensuite les amendes impayées, la limite d'emprunts et la disponibilité, sert d'abord l'exemplaire mis de côté par une réservation READY du membre et passe cette réservation à COLLECTED. `giveBack` clôt l'emprunt (avec une amende en cas de retard) et attribue l'exemplaire à la plus ancienne réservation WAITING du livre. `renew` est refusé seulement si le livre a une réservation WAITING (une READY ne bloque pas). `reserve` n'est possible que si aucun exemplaire n'est disponible, si le membre ne détient pas déjà le livre, ne l'attend pas déjà et n'a pas d'exemplaire mis de côté ; vérifiée après ces refus, la limite `MAX_ACTIVE_RESERVATIONS` (3 réservations WAITING ou READY, tous livres confondus) s'applique. `expireReservations()` fait expirer, dans l'ordre de création, les réservations READY dont l'échéance est strictement dépassée, libère l'exemplaire encore RESERVED et le donne à la réservation WAITING suivante (échéance calculée à partir de l'instant de traitement) ; elle renvoie le nombre d'expirations. `cancelReservation(reservationId, memberId)` annule une réservation WAITING ou READY au nom de son titulaire : IAE si l'id est vide ou inconnu, si le membre est inconnu ou si la réservation appartient à un autre membre ; ISE depuis COLLECTED, CANCELLED ou EXPIRED (y compris une expiration traitée au début de l'appel). Un exemplaire mis de côté encore RESERVED passe à la réservation WAITING suivante du livre (échéance de 72 h à partir de maintenant, membre notifié) ou redevient AVAILABLE ; le membre qui annule n'est pas notifié. `findReservation(id)` renvoie un `Optional<Reservation>`, vide si l'id est null ou inconnu. `sendReminders` traite les emprunts en retard ou dont l'échéance tombe dans les 2 jours. |
| `Librarian` | Bibliothécaire (`id`, `name`) | S'inscrit auprès de sa bibliothèque. `addCopy(book)` génère l'id `<isbn>-<n>`, unique dans toute la bibliothèque, et sert une réservation en attente. `removeCopy(copyId)` ne retire qu'un exemplaire AVAILABLE ou LOST. `collectFine(fine)` encaisse une amende de sa bibliothèque ; `getCollectedFines()` renvoie le total encaissé. |
| `SearchCriteria` (record) | Critères de recherche | `any().withTitle(..).withAuthor(..).withCategory(..).onlyAvailable()`. Les filtres ignorent la casse, et un filtre absent accepte tout. |

### 2.7 Classes techniques

| Classe | Rôle |
|---|---|
| `Money` (package-private) | Arrondit les montants à 2 décimales en HALF_EVEN et vérifie qu'ils sont positifs ou nuls. |
| `Validation` (package-private) | `requireText` et `requireNonNull` pour valider les arguments. |
| `LibraryApp` | Démonstration en console (`main`) : rejoue le scénario complet étape par étape, avec une horloge interne (`DemoClock`) qui fait avancer la date. |

## 3. Relations

| Relation | Type | Multiplicité | Navigation | Réalisation dans le code |
|---|---|---|---|---|
| `RegularMember`, `StudentMember`, `PremiumMember` → `Member` | Héritage | — | — | Chaque sous-classe passe son `MembershipType` au constructeur. |
| `EmailNotifier` → `Notifier`, `StandardFineCalculator` → `FineCalculator` | Implémentation | — | — | `implements` |
| `Library` ◇ `Member` (membres) | Agrégation | 1 — * | Library → Member | `Map<String, Member>`, via `registerMember` |
| `Library` ◇ `Book` (catalogue) | Agrégation | 1 — * | Library → Book | `Map<String, Book>`, via `addBook` |
| `Library` → `LoanPolicy` (applique) | Association | 1 — 1 | Library → LoanPolicy | Injectée par le constructeur |
| `Library` → `Loan`, `Reservation` | Association | 1 — * | Library → Loan / Reservation | Listes internes, alimentées par `borrow` et `reserve` |
| `Library` → `FineCalculator`, `Notifier`, `Clock` | Association | 1 — 1 | Library → … | Injectés par le constructeur |
| `Librarian` — `Library` (travaille dans) | Association | * — 1 | Dans les deux sens | Le constructeur appelle `library.addLibrarian(this)`. |
| `Author` — `Book` (écrit) | Association | 1..* — * | Dans les deux sens | Le constructeur de `Book` et `addAuthor` appellent `Author.addBook`. |
| `Book` → `Category` (classé dans) | Association | * — 1 | Dans les deux sens | `Category.addBook` est appelée par le constructeur de `Book`. |
| `Book` ◆ `BookCopy` (exemplaires) | Composition | 1 — * | Dans les deux sens | Seul `Book.addCopy` crée un `BookCopy` (constructeur package-private). |
| `Loan` → `BookCopy` (concerne) | Association | * — 1 | Loan → BookCopy | Champ `copy` |
| `Member` — `Loan` (emprunte) | Association | 1 — * | Dans les deux sens | Le constructeur de `Loan` appelle `member.addLoan`. |
| `Loan` → `LoanPolicy` | Association | * — 1 | Loan → LoanPolicy | Utilisée pour l'échéance et les renouvellements |
| `Loan` ◆ `Fine` (génère) | Composition | 1 — 0..1 | Loan → Fine | Créée par `close` si le montant est positif |
| `Loan` ⇢ `FineCalculator` | Dépendance | — | — | Paramètre de `close` |
| `Loan` ⇢ `Notifier` (rappel d'échéance) | Dépendance | — | — | Paramètre de `sendReminder` |
| `Reservation` → `Member` (réserve) | Association | * — 1 | Reservation → Member | Champ `member` |
| `Reservation` → `Book` (porte sur) | Association | * — 1 | Reservation → Book | Champ `book` |
| `Reservation` → `Notifier` | Association | * — 1 | Reservation → Notifier | Injecté par le constructeur |
| `Reservation` → `ReservationStatus` | Association | * — 1 | Reservation → ReservationStatus | Champ `status` |
| `Library` ⇢ `SearchCriteria` | Dépendance | — | — | Paramètre de `search` |

## 4. Écarts par rapport au diagramme d'origine

### 4.1 Classes

| Écart | Diagramme d'origine | Code | Justification |
|---|---|---|---|
| **`RegularMember` ajoutée** | `Member` est abstraite avec 2 sous-classes, alors que `MembershipType.REGULAR` existe. | 3 sous-classes | Sans cette classe, aucun membre ne peut avoir le type REGULAR, puisque `Member` est abstraite. Elle a été ajoutée à la demande, avec une limite de 3 emprunts. |
| `SearchCriteria` ajouté | `search(criteria)` sans type | Record immuable avec des méthodes `with…` | Donne un type au paramètre et rend la recherche combinable et testable. |
| **`ReservationStatus` ajoutée** | Absente : 3 énumérations, `Reservation` n'a qu'un booléen `active` | 4 énumérations | Distingue une réservation en attente, disponible (exemplaire mis de côté), retirée, annulée ou expirée. Corrige le bug où une réservation déjà retirée donnait encore droit à un exemplaire mis de côté pour un autre membre. |
| `Money`, `Validation`, `LibraryApp` | Absentes | Classes techniques | Évitent de dupliquer l'arrondi et la validation, et fournissent la démonstration. Elles ne font pas partie du modèle métier. |

### 4.2 Attributs et méthodes

| Écart | Diagramme d'origine | Code | Justification |
|---|---|---|---|
| **`Library.reserve(isbn, memberId)`** | Absente : aucune classe ne crée de `Reservation` | Méthode de la façade | Sans elle, le cycle de réservation n'a pas de point d'entrée. Elle centralise aussi les règles : aucun exemplaire disponible, pas de doublon, livre non détenu, pas d'exemplaire déjà mis de côté, au plus `MAX_ACTIVE_RESERVATIONS` (3) réservations WAITING ou READY par membre. |
| `Library.renew(copyId)` | Absente | Renouvellement par la façade | Applique la règle « renouvellement refusé quand une réservation en attente (WAITING) existe », que `Loan` ne peut pas vérifier seule. |
| `Library.sendReminders()`, `today()`, `now()`, `findBook`, `findMember`, accesseurs | Absents | Ajoutés | Rappels d'échéance, date et instant issus de la `Clock`, consultation pour les tests et la démo. |
| `Library.expireReservations()`, `MAX_ACTIVE_RESERVATIONS` | Absents | Ajoutés | Délai de retrait de 72 h et limite de 3 réservations actives par membre : un exemplaire non retiré à temps repasse à la file d'attente, et un membre ne peut pas bloquer trop de livres. |
| `Library.cancelReservation(reservationId, memberId)`, `findReservation(id)` | Absentes : seule `Reservation.cancel()` existe | Ajoutées à la façade | `Reservation.cancel()` ne connaît ni la file d'attente ni le membre qui annule. La façade vérifie que la réservation appartient au membre, traite les expirations, puis donne l'exemplaire mis de côté à la réservation suivante ou le remet en rayon. `findReservation` retrouve une réservation par son id. |
| Précondition de `Reservation.cancel()` | `cancel()` sans précondition sur un booléen `active` | Possible depuis WAITING ou READY, ISE depuis un statut final | Le membre peut renoncer à un exemplaire mis de côté sans attendre l'expiration de 72 h, ce qui libère l'exemplaire plus tôt pour la file. L'historique de mise de côté est conservé. |
| `Reservation.active` | `active : boolean` | `status : ReservationStatus` | Un booléen ne distingue pas une réservation disponible, retirée, annulée ou expirée (voir section 4.1). |
| `Reservation.fulfill(copy, now)` | `fulfill(copy)` | Instant ajouté en paramètre | L'instant fixe l'échéance de retrait (`now + PICKUP_DELAY`) sans que la réservation lise une horloge. |
| `Reservation.expire(now)`, `isExpiredAt(now)`, `getReadyAt()`, `getPickupDeadline()`, `PICKUP_DELAY` | Absents | Ajoutés | Gèrent le retrait sous 72 h : instant de mise de côté, échéance, test d'expiration (borne stricte) et expiration avec notification du membre. |
| Montants en `BigDecimal` | `double` (`Fine.amount`, `unpaidFines`, `compute`, `ratePerDay`, `cap`) | `BigDecimal` | Pas d'erreur d'arrondi binaire. Montants à 2 décimales en HALF_EVEN. |
| `Loan.renew(today)`, `isOverdue(date)`, `close(returnDate, calculator)` | Sans paramètre | Date et calculateur en paramètre | Le temps vient de la `Clock` de `Library`, ce qui rend les tests déterministes. Le calculateur est injecté plutôt que codé en dur. |
| `Loan.sendReminder(today, notifier)` | Absente : seule la dépendance `Loan ⇢ Notifier` figure | Ajoutée | Réalise cette dépendance. |
| `BookCopy.markReserved()`, `releaseReservation()` | Absentes | Ajoutées | Le statut RESERVED n'avait aucune transition dans le diagramme. |
| `Book.addCopy(copyId)` | Absente | Ajoutée | Le livre crée ses exemplaires, ce qui réalise la composition. |
| `Reservation.isFulfilled()`, `getFulfilledBy()` | Absentes | Ajoutées | `isFulfilled()` est vrai dès qu'un exemplaire a été mis de côté, même si la réservation a ensuite été retirée (COLLECTED), a expiré ou a été annulée depuis READY ; `getFulfilledBy()` retrouve cet exemplaire. Le statut exact est donné par `getStatus()`. |
| `Librarian.getCollectedFines()` | Absente | Ajoutée | Total des amendes encaissées. |
| `LoanPolicy.standard()`, règle des amendes dans `canBorrow` | Absentes | Ajoutées | Politique par défaut ; un membre qui a une amende impayée ne peut pas emprunter. |
| `LoanStatus.OVERDUE` et `LOST` | Présents | Présents mais jamais utilisés | Le retard est calculé à la demande par `isOverdue(date)` au lieu d'être stocké. La perte d'un emprunt n'est pas encore gérée. |
| `PremiumMember.subscriptionEnd` | Attribut | Attribut sans effet | Le diagramme ne donne aucune règle d'expiration de l'abonnement. |

### 4.3 Relations

| Écart | Diagramme d'origine | Code | Justification |
|---|---|---|---|
| `Fine ⇢ FineCalculator` | L'amende dépend du calculateur | `Loan.close` utilise le calculateur ; `Fine` ne reçoit qu'un montant. | L'emprunt connaît le nombre de jours de retard. L'amende reste une simple valeur. |
| `Book ◆ 1..* BookCopy` | Au moins un exemplaire | 0 exemplaire possible | Un livre est créé avant ses exemplaires (`addCopy`), et le bibliothécaire peut les retirer tous (`removeCopy`). |
| `Library ⇢ LoanPolicy` | Dépendance | Association : la politique est injectée et conservée | La politique est utilisée à chaque emprunt et à chaque renouvellement. |
| `Library` → `Loan`, `Reservation`, `FineCalculator`, `Notifier`, `Clock` | Absentes | Associations | La façade doit retrouver l'emprunt actif d'un exemplaire, la plus ancienne réservation d'un livre et la date du jour. Les dépendances sont injectées pour être remplacées dans les tests (mock, `MutableClock`). |
| `Reservation → Notifier` | Absente | Injecté par le constructeur | `fulfill` notifie le membre ; le notifier est injecté là où il est utilisé. |
| `Reservation → ReservationStatus` | Absente (l'énumération n'existe pas) | Champ `status` | Remplace le booléen `active` (voir section 4.1). |
| `Loan → LoanPolicy` | Absente | Champ de `Loan` | Nécessaire pour `loanDays` et `maxRenewals` dans `renew`. |
| Héritage de `Member` | 2 sous-classes | 3 sous-classes | Voir `RegularMember` (section 4.1). |
