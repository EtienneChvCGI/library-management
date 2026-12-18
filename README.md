# Library Management

Gestion d'une bibliothèque en Java 17 : catalogue, membres, emprunts, amendes, réservations et notifications. Le modèle est décrit dans [src/docs/DIAGRAMME.md](src/docs/DIAGRAMME.md).

## Commandes Maven

```bash
mvn compile      # compile le projet
mvn test         # lance tous les tests (rapport de couverture JaCoCo dans target/site/jacoco/)
mvn clean test   # supprime target/ puis lance tous les tests
```

## Réservations

- **File d'attente** : un membre ne peut réserver un livre que si aucun exemplaire n'est disponible. Les réservations d'un livre sont servies dans l'ordre de création : quand un exemplaire revient (`Library.giveBack`) ou est ajouté (`Librarian.addCopy`), il est mis de côté pour la plus ancienne réservation en attente (`WAITING`), qui passe à `READY`, et le membre est notifié.
- **Limite** : un membre a au plus 3 réservations actives (`WAITING` ou `READY`), tous livres confondus (`Library.MAX_ACTIVE_RESERVATIONS`).
- **Retrait sous 72 h** : le membre doit emprunter l'exemplaire mis de côté avant `readyAt + 72 h` (`Reservation.PICKUP_DELAY`) ; l'emprunt passe la réservation à `COLLECTED`. Le retrait à l'échéance exacte reste permis.
- **Expiration** : passée l'échéance, la réservation devient `EXPIRED` et le membre est notifié. L'exemplaire est libéré et donné à la réservation en attente suivante, avec une nouvelle échéance de 72 h. Les expirations sont traitées au début de `borrow`, `reserve`, `giveBack` et `renew`, ou par un appel à `Library.expireReservations()`.
- **Renouvellement** : un emprunt ne peut pas être renouvelé tant qu'une réservation du livre est en attente (`WAITING`).
- **Annulation** : `Reservation.cancel()` n'est possible que pour une réservation en attente.
