# Spécification : rappel d'échéance avec montant de l'amende due

## 0. Points à trancher avant implémentation (recouvrements et contradictions)

1. **Fenêtre du rappel : 3 jours au lieu de 2 (contradiction).** L'utilisateur a précisé que le rappel part **3 jours avant l'échéance**. Cela contredit deux choses : la demande initiale (« 2 jours ou moins ») et la règle existante `Library.REMINDER_DAYS_BEFORE_DUE = 2`, documentée dans `CLAUDE.md` et `DIAGRAMME.md` et testée dans `LibraryTest.Reminders` (le cas `"11, 0 // due in 3 days"` attend 0 rappel).
   - Recommandation : passer la constante à `3`, sans créer de seconde constante, et mettre à jour ce test (le cas « 11 jours » attend désormais 1 rappel ; ajouter « 10 jours » pour 0 rappel), ainsi que `CLAUDE.md` et `DIAGRAMME.md`.
2. **Doublon de méthode.** `Library.sendReminders()` existe déjà. Elle parcourt `getActiveLoans()`, retient les emprunts dont `today >= dueDate - REMINDER_DAYS_BEFORE_DUE`, appelle `Loan.sendReminder(today, notifier)` une fois par emprunt et renvoie le nombre de messages. Les emprunts `RETURNED` sont ignorés. Il ne manque donc que **le montant de l'amende dans l'avis de retard** (en plus de la fenêtre de 3 jours).
   - Option A (**recommandée**) : ne pas créer `sendDueReminders()` et enrichir `sendReminders()`. Pas de doublon, et l'API reste stable.
   - Option B : renommer `sendReminders()` en `sendDueReminders()`. Les tests, `CLAUDE.md` et `DIAGRAMME.md` sont alors à mettre à jour.
   - Option C : ajouter `sendDueReminders()` à côté de `sendReminders()`. **À éviter** : deux méthodes publiques feraient la même chose, et un même emprunt pourrait recevoir deux messages par jour.
   - La suite de ce document suit l'option A.
3. **`LoanStatus.LOST` n'est jamais utilisé.** Aucun code ne fait passer un emprunt à `LOST`. La règle « les emprunts perdus sont ignorés » est donc sans effet tant que la perte d'un emprunt n'est pas gérée. Le filtre sur `ACTIVE` exclut déjà `LOST` et `RETURNED`.
4. **Perte côté `BookCopy`.** `BookCopy.markLost()` peut passer un exemplaire `BORROWED` à `LOST` alors que son `Loan` reste `ACTIVE`. Un tel emprunt recevrait des rappels, et `giveBack` échouerait ensuite, car `markReturned` exige `BORROWED`.
   - Recommandation : ignorer un emprunt actif dont l'exemplaire est `CopyStatus.LOST` (règle R3).
   - La déclaration de perte d'un emprunt (passage à `LoanStatus.LOST`, amende forfaitaire) relève d'une spécification séparée, hors périmètre.
5. Un rappel ne crée aucune `Fine` : l'amende reste créée uniquement par `Loan.close`. Il n'y a pas de contradiction avec les règles sur l'horloge et les montants.

## 1. Objectif

Avertir chaque emprunteur dont l'échéance approche (3 jours ou moins) ou est dépassée. En cas de retard, le message indique le montant de l'amende déjà due, calculé par le `FineCalculator` injecté dans `Library`.

## 2. Règles métier

- **R1.** La date du jour est `Library.today()`, soit `LocalDate.now(clock)`.
- **R2.** Seuls les emprunts `LoanStatus.ACTIVE` sont traités. `RETURNED` et `LOST` sont ignorés.
- **R3.** Un emprunt actif dont l'exemplaire est `CopyStatus.LOST` est ignoré.
- **R4. Rappel.** Si `dueDate - REMINDER_DAYS_BEFORE_DUE <= today <= dueDate`, avec `REMINDER_DAYS_BEFORE_DUE = 3`, le membre reçoit un message qui commence par « Rappel » et contient le titre et l'échéance. Le libellé reste inchangé.
- **R5. Avis de retard.** Si `today > dueDate` (`Loan.isOverdue(today)`), le membre reçoit un message qui commence par « Retard ». Ce message contient le titre, l'échéance et le montant `fineCalculator.compute(ChronoUnit.DAYS.between(dueDate, today))`.
  - Le montant est un `BigDecimal` affiché avec `toPlainString()`, sans nouvel arrondi.
  - Format : `Retard : « <titre> » devait être rendu le <dueDate>. Amende due à ce jour : <montant>.`
