# Diagramme de classes — Gestion de bibliothèque

Ce document décrit le modèle **tel qu'il est implémenté** dans le package `com.example.library`. Le diagramme d'origine est [4ff5628ea0244ec3f86b242955e4117a.png](4ff5628ea0244ec3f86b242955e4117a.png). La section 4 liste les écarts avec ce diagramme et leur justification. Le diagramme d'origine compte 17 classes et interfaces et 3 énumérations. Le code en compte 20, car il ajoute `RegularMember`, `SearchCriteria` et `ProgressiveFineCalculator` (section 4.1), sans compter les classes techniques (section 2.7).

Conventions du code :

- `IllegalArgumentException` signale une donnée invalide ou introuvable, `IllegalStateException` une opération interdite dans l'état courant.
- Les montants sont des `BigDecimal` arrondis à 2 décimales en `HALF_EVEN`, jamais des `double`.
- Aucune classe ne redéfinit `equals` : les objets sont comparés par identité.
- La date du jour vient d'une `java.time.Clock` injectée dans `Library`.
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

    class Library {
        +REMINDER_DAYS_BEFORE_DUE = 3$
        -name : String
        +addBook(book)
        +registerMember(member)
        +borrow(isbn, memberId) Loan
        +giveBack(copyId) Loan
        +renew(copyId) Loan
        +reserve(isbn, memberId) Reservation
        +search(criteria) List~Book~
        +sendReminders() int
        +today() LocalDate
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
        %% sendReminder(today, notifier) est @Deprecated : utiliser la version à 3 arguments
        +sendReminder(today, notifier)
        +sendReminder(today, notifier, calculator)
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
    class ProgressiveFineCalculator {
        -initialRate : BigDecimal = 0.20
        -initialDays : int = 7
        -laterRate : BigDecimal = 0.50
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
        -active : boolean
        +cancel()
        +fulfill(copy)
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
    Loan ..> FineCalculator : close, sendReminder
    Loan ..> Notifier : rappel d'échéance

    Reservation "*" --> "1" Member : réserve
    Reservation "*" --> "1" Book : porte sur
    Reservation --> Notifier : notifie

    FineCalculator <|.. StandardFineCalculator
    FineCalculator <|.. ProgressiveFineCalculator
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
| `Loan` | Emprunt d'un exemplaire par un membre | Le constructeur marque l'exemplaire BORROWED et inscrit l'emprunt chez le membre. `renew(today)` ajoute `loanDays` à l'échéance ; il est refusé si l'emprunt est clos, en retard, ou déjà renouvelé `maxRenewals` fois. `isOverdue(date)` est vrai pour un emprunt actif quand la date dépasse l'échéance. `close(returnDate, calculator)` remet l'exemplaire en rayon, passe l'emprunt à RETURNED et crée une `Fine` si le montant est positif. `sendReminder(today, notifier)` envoie un rappel ou un avis de retard ; elle est `@Deprecated`. `sendReminder(today, notifier, calculator)`, utilisée par `Library.sendReminders()`, fait de même, mais son avis de retard indique en plus le montant `calculator.compute(jours de retard)` ; elle ne crée aucune `Fine` et ne modifie pas l'emprunt. |
| `Fine` | Amende (`id`, `amount`, `paid`) | `pay()` lève une ISE si l'amende est déjà payée. |
| `FineCalculator` (interface) | Calcul d'une amende | `compute(long daysLate): BigDecimal` |
| `StandardFineCalculator` | Implémentation par défaut | Classe `final`. 0,20 par jour de retard, plafonné à 10,00. Le taux garde sa précision ; seul le résultat est arrondi. |
| `ProgressiveFineCalculator` | Barème par tranches | Classe `final`. 0,20 par jour pendant les 7 premiers jours de retard, puis 0,50 par jour, plafonné à 10,00 (plafond atteint à 25 jours). Les taux gardent leur pleine précision ; seul le résultat est arrondi. Un barème dégressif (second taux inférieur au premier) est accepté. `StandardFineCalculator` reste l'implémentation utilisée par défaut (démo et tests) ; celle-ci s'injecte par le constructeur de `Library`. |

### 2.5 Notification et réservation

| Classe | Rôle | Points clés |
|---|---|---|
| `Notifier` (interface) | Envoi d'un message à un membre | `send(member, message)`. L'implémentation est toujours injectée. |
| `EmailNotifier` | E-mail simulé (`smtpHost`) | Écrit le message sur `System.out`, ou sur un `PrintStream` fourni. N'envoie rien. |
| `Reservation` | Réservation d'un livre par un membre | Elle est active jusqu'à `cancel()` ou `fulfill(copy)`. `fulfill(copy)` exige un exemplaire AVAILABLE du même livre ; elle le passe à RESERVED et notifie le membre. Les deux méthodes lèvent une ISE si la réservation n'est plus active. |

### 2.6 Façade

| Classe | Rôle | Points clés |
|---|---|---|
| `Library` | Point d'entrée : `name`, `LoanPolicy`, `FineCalculator`, `Notifier` et `Clock` injectés | Le catalogue est indexé par ISBN et les membres par id, sans doublons. `borrow` vérifie le livre et le membre, les amendes impayées, la limite d'emprunts et la disponibilité, et sert d'abord l'exemplaire mis de côté pour le membre. `giveBack` clôt l'emprunt (avec une amende en cas de retard) et attribue l'exemplaire à la plus ancienne réservation active. `renew` est refusé si le livre a une réservation active. `reserve` n'est possible que si aucun exemplaire n'est disponible, et si le membre ne détient pas déjà le livre, ne l'attend pas déjà et n'a pas d'exemplaire mis de côté. `sendReminders` traite les emprunts en retard ou dont l'échéance tombe dans les 3 jours ; l'avis de retard indique l'amende due, calculée par le `FineCalculator` injecté, et les emprunts dont l'exemplaire est LOST sont ignorés. |
| `Librarian` | Bibliothécaire (`id`, `name`) | S'inscrit auprès de sa bibliothèque. `addCopy(book)` génère l'id `<isbn>-<n>`, unique dans toute la bibliothèque, et sert une réservation en attente. `removeCopy(copyId)` ne retire qu'un exemplaire AVAILABLE ou LOST. `collectFine(fine)` encaisse une amende de sa bibliothèque ; `getCollectedFines()` renvoie le total encaissé. |
| `SearchCriteria` (record) | Critères de recherche | `any().withTitle(..).withAuthor(..).withCategory(..).onlyAvailable()`. Les filtres ignorent la casse, et un filtre absent accepte tout. |

### 2.7 Classes techniques

| Classe | Rôle |
|---|---|
| `Money` (package-private) | Arrondit les montants à 2 décimales en HALF_EVEN et vérifie qu'ils sont positifs ou nuls, au plus égaux à `MAX_VALUE` (1 000 000,00) et avec au plus `MAX_DECIMALS` (10) décimales significatives. Ces bornes sont contrôlées avant tout arrondi, pour qu'une valeur aberrante soit refusée par `IllegalArgumentException`. |
| `Validation` (package-private) | `requireText` et `requireNonNull` pour valider les arguments. |
| `LibraryApp` | Démonstration en console (`main`) : rejoue le scénario complet étape par étape, avec une horloge interne (`DemoClock`) qui fait avancer la date. |

## 3. Relations

| Relation | Type | Multiplicité | Navigation | Réalisation dans le code |
|---|---|---|---|---|
| `RegularMember`, `StudentMember`, `PremiumMember` → `Member` | Héritage | — | — | Chaque sous-classe passe son `MembershipType` au constructeur. |
| `EmailNotifier` → `Notifier`, `StandardFineCalculator` → `FineCalculator`, `ProgressiveFineCalculator` → `FineCalculator` | Implémentation | — | — | `implements` |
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
| `Loan` ⇢ `FineCalculator` | Dépendance | — | — | Paramètre de `close` et de `sendReminder(today, notifier, calculator)` |
| `Loan` ⇢ `Notifier` (rappel d'échéance) | Dépendance | — | — | Paramètre des deux `sendReminder`. Appelé par `Library.sendReminders()` avec le `Notifier` injecté. |
| `Reservation` → `Member` (réserve) | Association | * — 1 | Reservation → Member | Champ `member` |
| `Reservation` → `Book` (porte sur) | Association | * — 1 | Reservation → Book | Champ `book` |
| `Reservation` → `Notifier` | Association | * — 1 | Reservation → Notifier | Injecté par le constructeur |
| `Library` ⇢ `SearchCriteria` | Dépendance | — | — | Paramètre de `search` |

## 4. Écarts par rapport au diagramme d'origine

### 4.1 Classes

| Écart | Diagramme d'origine | Code | Justification |
|---|---|---|---|
| **`RegularMember` ajoutée** | `Member` est abstraite avec 2 sous-classes, alors que `MembershipType.REGULAR` existe. | 3 sous-classes | Sans cette classe, aucun membre ne peut avoir le type REGULAR, puisque `Member` est abstraite. Elle a été ajoutée à la demande, avec une limite de 3 emprunts. |
| `SearchCriteria` ajouté | `search(criteria)` sans type | Record immuable avec des méthodes `with…` | Donne un type au paramètre et rend la recherche combinable et testable. |
| `ProgressiveFineCalculator` ajoutée | Absente : seule `StandardFineCalculator` implémente `FineCalculator` | Seconde implémentation de `FineCalculator`, par tranches | Ajoutée à la demande (spécification `docs/specs/amende-progressive.md`). Elle n'est pas utilisée par défaut et s'injecte dans `Library` à la place de `StandardFineCalculator`. |
| `Money`, `Validation`, `LibraryApp` | Absentes | Classes techniques | Évitent de dupliquer l'arrondi et la validation, et fournissent la démonstration. Elles ne font pas partie du modèle métier. |

### 4.2 Attributs et méthodes

| Écart | Diagramme d'origine | Code | Justification |
|---|---|---|---|
| **`Library.reserve(isbn, memberId)`** | Absente : aucune classe ne crée de `Reservation` | Méthode de la façade | Sans elle, le cycle de réservation n'a pas de point d'entrée. Elle centralise aussi les règles : aucun exemplaire disponible, pas de doublon, livre non détenu, pas d'exemplaire déjà mis de côté. |
| `Library.renew(copyId)` | Absente | Renouvellement par la façade | Applique la règle « renouvellement refusé quand une réservation existe », que `Loan` ne peut pas vérifier seule. |
| `Library.sendReminders()`, `today()`, `findBook`, `findMember`, accesseurs | Absents | Ajoutés | Rappels d'échéance, date issue de la `Clock`, consultation pour les tests et la démo. `sendReminders()` traite les emprunts en retard ou dont l'échéance tombe dans les 3 jours. L'avis de retard indique le montant de l'amende due, et les exemplaires LOST sont ignorés (spécification `docs/specs/rappel-echeance.md`). |
| Montants en `BigDecimal` | `double` (`Fine.amount`, `unpaidFines`, `compute`, `ratePerDay`, `cap`) | `BigDecimal` | Pas d'erreur d'arrondi binaire. Montants à 2 décimales en HALF_EVEN. |
| `Loan.renew(today)`, `isOverdue(date)`, `close(returnDate, calculator)` | Sans paramètre | Date et calculateur en paramètre | Le temps vient de la `Clock` de `Library`, ce qui rend les tests déterministes. Le calculateur est injecté plutôt que codé en dur. |
| `Loan.sendReminder(today, notifier)` et `sendReminder(today, notifier, calculator)` | Absentes : seule la dépendance `Loan ⇢ Notifier` figure | Ajoutées | Réalisent cette dépendance. La surcharge à 3 arguments, utilisée par `Library.sendReminders()`, indique dans l'avis de retard l'amende due à ce jour, sans créer de `Fine` ; le calculateur est injecté comme pour `close`. La version à 2 arguments est conservée pour ne pas casser l'API, mais marquée `@Deprecated` : son avis de retard ne donne pas le montant et elle ne filtre pas les exemplaires perdus. |
| `BookCopy.markReserved()`, `releaseReservation()` | Absentes | Ajoutées | Le statut RESERVED n'avait aucune transition dans le diagramme. |
| `Book.addCopy(copyId)` | Absente | Ajoutée | Le livre crée ses exemplaires, ce qui réalise la composition. |
| `Reservation.isFulfilled()`, `getFulfilledBy()` | Absentes | Ajoutées | Distinguent une réservation annulée d'une réservation satisfaite, et retrouvent l'exemplaire mis de côté. |
| `Librarian.getCollectedFines()` | Absente | Ajoutée | Total des amendes encaissées. |
| `LoanPolicy.standard()`, règle des amendes dans `canBorrow` | Absentes | Ajoutées | Politique par défaut ; un membre qui a une amende impayée ne peut pas emprunter. |
| `LoanStatus.OVERDUE` et `LOST` | Présents | Présents mais jamais utilisés | Le retard est calculé à la demande par `isOverdue(date)` au lieu d'être stocké. La perte d'un emprunt n'est pas encore gérée : un emprunt dont l'exemplaire est LOST (`BookCopy.markLost`) reste ACTIVE, et `Library.sendReminders()` l'ignore. |
| `PremiumMember.subscriptionEnd` | Attribut | Attribut sans effet | Le diagramme ne donne aucune règle d'expiration de l'abonnement. |

### 4.3 Relations

| Écart | Diagramme d'origine | Code | Justification |
|---|---|---|---|
| `Fine ⇢ FineCalculator` | L'amende dépend du calculateur | `Loan.close` et `Loan.sendReminder` utilisent le calculateur ; `Fine` ne reçoit qu'un montant. | L'emprunt connaît le nombre de jours de retard. L'amende reste une simple valeur. |
| `Book ◆ 1..* BookCopy` | Au moins un exemplaire | 0 exemplaire possible | Un livre est créé avant ses exemplaires (`addCopy`), et le bibliothécaire peut les retirer tous (`removeCopy`). |
| `Library ⇢ LoanPolicy` | Dépendance | Association : la politique est injectée et conservée | La politique est utilisée à chaque emprunt et à chaque renouvellement. |
| `Library` → `Loan`, `Reservation`, `FineCalculator`, `Notifier`, `Clock` | Absentes | Associations | La façade doit retrouver l'emprunt actif d'un exemplaire, la plus ancienne réservation d'un livre et la date du jour. Les dépendances sont injectées pour être remplacées dans les tests (mock, `MutableClock`). |
| `Reservation → Notifier` | Absente | Injecté par le constructeur | `fulfill` notifie le membre ; le notifier est injecté là où il est utilisé. |
| `Loan → LoanPolicy` | Absente | Champ de `Loan` | Nécessaire pour `loanDays` et `maxRenewals` dans `renew`. |
| Héritage de `Member` | 2 sous-classes | 3 sous-classes | Voir `RegularMember` (section 4.1). |
