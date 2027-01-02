# Examen du modèle d'IA

Note le modèle seul, sans l'appli : `python3 tools/modele/examen.py modele.litertlm sortie/`. Sur GitHub : « Examen du modele d'IA ».

- `consignes.py` lit les consignes de l'Assistant dans le code de l'appli ; `boite.py` imite ses recherches.
- `questions.py` : deux boîtes inventées et des questions dont la réponse est connue. Jamais utilisées pour entraîner.
- L'examen ne passe pas par les rattrapages de l'appli (AssistantBrain) : il montre ce que le modèle sait faire seul.
  Le stress test sur émulateur (`tools/tests/`) note, lui, l'appli entière.

# Entraînement

`exemples.py` écrit les exemples (boîtes inventées au hasard, aucun nom ni question de l'examen). `entrainement-kaggle.ipynb`
fait tout sur Kaggle, gratuitement : exemples, `entrainer.py` (LoRA), `convertir.sh` (fichier `.litertlm`), puis le même examen.
Un Gemma entraîné ne remplace celui de l'appli que s'il fait mieux ici, puis sur le téléphone.
