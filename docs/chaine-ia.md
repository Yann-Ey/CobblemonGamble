# Chaîne Claude + Gemini pour créer les mods

## En gros

```
Idée / vidéo US ──► Claude : fiche du mod + découpage en issues
                         │
                         ▼
        Gemini CLI (ton PC, abonnement) : code une issue ──► PR
                         │
                         ▼
     CI GitHub : compile ──► Claude : relecture stricte, corrections, tests
                         │
                         ▼
                 Fusion dans main ──► test en jeu sur ton PC
```

- **Claude = architecte + gros œuvre + relecteur.** Il cadre le mod (fiche de conception), code lui-même l'infrastructure et les grosses fonctionnalités (structure, réseau client/serveur, config, logique de jeu centrale), puis découpe le reste en petites issues précises avec critères d'acceptation. Il relit chaque PR de Gemini, renvoie la tâche s'il y a un défaut, corrige et fusionne.
- **Gemini = codeur des petites fonctionnalités.** Une fois l'infra en place, il prend une petite issue (un objet, une commande, un texte, un réglage, un écran simple), code en suivant `GEMINI.md`, fait un commit commenté.
- **GitHub = le point central.** Tout passe par issues et PR, donc tout est tracé et réversible.

## Installation (une seule fois, sur ton PC Windows)

1. **Node.js 20+** : https://nodejs.org (version LTS).
2. **Gemini CLI** : dans PowerShell, `npm install -g @google/gemini-cli`, puis lance `gemini` une fois et choisis **« Login with Google »** avec le compte de ton abonnement étudiant. Pas de clé API : c'est ton abonnement qui paie.
3. **GitHub CLI** : `winget install GitHub.cli`, puis `gh auth login`.
4. **Git** configuré (`git config --global user.name` / `user.email`).
5. **Java 21** pour compiler en local (sinon la CI GitHub compile quand même).
6. Optionnel : `npm install -g mcmodding-mcp` puis `npx mcmodding-mcp manage` (docs Fabric + mappings pour que Gemini n'invente pas d'API). Blockbench ouvert avec le plugin MCP pour les modèles.

Les serveurs MCP de Gemini sont déclarés dans `.gemini/settings.json`.

## Utilisation

1. Tu dis à Claude l'idée (ou un lien YouTube). Claude écrit les issues.
2. Dans le dossier du dépôt : `.\tools\gemini-task.ps1 -Issue 42`
3. Le script crée la branche `gemini/issue-42`, fait coder Gemini, pousse et ouvre la PR.
4. Tu dis à Claude « relis la PR de l'issue 42 ». Claude relit avec la checklist de la PR, corrige ou renvoie à Gemini, puis fusionne.

## Analyse de vidéos

- **Gemini** regarde directement une vidéo YouTube publique (colle le lien dans l'app Gemini ou dans Gemini CLI) : gratuit avec ton abonnement. Bon pour un premier résumé.
- **Claude** peut aussi regarder une vidéo YouTube (outil vidIQ, 25 crédits par vidéo) pour vérifier et produire la fiche du mod : mécaniques, objets, interfaces, règles, ce qu'on peut améliorer.
