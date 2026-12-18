# Spécification : amende progressive (`ProgressiveFineCalculator`)

## 0. Points à trancher avant implémentation

1. **Lecture du barème (ambiguïté principale).** « 0,20 par jour pour les 7 premiers jours, puis 0,50 par jour » peut se lire de deux façons :
   - **Par tranches (recommandée)** : les jours 1 à 7 coûtent 0,20 et chaque jour à partir du 8e coûte 0,50. Le montant croît de façon continue : 7 jours valent 1,40 et 8 jours valent 1,90.
   - Changement de taux global : au-delà de 7 jours, tous les jours coûtent 0,50. On obtient alors un saut de 1,40 à 4,00 entre le 7e et le 8e jour.
   - La suite du document suit la lecture **par tranches**.
2. **Pas de contradiction avec les règles existantes.**
   - La règle « 0,20 par jour, plafonné à 10,00 » de `CLAUDE.md` décrit `StandardFineCalculator`, qui ne change pas.
   - `Library` n'a pas de calculateur « par défaut » dans son code : son constructeur exige un `FineCalculator` non nul. Par « défaut », on entend que `LibraryApp`, les tests existants et `StandardFineCalculator()` restent inchangés. Aucun code n'utilise `ProgressiveFineCalculator` sans l'avoir choisi explicitement.
3. **Le plafond n'est pas atteint exactement.** Avec 1,40 + 0,50 × (n − 7), 24 jours donnent 9,90 et 25 jours donneraient 10,40. Le plafond s'applique donc à partir de **25 jours** (10,00).
4. **Cohérence des taux non imposée.** Le constructeur paramétrable n'exige pas `laterRate >= initialRate`, comme `StandardFineCalculator` qui ne vérifie aucune cohérence entre taux et plafond. Un barème dégressif reste donc possible. Si le métier veut l'interdire, le constructeur lèvera `IllegalArgumentException`.
5. **`LateReturn` reste propre au calcul standard.** Sa Javadoc le lie à 0,20 par jour, et `LoanTest` l'utilise avec `StandardFineCalculator`. On ne le modifie pas, et les scénarios progressifs vont dans le test de la nouvelle classe (`@CsvSource`).

## 1. Objectif

Proposer un second barème d'amende, plus sévère pour les longs retards. On l'injecte dans `Library` par son constructeur, sans rien modifier à `Library`, `Loan` ni `FineCalculator`.

## 2. Règles métier

- **R1.** `ProgressiveFineCalculator implements FineCalculator`. Elle ne dérive pas de `StandardFineCalculator`.
- **R2. Barème par tranches.** Soit `d = daysLate`, `s = initialDays`, `r1 = initialRate`, `r2 = laterRate` et `c = cap` :
  `montant = min(c, r1 × min(d, s) + r2 × max(0, d − s))`, puis `setScale(Money.SCALE, Money.ROUNDING)` (2 décimales, `HALF_EVEN`).
- **R3. Valeurs par défaut** (constructeur sans argument) : `r1 = 0.20`, `s = 7`, `r2 = 0.50`, `c = 10.00`.
- **R4. Précision.** Les taux sont validés par `Money.requireNonNegativeExact` et gardent toute leur précision. Le plafond est validé par `Money.requireNonNegative` et arrondi à 2 décimales. Seul le résultat de `compute` est arrondi, comme dans `StandardFineCalculator`.
- **R5. Validation du constructeur** : `IllegalArgumentException` si un taux ou le plafond est null ou négatif, ou si `initialDays < 0`. `initialDays = 0` est accepté : tous les jours sont alors au taux `r2`.
- **R6. Jours négatifs** : `compute(d)` avec `d < 0` lève `IllegalArgumentException`, conformément au contrat de `FineCalculator`. En pratique, `Loan.daysLate` ne passe jamais de valeur négative.
- **R7.** Le calculateur est sans état et sans effet de bord. Les règles qui l'utilisent ne changent pas : `Loan.close` crée une `Fine` seulement si le montant est > 0, et `Loan.sendReminder(today, notifier, calculator)` comme `Library.sendReminders()` affichent le montant sans créer de `Fine`.

## 3. Cas limites (barème par défaut)

| Jours de retard | Calcul | Montant attendu |
|---|---|---|
| −1 | — | `IllegalArgumentException` |
| 0 | 0 | `0.00` (aucune `Fine` au retour) |
| 1 | 1 × 0,20 | `0.20` |
| 3 | 3 × 0,20 | `0.60` |
| 7 (dernier jour de la 1re tranche) | 7 × 0,20 | `1.40` |
| 8 (1er jour de la 2e tranche) | 1,40 + 1 × 0,50 | `1.90` |
| 10 | 1,40 + 3 × 0,50 | `2.90` |
| 24 (dernier jour sous le plafond) | 1,40 + 17 × 0,50 | `9.90` |
| 25 (plafond atteint) | 10,40 → plafond | `10.00` |
| 100 | plafond | `10.00` |
| `Long.MAX_VALUE` | plafond, sans dépassement (`BigDecimal`) | `10.00` |

