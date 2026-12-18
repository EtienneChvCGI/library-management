---
description: Workflow complet sur la bibliothèque - spécification, implémentation, tests, sécurité, revue, diagramme
---
Réalise la fonctionnalité suivante dans le projet bibliothèque : $ARGUMENTS

Déroule ces étapes dans l'ordre, avec le sous-agent indiqué :
1. spec-writer : écrire la spécification dans docs/specs.
2. Montre-moi la spécification et attends ma validation avant de continuer.
3. implementer : implémenter la spécification.
4. unit-tester : écrire les tests de la fonctionnalité, les exécuter, puis exécuter toute la suite avec mvn clean test.
5. Si des tests échouent, renvoie l'échec à implementer. Après 2 tours sans succès, arrête-toi et demande-moi une décision.
6. security-reviewer : relire les fichiers modifiés.
7. reviewer : comparer le code à la spécification et à src/docs/DIAGRAMME.md. Lui transmettre la spécification, les décisions validées, la liste des fichiers modifiés et le résultat de mvn clean test donné par unit-tester.
8. implementer : mettre à jour src/docs/DIAGRAMME.md si une classe, une méthode publique ou une relation a été ajoutée.
9. Termine par une synthèse : fichiers modifiés, nombre de tests (nouveaux et existants) et résultat,
   impact sur le diagramme, risques restants, points à décider.
Si une étape échoue, corrige ou demande-moi une décision avant de poursuivre. Ne committe rien.
