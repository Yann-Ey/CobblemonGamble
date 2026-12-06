# Cobblemon Gamble

Mod Fabric pour Minecraft 1.21.1 + Cobblemon 1.7 : mise tes objets ou tes Pokémon dans le **Gamble Dex** pour tenter de décrocher mieux. Pensé pour une partie entre amis qui se termine dans une arène.

## Le Gamble Dex

- Objet portable (onglet Outils, ou recette : or, redstone, diamant). Clic droit pour l'ouvrir.
- **Mise** (à gauche) : pose un objet dans la case, ou clique un Pokémon de ton équipe (colonne de gauche).
- **Cible** (à droite) : choisis-la dans la liste (onglets Objets / Pokémon / Mutation, avec recherche). Quantité réglable avec - / +.
- **Roue** (au centre) : ta chance = 0,9 × valeur misée ÷ valeur de la cible (entre 0,1 % et 90 %). Tirage côté serveur.
- Raccourcis : x2 / x3 / x5 / x10 (cible au hasard qui vaut N fois ta mise), 30 % / 50 % / 70 % (cible pour environ cette chance).
- Liste colorée selon la chance (vert = facile, rouge = quasi impossible).
- Mutations d'un Pokémon misé : shiny, IV parfaits. Œuf mystère : un Pokémon au hasard (multiplicateur réglable).
- Perdre = la mise (objet ou Pokémon) est perdue. Gagner = feux d'artifice, et « Quitte ou double » pour tout remiser en x2.

## Valeurs

- Objets : calculées en remontant les recettes jusqu'aux matières premières ; usure et enchantements comptés.
- Pokémon : stats de base² × rareté (taux de capture, légendaire, fabuleux, ultra-chimère) × IV × 10 si shiny. Le niveau ne compte pas : tout le monde passe au même niveau dans l'arène. Les Pokémon gagnés arrivent au niveau 50.
- `/gamble value` (objet en main) ou `/gamble value <case 1-6>` (Pokémon) pour vérifier.

## Partie

- `/gamble menu` : écran de départ (durée, lancer, arrêter). `/gamble start [minutes]`, `/gamble stop`.
- Kit de départ et choix du starter, chrono en barre de boss, alertes à 10 / 5 / 1 min et décompte des 10 dernières secondes.
- Fin du chrono : tous les Pokémon passent niveau 50, soignés, et tout le monde est téléporté dans l'arène (`/gamble setarena` pour la placer, `/gamble arena` pour y aller tout de suite).
- Bonus : happy hour (chances boostées quelques minutes, `/gamble happyhour`), classement de la valeur d'équipe, `/duel <joueur> <case>` pour miser un Pokémon contre un ami.

## Réglages

`config/cobblemongamble.json` (créé au premier lancement) : multiplicateurs, avantage maison, valeur des enchantements, valeurs fixées à la main, liste noire, réglages Pokémon, partie et bonus.

## Compiler

Java 21 requis. `./gradlew build` → le jar est dans `build/libs/`. Chaque push compile aussi le mod sur GitHub Actions (jar téléchargeable dans l'onglet Actions).