- **R6.** Chaque appel envoie au plus un message par emprunt : un rappel **ou** un avis de retard. Il n'y a pas de mémoire entre deux appels.
- **R7.** La méthode renvoie le nombre d'appels à `Notifier.send`.
- **R8.** Aucun changement d'état : pas de `Fine` créée, ni de changement de statut ou d'échéance, et `unpaidFines()` reste inchangé.

## 3. Cas limites

- Échéance dans 3 jours : rappel.
- Échéance dans 4 jours : aucun message.
- Échéance aujourd'hui : rappel, car `isOverdue` est strict.
- 1 jour de retard : avis avec `0.20`.
- 60 jours de retard : avis avec `10.00` (plafond).
- Calculateur qui renvoie zéro : l'avis de retard est quand même envoyé, avec le montant renvoyé.
- Emprunt renouvelé : seule la nouvelle échéance compte.
- Aucun emprunt actif : la méthode renvoie 0, sans aucun appel au `Notifier`.
- Plusieurs emprunts concernés pour un même membre : un message par emprunt.
- Exception levée par `Notifier.send` : elle est propagée, comme dans le comportement actuel.

## 4. Critères d'acceptation

1. Un emprunt actif dont l'échéance tombe dans 3, 2 ou 1 jour, ou aujourd'hui, produit exactement un `send(member, "Rappel…")`, et la méthode renvoie 1.
2. Une échéance dans 4 jours ou plus ne produit aucun message, et la méthode renvoie 0.
3. Avec `StandardFineCalculator`, 3 jours de retard produisent exactement un message qui commence par « Retard » et contient le titre, l'échéance et `0.60`.
4. 60 jours de retard produisent un avis qui contient `10.00`.
5. Avec un `FineCalculator` mocké, `compute` est appelé avec le nombre exact de jours de retard, et la valeur renvoyée figure dans l'avis.
6. Un emprunt rendu ne reçoit aucun message.
7. Un emprunt actif dont l'exemplaire est `LOST` ne reçoit aucun message et n'est pas compté.
8. Avec un emprunt à rappeler, un en retard, un rendu et un à échéance lointaine, la méthode renvoie 2 et le `Notifier` est appelé exactement 2 fois.
9. Deux appels le même jour envoient chacun leurs messages.
10. Après l'appel, `getFine()` est vide, `unpaidFines()` vaut 0, et le statut et l'échéance sont inchangés.
11. Avec `MutableClock.advanceDays`, un emprunt passe de « aucun message » à « rappel », puis à « retard ».
12. `Library.REMINDER_DAYS_BEFORE_DUE == 3`. Les autres tests existants de `LibraryTest.Reminders` et `LoanTest` restent verts.

## 5. Classes existantes réutilisées

`Library` (`today()`, `getActiveLoans()`, `REMINDER_DAYS_BEFORE_DUE`, `fineCalculator`, `notifier`), `Loan` (`isOverdue`, `getDueDate`, `getCopy`), `FineCalculator` / `StandardFineCalculator`, `Notifier`, `BookCopy` / `CopyStatus.LOST`, `Clock` / `MutableClock`, `RecordingNotifier`, Mockito.

## 6. Méthodes publiques à ajouter ou modifier

- `Loan`, ajout :

  ```java
  public void sendReminder(LocalDate today, Notifier notifier, FineCalculator calculator)
  ```

  Même contrat que la version à 2 arguments. L'avis de retard contient en plus le montant (R5).
  - Lève `IllegalArgumentException` si un argument est null, et `IllegalStateException` si l'emprunt n'est pas actif.
  - Le calcul des jours de retard est mis en commun avec `close` dans une méthode privée.
  - La version à 2 arguments est conservée.
- `Library.REMINDER_DAYS_BEFORE_DUE` passe de 2 à 3.
- `Library.sendReminders()` garde sa signature. Elle ignore en plus les exemplaires `LOST` et appelle la version à 3 arguments avec `fineCalculator`.
- Aucune nouvelle classe.

## 7. Impact sur le diagramme (`src/docs/DIAGRAMME.md`)

- Mermaid :
  - `Library` : `+REMINDER_DAYS_BEFORE_DUE = 3$`.
  - `Loan` : ajouter `+sendReminder(today, notifier, calculator)`.
  - Relation `Loan ..> FineCalculator` : libellé `close, sendReminder`, à reporter aussi dans le tableau §3.
- §2.4 `Loan` et §2.6 `Library` : fenêtre de 3 jours, montant de l'amende due dans l'avis de retard, exemplaires `LOST` ignorés.
- §4.2 : compléter la ligne `Loan.sendReminder`.
- Option B seulement : renommer `sendReminders()` en `sendDueReminders()`.
- `CLAUDE.md` : mettre à jour « 2 jours » en « 3 jours », ainsi que les puces `sendReminder` / `sendReminders`.
