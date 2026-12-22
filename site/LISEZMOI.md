# Site de présentation de Mon Courrier

Site statique, sans étape de compilation : ouvrir `index.html` avec un petit serveur suffit.

- `palettes.js` est tiré de `LookPalettes.kt` par `verifier.py --noter`.
- `demo.js` reprend les écrans de `LookCasiers.kt`, `LookUnParUn.kt`, `LookRead.kt` et `LookMenu.kt`. Tous les mails sont inventés.
- `site.js` gère le changement de thème, la liste des fonctions et le lien vers le dernier APK dont le commit a réussi le banc (`tests.yml` sur dev).
- `?theme=casiers` ou `?theme=unparun` ouvre le site directement dans un thème.
- `verifier.py` dit si des écrans validés par le banc ont changé depuis la dernière reprise (`sources.json`).
- Avant chaque mise en ligne : `verifier.py --version`, qui note l'APK de secours.
- `verifier.js` essaie le site dans un navigateur : `node site/verifier.js <adresse>`.
- Ne pas mettre en ligne `verifier.*`, `sources.json` et ce fichier.
