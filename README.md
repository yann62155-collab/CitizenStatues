# Citizen Statues

Mod Minecraft Java **1.21.1**, **NeoForge 21.1.215**, **Java 21**.

Citizen Statues adds silent, interactive guide statues for the CITIZEN server.
Players will be able to open a destination guide, navigate destinations through
a graphical interface, and optionally use client-side French speech recognition.
The statue never speaks and never plays voice audio.

## Development status

This repository is the implementation workspace. The feature checklist is being
delivered incrementally; a feature is only marked complete after implementation
and verification.

### Planned modules
- Custom statue entity, model, texture, placement and persistence
- Per-statue destination registry and graphical administration
- Player destination browser with search, pagination and confirmation
- Client-only microphone permission and offline speech recognition
- Intent matching, configurable retry flow and GUI fallback
- Server-side permission checks, teleport validation and anti-spam
- Automated build and compatibility tests

## Build

Requirements: JDK 21 and Gradle 8.10.2 or compatible.

```bash
gradle build
```

The distributable JAR is generated in `build/libs/`.

## Compatibility

Target: Minecraft 1.21.1 / NeoForge 21.1.215.

## Détection devant les statues

- Le guide s'active quand le joueur arrive **à 1 bloc** de la statue (ou quand il clique dessus).
- Il ne se relance pas tant que le joueur reste devant : il faut s'éloigner d'au moins 3 blocs puis revenir.
- Après une téléportation, une connexion ou une réapparition, le joueur doit d'abord s'écarter de 3 blocs de son point d'arrivée : arriver devant une statue ne la déclenche pas.

## Compréhension des destinations

- Écoute arrêtée automatiquement 1 seconde après la fin de la phrase, volume des micros faibles relevé, texte entendu affiché en direct.
- Deux reconnaissances en parallèle : dictée libre et reconnaissance guidée par les noms des lieux, leurs synonymes et les commandes.
- Les noms inventés absents du dictionnaire du modèle vocal (« Eldoria ») sont rendus prononçables avec des mots connus (« elle du ria »), puis rétablis dans le texte reconnu.
- Comparaison tolérante (fautes de transcription, phonétique française, mots coupés ou collés), ordinaux (« le deuxième », « numéro 3 », « le dernier »), commandes « annuler » et « menu ».
- En cas de doute, le guide demande « Tu veux aller à … ? » et comprend « oui » / « non ». S'il hésite entre deux lieux, il demande lequel. Après 3 échecs, le menu des lieux s'ouvre.

## Poudre de téléportation

Pour voyager avec une statue guide, le joueur doit avoir de la **poudre de téléportation** (`citizenstatues:poudre_teleportation`) dans son inventaire. Sans poudre, le guide ne s'ouvre pas et ne téléporte pas.

- Recette (établi, sans forme) : 1 perle de l'Ender + 1 poudre de glowstone + 1 éclat d'améthyste + 1 poudre de blaze → 4 poudres.
- Fabrication réservée aux potionnistes par Citizen Métiers (règle « Poudre de téléportation »), qui la vendent aux autres joueurs.
- Une poudre est retirée de l'inventaire à chaque voyage réussi ; rien n'est retiré si la téléportation échoue. Les joueurs en créatif ne sont pas concernés.
- Réglages dans `config/citizenstatues-poudre.properties` : `obligatoire=true|false`, `quantite=1` (poudres par voyage, `0` = il suffit d'en avoir sur soi).
- Don par commande : `/give <joueur> citizenstatues:poudre_teleportation <quantité>`.
