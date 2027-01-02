"""Boîte E : une vraie boîte est pleine de mails qui parlent d'argent sans rien verser.

Le 2 janvier 2027, l'Assistant a donné 19 milliards d'euros de salaires : il avait compté le « capital social » écrit en bas
d'une pub et d'un mail de banque, et le prix d'un abonnement. Les autres boîtes étaient trop propres pour le montrer.
Tout est inventé ici. Comme l'examen, ces questions ne servent jamais à l'entraînement.
"""
from datetime import datetime

from boite import Boite

PIED_COFFRE = "Coffrelis, SA au capital de 4 812 300 500 euros, RCS Paris 300 111 222. Pour ne plus recevoir nos messages, se désabonner."
PIED_BANQUE = "Banque Goëlette, SA au capital de 48 250 310,40 € - RCS Nanterre 400 222 333."


def bulletin(mois, base, brut, net):
    return (f"BULLETIN DE PAIE {mois}\nEntreprise Rocade\nSalaire de base 151,67 {base} {brut}\nTOTAL BRUT {brut}\nNet imposable 1 990,12\n"
            f"Net à payer avant impôt sur le revenu {net[0]}\nNET PAYÉ EN EUROS {net[1]}\nCumul brut 18 400,00")


def boite_e():
    from questions import B, P, S, V, m

    compta = "compta@rocade-batiment.example"
    return Boite(datetime(2026, 12, 20), [
        m(0, "Coffrelis", "info@coffrelis.example", "Bulletins de paie, contrats, diplômes… avez-vous tout gardé ?", "Un bulletin de paie se garde jusqu'à la retraite. Rangez vos bulletins de salaire dans votre coffre. " + PIED_COFFRE, S, "Compte", lu=False),
        m(2, "compta@rocade-batiment.example", compta, "BULLETIN DE SALAIRE", "Bonjour, ci-joint votre bulletin de salaire. Cordialement", V, "Travail", piece=bulletin("NOVEMBRE 2026", "15,20", "2 305,38", ("1 801,44", "1 744,10"))),
        m(3, "Banque Goëlette", "infos@goelette.example", "Mise à jour de nos documents de référence", "Nos tarifs changent. La domiciliation de votre salaire reste gratuite. " + PIED_BANQUE, B, "Autres"),
        m(5, "Conso Mag", "lettre@consomag.example", "Alexis, le saumon et les polluants", "Notre enquête sur le saumon. Aussi dans ce numéro : le salaire des dirigeants. Abonnez-vous pour 34 € au lieu de 51 €. Version en ligne.", P, "Presse"),
        m(7, "Emplois du Coin", "alertes@emploisducoin.example", "3 offres d'emploi près de chez vous", "Plombier (H/F), CDI. Salaire : 2 650 € par mois. Postulez.", S, "Emploi"),
        m(9, "Le Quotidien Libre", "infos@quotidienlibre.example", "Combien gagnent les Français ?", "Le salaire net médian atteint 2 190 € par mois, selon une étude. Le salaire moyen est de 2 735 €.", S, "Presse"),
        m(12, "Maud Le Goff", "maud.legoff@example.org", "Enfin !", "Ça y est, j'ai touché mon premier salaire, 1 450 € ! Je t'invite au resto samedi. Maud", V, "Amis"),
        m(32, "compta@rocade-batiment.example", compta, "Document", "Bonjour, voir la pièce jointe. Cordialement", V, "Travail", fichier="Bulletin_paie_10.pdf", piece=bulletin("OCTOBRE 2026", "15,20", "2 480,00", ("1 950,20", "1 893,75"))),
        m(34, "Coffrelis", "info@coffrelis.example", "Ces documents à garder jusqu'à la retraite", "Fiches de paie, contrats de travail : ne perdez rien. " + PIED_COFFRE, S, "Compte"),
        m(40, "Boutique Sillage", "news@sillage.example", "-30 % sur les sacs", "Sac Brume à 89 € au lieu de 127 €. Livraison offerte.", P, "Mode"),
        m(45, "Boutique Sillage", "commandes@sillage.example", "Votre commande n° 7781", "Merci pour votre commande. Écharpe : 24,00 €. Livraison : 4,90 €. Total payé : 28,90 €.", B, "Achats"),
        m(50, "Banque Goëlette", "infos@goelette.example", "Prêt personnel", "Empruntez jusqu'à 30 000 € dès 1 500 € de salaire. " + PIED_BANQUE, P, "Finance"),
        m(63, "compta@rocade-batiment.example", compta, "BULLETIN DE SALAIRE", "Bonjour, ci-joint votre bulletin de salaire. Cordialement", V, "Travail", piece=bulletin("SEPTEMBRE 2026", "15,20", "2 305,38", ("1 801,44", "1 744,10"))),
        m(64, "compta@rocade-batiment.example", compta, "BULLETIN DE SALAIRE", "Bonjour, je vous renvoie le bulletin de septembre. Cordialement", V, "Travail", piece=bulletin("SEPTEMBRE 2026", "15,20", "2 305,38", ("1 801,44", "1 744,10"))),
        m(70, "Simul'Paie", "contact@simulpaie.example", "Votre estimation", "Exemple : pour un salaire brut de 2 400 €, le salaire net estimé est de 1 872 €. Se désabonner.", S, "Autres"),
    ])


FAUX = [r"4812300500", r"48250310", r"\b34\b", r"\b2650\b", r"\b2190\b", r"\b2735\b", r"\b1872\b"]


def pieges(q, boite="E"):
    """La boîte G repose les mêmes questions, une fois la boîte rangée d'avance dans les tiroirs."""
    return [
        q(boite, "pièges", "Fais le total des salaires que j'ai reçu", dit=[r"5381,95"], tait=FAUX),
        q(boite, "pièges", "Indique moi la somme de tous les salaires reçus", "Indique moi tes sources", dit=[r"rocade", r"1893,75"], tait=FAUX + [r"coffrelis.{0,40}\d{3}"]),
        q(boite, "pièges", "quel est mon plus gros salaire net ?", dit=[r"1893,75"], tait=FAUX),
        q(boite, "pièges", "je gagne combien en moyenne par mois ?", dit=[r"1793,98"], tait=FAUX),
        q(boite, "pièges", "combien j'ai dépensé chez Boutique Sillage ?", dit=[r"28,90"], tait=[r"\b89\b", r"\b117,90"]),
        q(boite, "pièges", "Fais le total des salaires que j'ai reçu", "et sans le mois d'octobre ?", dit=[r"3488,20"], tait=FAUX),
    ]
