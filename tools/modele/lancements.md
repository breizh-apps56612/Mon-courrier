# Entraînements lancés sur Kaggle

Un envoi qui change ce fichier, avec [kaggle] dans son message, lance le carnet.

- 1er janvier 2027, essai 1 : 1 000 exemples, LoRA r=16, une passe, recette gemma4_mixed48_b32_octav. Note à battre : 32/44.
- 1er janvier 2027, 13 h 07, essai 2 : mêmes réglages (essai 1 refusé, compte Kaggle trop récent).
  Essai 2 arrêté : ni carte graphique ni Internet sur Kaggle (numéro de téléphone sans doute pas vérifié).
- 1er janvier 2027, 13 h 18, essai 3 : mêmes réglages, téléphone vérifié.
- 1er janvier 2027, 14 h 55, essai 4 : l'essai 3 a entraîné Gemma (85 min, erreur de contrôle 0,075), puis la conversion n'a pas pu installer ses outils. Corrigé avec uv, et un essai à blanc de la conversion passe maintenant avant l'entraînement.
- 1er janvier 2027, 15 h 00, essai 5 : l'essai 4 s'est arrêté au bout de 5 min, à l'essai à blanc : la conversion demandait plus que la mémoire de Kaggle. Elle lit maintenant les poids au fur et à mesure.
- 1er janvier 2027, 15 h 09, essai 6 : l'essai 5 s'est arrêté à l'essai à blanc, il manquait tf-nightly pour lire les poids au fur et à mesure. Conversion vérifiée avant l'envoi sur un Gemma miniature.
- Essai 6, à 20 h 45 : l'essai à blanc a réussi (conversion du vrai Gemma en 2 h 06, 2,7 Go, il répond), l'entraînement aussi (86 min, erreur de contrôle 0,071). Conversion du Gemma entraîné en cours, puis examen (environ 100 s par question).
- Essai 6, note à 22 h 20 : 34/44 (Gemma officiel : 32/44). Écart trop petit pour compter, et des mots déformés (« Voultéa » pour « Voltéa ») : pas mis dans l'appli.
