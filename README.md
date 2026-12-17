# Échecs : widget Android

Un problème d'échecs Lichess à jouer directement sur l'écran d'accueil (Android 12 ou plus récent).

- Touche une pièce puis sa case d'arrivée, ou directement la case quand une seule pièce peut y aller.
- Résolu : le problème suivant arrive tout seul. Plusieurs problèmes sont gardés d'avance.
- Bilan des 28 derniers problèmes : vert sans erreur, rouge avec erreur ou abandonné.

## Installer

Télécharge `Echecs.apk` depuis la dernière release, ouvre-le sur le téléphone et autorise l'installation.
Puis appui long sur l'écran d'accueil, Widgets, Échecs.

Chaque push sur `main` compile l'APK (GitHub Actions) et publie une release.
Le workflow « Test émulateur » joue des coups dans un émulateur et range captures et rapport dans la branche `test-results`.
