# Modpacks du Gamble

Quatre packs, Minecraft 1.21.1, Fabric 0.20.1 :

| Dossier | Pour | Contenu |
| --- | --- | --- |
| `tournage` | Modrinth App | jeu, optimisation, Iris + Complementary, Flashback, Essential |
| `apres-record` | Modrinth App | le même, plus Axiom, Easy NPC et Gamma Utils |
| `lunar-tournage` | Lunar Client | le même que `tournage`, sans Essential, avec Sodium 0.8.15 |
| `lunar-apres-record` | Lunar Client | le même, plus Axiom, Easy NPC et Gamma Utils |

`build.ps1` les fabrique dans `build/modpack`. Le stade (`arena.nbt`) n'est jamais dans un pack : il n'est pas redistribuable. L'hôte le copie dans `config/cobblemongamble/arenas/` de son profil.

Pièges :
- Dans un pack importé, Lunar n'ajoute pas Iris, Sodium ni Cloth Config : le pack doit les contenir. On prend Sodium 0.8.15, la version de Lunar, incompatible avec Sodium Extra et Reese's Sodium Options : ces deux mods restent hors des packs Lunar.
- La touche R doit rester libre pour les combats Cobblemon : `options.txt` retire celles d'Iris et d'Essential.
- Tous les joueurs doivent avoir le même pack : un joueur sans Easy NPC est refusé si l'hôte l'a.
