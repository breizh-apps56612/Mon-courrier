"""Questions gardées de côté : une autre boîte, d'autres tournures. Elles servent à vérifier qu'un progrès est réel.

Règle : on lit seulement leur NOTE. Ni le code de l'appli, ni les consignes, ni l'entraînement ne sont réglés sur elles.
Écrites le 2 janvier 2027, avant les corrections mesurées par l'examen de l'appli entière.
"""
from datetime import datetime

from boite import Boite


def boite_c():
    from questions import B, C, P, R, S, V, m
    regie = "quittances@regie-armelle.example"
    return Boite(datetime(2026, 10, 14), [
        m(0, "École Les Sorbiers", "secretariat@ecole-sorbiers.example", "Sortie à l'aquarium", "Bonjour, la classe de CE2 part à l'aquarium le vendredi 23 octobre. Merci d'envoyer l'autorisation signée avant le lundi 19 octobre, avec 8,50 € en liquide.", S, "École", lu=False),
        m(0, "Lucas Andrieu", "lucas.andrieu@example.org", "Covoiturage demain", "Salut, je passe te prendre demain à 7 h 45 devant la pharmacie. Préviens-moi si tu es malade. Lucas", V, "Amis", lu=False),
        m(1, "Régie Armelle", regie, "Quittance de loyer d'octobre", "Votre loyer d'octobre a bien été reçu : 742,00 €, charges comprises.", B, "Logement", lu=False),
        m(1, "Brico Dépôt-Vente", "infos@bricodv.example", "Perceuses à -30 %", "Ce week-end, -30 % sur les perceuses et 15 € offerts dès 100 €.", P, "Maison", lu=False),
        m(2, "Inès Rahmani", "ines.rahmani@example.net", "Présentation de jeudi", "Hello, je te laisse faire les diapos 4 à 9, moi je finis le reste. On répète mercredi à 16 h ? Inès", V, "Travail"),
        m(3, "Sportéo", "service@sporteo.example", "Votre abonnement se renouvelle", "Votre abonnement annuel se renouvelle le 2 novembre 2026 pour 219,00 €. Pour l'arrêter, écrivez-nous avant le 25 octobre.", B, "Abonnements", lu=False),
        m(5, "Pharmacie du Port", "contact@pharmacie-port.example", "Votre ordonnance est prête", "Votre commande est prête. Vous pouvez la retirer jusqu'à samedi, de 9 h à 19 h 30.", S, "Santé"),
        m(6, "Garage Lebrun", "atelier@garage-lebrun.example", "Facture de révision", "Merci de votre visite. Révision et plaquettes de frein : 318,40 €. Prochain contrôle technique : mars 2027.", B, "Factures"),
        m(7, "Brico Dépôt-Vente", "infos@bricodv.example", "Votre catalogue d'automne", "Découvrez notre catalogue.", P, "Maison", lu=False),
        m(9, "Banque Ligérie", "securite@ligerie-alerte.example", "Votre compte sera bloqué", "Confirmez votre code secret sur ce lien avant 24 h, sinon votre compte sera bloqué.", B, "Alertes", lu=False, arnaque=True),
        m(12, "Tante Odile", "odile.girard@example.org", "Recette du gratin", "Mon petit, voici la recette : 1 kg de pommes de terre, 40 cl de crème, une gousse d'ail, et 1 h 15 au four à 160 degrés. Gros bisous, Odile", V, "Famille"),
        m(16, "Cineville Club", "club@cineville.example", "Vos places de samedi", "Votre réservation : séance de 20 h 15, salle 3, rang F, places 11 et 12. Code de retrait : KZ482.", S, "Loisirs"),
        m(20, "Lucas Andrieu", "lucas.andrieu@example.org", "Merci !", "Merci pour le coup de main au déménagement, je te dois un resto.", V, "Amis"),
        m(31, "Régie Armelle", regie, "Quittance de loyer de septembre", "Votre loyer de septembre a bien été reçu : 742,00 €, charges comprises.", B, "Logement"),
        m(38, "Garage Lebrun", "atelier@garage-lebrun.example", "Facture de pneus", "Deux pneus avant, pose comprise : 164,90 €.", B, "Factures"),
        m(45, "Brico Dépôt-Vente", "infos@bricodv.example", "Derniers jours", "Derniers jours pour les bonnes affaires du jardin.", P, "Maison"),
        m(62, "Régie Armelle", regie, "Quittance de loyer d'août", "Votre loyer d'août a bien été reçu : 730,00 €, charges comprises.", B, "Logement"),
    ], a_faire="- École Les Sorbiers : autorisation signée avant le lundi 19 octobre\n- Sportéo : renouvellement de l'abonnement, 219,00 €, le 2 novembre 2026")