Barèmes paramétrés :
- `initialDays = 0` : 3 jours donnent 3 × `r2`.
- Taux nuls : le montant est `0.00`, donc jamais de `Fine`.
- Plafond nul : `0.00`.
- Plafond `9.999` : il est arrondi à `10.00`.
- Taux `0.333` sur 3 jours (`s = 7`) : 0,999, arrondi à `1.00`.

## 4. Critères d'acceptation

1. `new ProgressiveFineCalculator().compute(d)` renvoie exactement (valeur **et** échelle 2) les montants du tableau §3 pour d = 0, 1, 3, 7, 8, 10, 24, 25, 100 et `Long.MAX_VALUE`.
2. `compute(-1)` lève `IllegalArgumentException`.
3. Les accesseurs du constructeur sans argument renvoient `0.20`, `7`, `0.50` et `10.00`.
4. Le constructeur paramétré lève `IllegalArgumentException` pour chaque taux ou plafond null ou négatif, et pour `initialDays < 0`.
5. Le constructeur paramétré garde la précision des taux (`getInitialRate()` renvoie `0.333` tel quel) et arrondit le plafond (`9.999` devient `10.00`).
6. Avec `initialDays = 0`, tous les jours sont au taux `laterRate`.
7. `Loan.close(dueDate + 8 jours, new ProgressiveFineCalculator())` crée une `Fine` de `1.90`. Un retour à l'échéance ne crée aucune `Fine`.
8. Une `Library` construite avec `ProgressiveFineCalculator` :
   - `giveBack` 10 jours après l'échéance crée une amende de `2.90`, et `member.unpaidFines()` vaut `2.90` ;
   - `sendReminders()` à 10 jours de retard envoie un avis qui contient `Amende due à ce jour : 2.90.`.
9. `StandardFineCalculator`, `LateReturn`, `LibraryApp` et tous les tests existants restent inchangés et verts.

## 5. Classes existantes réutilisées

- `FineCalculator` : contrat de `compute`, sans modification.
- `Money` : `SCALE`, `ROUNDING`, `requireNonNegativeExact` et `requireNonNegative`.
- `Loan` : `close` et `sendReminder` à 3 arguments, sans modification.
- `Library` : constructeur et `sendReminders`, sans modification.
- Pour les tests : `MutableClock` / `Clock.fixed`, `RecordingNotifier` ou le `Notifier` mocké, `TestBooks` et `TestMembers`.

## 6. Classes et méthodes publiques à ajouter

Nouvelle classe `ProgressiveFineCalculator implements FineCalculator` :

```java
public static final BigDecimal DEFAULT_INITIAL_RATE = new BigDecimal("0.20");
public static final int        DEFAULT_INITIAL_DAYS = 7;
public static final BigDecimal DEFAULT_LATER_RATE   = new BigDecimal("0.50");
public static final BigDecimal DEFAULT_CAP          = new BigDecimal("10.00");

public ProgressiveFineCalculator()   // valeurs par défaut
public ProgressiveFineCalculator(BigDecimal initialRate, int initialDays, BigDecimal laterRate, BigDecimal cap)

public BigDecimal getInitialRate()
public int        getInitialDays()
public BigDecimal getLaterRate()
public BigDecimal getCap()
@Override public BigDecimal compute(long daysLate)
```

Nouveau test `ProgressiveFineCalculatorTest`, avec un `@CsvSource` pour les seuils. Les critères 7 et 8 vont dans `LoanTest` et `LibraryTest`, ou dans un `@Nested` dédié. Aucune autre classe n'est modifiée.

## 7. Impact sur le diagramme et la documentation

- `src/docs/DIAGRAMME.md` :
  - Mermaid : ajouter la classe `ProgressiveFineCalculator` (`-initialRate : BigDecimal = 0.20`, `-initialDays : int = 7`, `-laterRate : BigDecimal = 0.50`, `-cap : BigDecimal = 10.00`, `+compute(daysLate) BigDecimal`) et la relation `FineCalculator <|.. ProgressiveFineCalculator`.
  - §2.4 : ajouter une ligne pour `ProgressiveFineCalculator` (barème par tranches, plafond atteint à 25 jours, `StandardFineCalculator` reste l'implémentation utilisée par défaut).
  - §3 : ajouter `ProgressiveFineCalculator` → `FineCalculator` à la ligne « Implémentation ».
  - §4.1 : nouvel écart, « `ProgressiveFineCalculator` ajoutée, absente du diagramme d'origine, à la demande ». Le modèle passe à 18 classes et interfaces.
- `CLAUDE.md` : ajouter la puce `ProgressiveFineCalculator` sous `FineCalculator`, une ligne dans le tableau « Packages et classes » et une mention dans « Règles métier > Amendes ».
