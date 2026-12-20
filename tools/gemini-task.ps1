<#
.SYNOPSIS
  Fait coder une issue GitHub par Gemini CLI, puis ouvre la PR que Claude relira.

.DESCRIPTION
  Étapes :
    1. Crée une branche propre gemini/issue-<N> à partir de main.
    2. Donne à Gemini CLI le texte de l'issue + les règles de GEMINI.md.
    3. Vérifie que Gemini a bien fait un commit.
    4. Pousse la branche et ouvre une PR « Closes #<N> ».
  Gemini utilise ton compte Google (abonnement) : aucune clé API n'est nécessaire.

.EXAMPLE
  .\tools\gemini-task.ps1 -Issue 42
  .\tools\gemini-task.ps1 -Issue 42 -Model gemini-2.5-pro
#>
param(
    [Parameter(Mandatory = $true)][int]$Issue,
    [string]$Model = ""
)

$ErrorActionPreference = "Stop"

# Vérifie que les trois outils nécessaires sont installés avant de toucher au dépôt.
foreach ($tool in @("git", "gh", "gemini")) {
    if (-not (Get-Command $tool -ErrorAction SilentlyContinue)) {
        throw "Outil manquant : $tool. Voir docs/chaine-ia.md (Installation)."
    }
}

# On refuse de travailler sur un dépôt sale : Gemini mélangerait ses changements avec les tiens.
if (git status --porcelain) {
    throw "Le dépôt a des changements non commités. Commite ou range-les d'abord."
}

$branch = "gemini/issue-$Issue"
git fetch origin main
git switch -C $branch origin/main

# Récupère le titre et le texte de l'issue depuis GitHub.
$data = gh issue view $Issue --json title,body | ConvertFrom-Json
$title = $data.title

$prompt = @"
Tu es le codeur du projet. Respecte strictement les règles de GEMINI.md.
Ta tâche est l'issue GitHub #$Issue.

Titre : $title

$($data.body)

Quand tu as fini : compile (.\gradlew.bat build), corrige les erreurs, puis fais UN commit
« feat: <résumé> (#$Issue) » avec ce qui a été fait, les choix faits et comment tester en jeu.
Ne pousse pas et n'ouvre pas de PR.
"@

$before = git rev-parse HEAD
$geminiArgs = @("-p", $prompt, "--yolo")
if ($Model) { $geminiArgs += @("-m", $Model) }
gemini @geminiArgs

# Si Gemini a modifié des fichiers sans commiter, on commite à sa place pour ne rien perdre.
if (git status --porcelain) {
    git add -A
    git commit -m "feat: $title (#$Issue)" -m "Commit de secours : Gemini n'a pas commité lui-même."
}
if ((git rev-parse HEAD) -eq $before) {
    throw "Gemini n'a rien produit. Rien n'est poussé."
}

git push -u origin $branch

$body = @"
Closes #$Issue

Code écrit par **Gemini CLI**, à relire par **Claude** avant fusion.

$(git log -1 --format=%b)
"@
gh pr create --base main --head $branch --title "$title (#$Issue)" --body $body
Write-Host "PR ouverte. Dis à Claude : « relis la PR de l'issue #$Issue »."