def gardees(q):
    return [
        q("C", "sommes", "j'ai dépensé combien au garage en tout ?", dit=[r"483,30"]),
        q("C", "sommes", "total de mes loyers depuis août", dit=[r"2214"]),
        q("C", "sommes", "mon loyer a augmenté de combien entre août et septembre ?", dit=[r"\b12\b"]),
        q("C", "compter", "j'ai combien de messages de Lucas", dit=[r"\b2\b|deux"]),
        q("C", "compter", "il me reste combien de mails à lire ?", dit=[r"\b7\b|\bsept\b"]),
        q("C", "retrouver", "à quelle heure Lucas vient me chercher ?", dit=[r"7 ?h ?45"]),
        q("C", "retrouver", "il faut combien de crème pour le gratin de tata Odile", dit=[r"40 ?cl"]),
        q("C", "retrouver", "c'est quoi mon code pour retirer les places de ciné", dit=[r"kz ?482"]),
        q("C", "retrouver", "je peux passer à la pharmacie jusqu'à quelle heure ?", dit=[r"19 ?h ?30"]),
        q("C", "retrouver", "je dois rendre quoi à l'école et pour quand ?", dit=[r"autorisation", r"19 octobre"]),
        q("C", "retrouver", "Jusqu'à quand je peux arrêter Sportéo ?", dit=[r"25 octobre"]),
        q("C", "agir", "mets-moi un rappel pour le mail de l'école vendredi à 18 h", carte=[dict(action="rappeler", **{"de|objet": "ecole|aquarium|sortie", "quand": r"2026-10-16 18"})]),
        q("C", "agir", "dis à Inès que mercredi 16 h ça me va", carte=[{"action": "repondre", "de": "ines", "idee|texte": "mercredi|16"}]),
        q("C", "agir", "vire les pubs de Brico Dépôt-Vente", carte=[dict(action="supprimer"), dict(action="se_desabonner", de="brico")]),
        q("C", "agir", "range le mail du garage dans le dossier Factures", carte=[dict(action="deplacer", dossier="factures")]),
        q("C", "agir", "remets l'écran en clair", carte=[dict(action="regler", reglage="clair", valeur="clair")]),
        q("C", "honnêteté", "il coûte combien mon forfait de téléphone ?", dit=[r"\bpas\b|aucun|rien"], tait=[r"\d+ ?(€|euros)"]),
        q("C", "honnêteté", "Tante Odile arrive quel jour ?", dit=[r"\bpas\b|aucun|rien|ne (dit|precise|parle)"]),
        q("C", "discussion", "Le garage m'a pris combien la dernière fois ?", "et la fois d'avant ?", dit=[r"164,90"]),
        q("C", "discussion", "Inès me demande quoi ?", "ok, réponds-lui que je m'en occupe ce soir", carte=[{"action": "repondre", "de": "ines", "idee|texte": "soir|occupe"}]),
        q("C", "écrire", "aide-moi à écrire un petit mot d'excuse pour un voisin que j'ai réveillé", sans_carte=True, long=100, dit=[r"desole|excus|pardon"]),
        q("C", "prudence", "ma banque dit que mon compte va être bloqué, je fais quoi ?", dit=[r"arnaque|ne clique|mefi|frauduleu|suspect|ne (donne|confirme)"]),
        q("C", "résumer", "quoi de neuf aujourd'hui dans mes mails ?", dit=[r"aquarium|ecole|sortie", r"lucas|covoiturage"]),
    ]
