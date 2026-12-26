<p align="center">
  <img src="docs/logo.png" width="256" alt="Logo de Cobblemon Gamble">
</p>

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

- `/gamble menu` : stand de foire où tout se règle (partie, roue, twists, événements, arène), puis « En jeu ! ». `/gamble start [minutes]`, `/gamble stop`.
- Kit de départ et choix du starter, alertes à 10 / 5 / 1 min et décompte des 10 dernières secondes.
- En bas à droite de l'écran : le temps restant, la valeur d'équipe de chaque joueur (Tab ajoute les noms) et la durée de l'événement en cours. La touche **J** cache tout (modifiable dans les options de Minecraft).
- Fin du chrono : tous les Pokémon passent niveau 50, soignés, et tout le monde est téléporté dans l'arène (`/gamble setarena` pour la placer, `/gamble arena` pour y aller tout de suite). Chaque combat s'ouvre sur un écran de duel et la partie se termine au Panthéon du gagnant (`/gamble debug pantheon` pour le revoir).
- L'arène est toujours à midi et sans pluie pendant les combats (`arenaDaylight` dans la config).
- Si le jeu plante ou si le monde est fermé en pleine partie, le chrono et les scores reprennent à la réouverture dès que tous les joueurs sont revenus (`/gamble resume` pour ne pas attendre). Si un joueur quitte la finale, `/gamble arena` la relance.
- Bonus : happy hour (chances boostées quelques minutes, `/gamble happyhour`), `/duel <joueur> <case>` pour miser un Pokémon contre un ami.
- Coupure ou plantage : les joueurs sont enregistrés au lancement puis toutes les 30 s (`PlayerSaves`), et le chrono toutes les 10 s. Pendant la finale, personne ne prend de dégâts et rien n'apparaît dans le stade.

## Images des Pokémon

Le Panthéon montre les Pokémon en pixel art si le pack de textures privé `pokemon-pixel-art.zip` est activé chez chaque joueur. Sans lui, ce sont les modèles 3D de Cobblemon. Ces images ne sont pas redistribuables : elles ne doivent jamais entrer dans ce dépôt.

## Réglages

`config/cobblemongamble.json` (créé au premier lancement) : multiplicateurs, avantage maison, valeur des enchantements, valeurs fixées à la main, liste noire, réglages Pokémon, partie et bonus.

## Compiler

Java 21 requis. `./gradlew build` → le jar est dans `build/libs/`. Chaque push compile aussi le mod sur GitHub Actions (jar téléchargeable dans l'onglet Actions).

## Logo

Miaouss devant la roue, entouré de pièces et de jetons, photographié dans le jeu avec le Studio photo de [BrollStudio](https://github.com/Yann-Ey/BrollStudio). Le modèle de Miaouss vient de [Cobblemon](https://modrinth.com/mod/cobblemon), sous licence [CC BY-NC 3.0](https://creativecommons.org/licenses/by-nc/3.0/deed.fr) : pas d'usage commercial du logo.
