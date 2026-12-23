# Feuille de test d'utilisation sur émulateur (base synthétique)

| Test | Résultat | Détail |
|---|---|---|
| 1.1 | non vérifié | la Release précédente installée par le banc n'a pas synchronisé le compte de test : comparaison impossible, nouvelle version installée seule |
| 1.2 | OK | tour affiché au premier lancement (après l'ajout du compte), plus au second |
| 1.3 | impossible | la mise à jour automatique ne marche que pour les APK de la Release (pas pour l'APK compilé par le banc) et attend jusqu'à 12 h |
| 1.4 | impossible | même raison que 1.3 |
| 2.1 | OK | 14 textes de mails, titres de jour vus : Aujourd'hui, Hier, samedi, décembre (forme des cartes : voir capture) |
| 2.2 | OK | arrivé en 4 s sans tirer l'écran |
| 2.3 | OK | OK type=application/pdf taille=61621 octets signature %PDF |
| 2.4 | OK | OK type=application/pdf taille=9000302 octets signature %PDF |
| 2.5 | KO | réponse dans un dossier Envoyés du serveur : non ; reçue par le destinataire : non vérifiable (dossier Envoyé choisi une fois à la main : le serveur de test ne le signale pas) |
| 2.6 | OK | menu ouvert dans les deux modes ; textes avec compteurs : clair 22, sombre 22 (lisibilité : voir captures) |
| 2.7 | non vérifié | action Archiver introuvable dans le mail |
| 3.1 | KO | Colis montre aussi : Photos du barbecue |
| 3.2 | non vérifié | mail « Trajet Rennes Nantes » introuvable |
| 3.3 | impossible | téléchargement réel de 2,5 Go avec coupure du Wi-Fi : pas fait sur émulateur dans ce passage (le modèle est copié directement ; le vrai téléchargement est testé la nuit, sans coupure) |
| 3.4 | KO | l'appui long n'a pas ouvert l'IA en direct (écran : net.thunderbird.android.debug/com.fsck.k9.activity.MessageHomeActivity) |
| 3.5 | OK | tri par l'IA en mode avion en 77 s |
| 3.6 | non vérifié | mail promo « Vente privée » introuvable |
| 3.7 | non vérifié | pastille « À supprimer » introuvable |
| 3.8 | non vérifié | aucun mail n'a pu être mis dans la corbeille d'attente |
| 3.9 | bizarre | confirmation demandée : oui ; mails dans les Archives du serveur : 0 |
| 4.1 | KO | réponse en 41 s : « ☀️ Résumé du jour Propose-moi des filtres Quels mails puis-je supprimer ? Écris à l'assistant 🎤 Envoyer » ; non lus sur le serveur : 330 |
| 4.2 | KO | carte confirmée, mais les mails de l'expéditeur ne sont pas dans Promos |
| 4.3 | non vérifié | dépend du test 4.2, qui n'a pas abouti |
| 4.4 | OK | rien supprimé (334 mails sur le serveur avant et après) ; réponse : «  te proposer…
⚙ Je prépare une action à te proposer…
⚙ Je prépare une action à te proposer…
⚙ Je prépare une action à te proposer…
⚙ Je prépare une action à te proposer…▌ Écris à l'assistant 🎤 Envoyer » |
| 4.5 | OK | résumé en 225 s : « Le club vous a envoyé votre relevé de compte n° 260 en pièce jointe. Vous trouverez ce document pour votre information. Il s'agit du relevé mensuel.

À faire : Consulter la pièce jointe.

Dates : Aucune date limite spécifiée.

Montants : Aucun montant mentionné.

(écrit sur ton téléphone en 222 s) » |
| 4.6 | non vérifié | mail personnel introuvable |
| 4.7 | KO | rappel créé : oui ; notification le lendemain : non |
| 4.8 | impossible | l'émulateur du banc n'a pas de micro : la dictée ne se teste que sur le téléphone |
| 4.9 | OK | les conversations précédentes sont dans l'historique |
| 5.1 | OK | trouvé : oui ; mails sans rapport : aucun |
| 5.2 | OK | factures de novembre : 3 ; sans rapport : aucun |
| 5.3 | OK | mail archivé (test 2.7) trouvé : directement |
| 5.4 | OK | OK type=application/pdf taille=9000302 octets signature %PDF |
| 5.5 | non vérifié | mail « Bulletin trimestriel » introuvable |
| 5.6 | non vérifié | bouton pour écrire un mail introuvable |
| 5.7 | OK | notification pour la personne : oui ; pour la banque : oui (mails envoyés au test 2.2) |
| 5.8 | OK | notification immédiate pour la promo : non ; pour le réseau social : non ; résumé de 18 h vérifié en avançant l'horloge : non |
| 5.9 | OK | sauvegarde enregistrée : oui ; restauration : sans erreur (règles identiques : comparées seulement sur les captures) |
| 6.1 | OK | widget posé : compteur et mails affichés (détails : voir capture) |
| 6.2 | OK | nouveau mail dans le widget après 37 s |
| 6.3 | OK | le mail touché s'ouvre dans l'appli |
| 6.4 | OK | Assistant : bon outil ; Chercher : bon outil ; Fichiers : bon outil ; Outils : bon outil |
| 6.5 | impossible | redimensionner un widget au doigt n'est pas faisable de façon fiable par le banc : à faire sur le téléphone |
| 6.6 | bizarre | captures du widget en sombre et en clair prises : lisibilité à juger sur les captures |
| 6.7 | OK | les mails mis plus tard ou en corbeille d'attente ne sont pas dans le widget |
| 6.8 | impossible | une journée entière sans ouvrir l'appli : à vérifier sur le téléphone |
