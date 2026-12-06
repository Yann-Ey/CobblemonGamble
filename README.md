# Cobblemon Gamble

Mod Fabric pour Minecraft 1.21.1 : mise tes objets (et bientôt tes Pokémon) dans le **Gamble Dex** pour tenter de les faire monter en valeur.

## Ce qui marche (v0.1)

- **Gamble Dex** : objet portable (onglet Outils, ou recette : or, redstone, diamant). Clic droit pour ouvrir la roue.
- Pose un objet dans l'emplacement « Mise », choisis x2, x3, x5 ou x10, choisis une des 3 cibles proposées, puis **LANCER**.
- Chance de gagner = 0,9 × valeur misée ÷ valeur de la cible (entre 0,1 % et 90 %). Le tirage se fait sur le serveur.
- Valeur des objets calculée automatiquement en remontant les recettes jusqu'aux matières premières.
- Roue animée avec tic-tac, son de victoire, feux d'artifice, annonce à tout le serveur à partir de x5.

## Réglages

`config/cobblemongamble.json` (créé au premier lancement) : multiplicateurs, avantage maison, valeurs fixées à la main, liste noire, durée de l'animation…

## Compiler

Java 21 requis. `./gradlew build` → le jar est dans `build/libs/`. Chaque push compile aussi le mod sur GitHub Actions (jar téléchargeable dans l'onglet Actions).
