# Site de présentation de Mon Courrier

Site statique, sans étape de compilation : ouvrir `index.html` avec un petit serveur suffit.

- `palettes.js` est tiré de `LookPalettes.kt` et `LookPalettesMore.kt` par `verifier.py --noter`.
- `demo.js` reprend les écrans de `LookCasiers.kt`, `LookUnParUn.kt`, `LookPaysage.kt`, `LookCadran.kt`, `LookMosaique.kt`, `LookOrigami.kt`, `LookRead.kt`, `LookMenu.kt` et `LookMoreMenu.kt`. Les dates y suivent le jour de la visite. Tous les mails sont inventés.
- `site.js` gère le changement de thème, la liste des fonctions et le lien vers le dernier APK dont le commit a réussi le banc (`tests.yml` sur dev).
- `?theme=` suivi de `casiers`, `unparun`, `paysage`, `cadran`, `mosaique` ou `origami` ouvre le site directement dans une apparence.
- `verifier.py` dit si des écrans validés par le banc ont changé depuis la dernière reprise (`sources.json`).
- Avant chaque mise en ligne : `verifier.py --version`, qui note l'APK de secours.
- `verifier.js` essaie le site dans un navigateur : `node site/verifier.js <adresse>`.
- Ne pas mettre en ligne `verifier.*`, `sources.json` et ce fichier.
