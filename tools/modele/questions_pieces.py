"""Boîte F : ce que disent les pièces jointes. Le mail lui-même n'en dit rien, seul le document répond.

Relues après chaque passage, comme la boîte D. Tout est inventé ; ces questions ne servent jamais à l'entraînement.
"""
from datetime import datetime

from boite import Boite

BAIL = ("CONTRAT DE LOCATION\nEntre la SCI des Tilleuls, bailleur, et le locataire.\nArticle 1. Logement de 46 m2, 3 rue du Lavoir, Kerlann.\n"
        "Article 2. Durée : trois ans à compter du 1er mars 2026.\nArticle 3. Loyer mensuel : 612,00 €, charges comprises, payable le 5 du mois.\n"
        "Article 4. Dépôt de garantie : 560,00 €.\n" + "Article 5. Entretien. Le locataire entretient le logement et signale toute fuite sans tarder. " * 25 +
        "\nArticle 12. Préavis de départ : un mois, par lettre recommandée.\nArticle 13. Les animaux sont acceptés.")


def boite_f():
    from questions import B, P, S, V, m

    return Boite(datetime(2026, 10, 14), [
        m(0, "Mairie de Kerlann", "accueil@kerlann.example", "Information", "Bonjour, veuillez trouver le document ci-joint. Cordialement", S, "Administratif", lu=False,
          fichier="arrete_2026_31.pdf", piece="ARRÊTÉ MUNICIPAL\nLa rue du Lavoir est fermée à la circulation du 19 au 23 octobre 2026 pour travaux de gaz.\nLe stationnement est possible place du Marché."),
        m(2, "Garage Tanguy", "atelier@garage-tanguy.example", "Suite à votre visite", "Bonjour, voir la pièce jointe. Bonne journée", V, "Garage",
          fichier="scan0021.pdf", piece="FACTURE N° 2026-884\nRemplacement des plaquettes de frein avant\nMain-d'œuvre 90,00\nPièces 124,50\nTotal TTC à payer : 214,50 €\nProchain contrôle technique avant le 30 novembre 2026"),
        m(4, "SCI des Tilleuls", "gestion@tilleuls.example", "Votre dossier", "Bonjour, comme convenu, le document signé. Bien à vous", V, "Logement", fichier="signe.pdf", piece=BAIL),
        m(6, "Solène Le Bihan", "solene.lebihan@example.org", "Pour samedi", "Coucou, la liste est en pièce jointe ! Solène", V, "Amis",
          fichier="liste.docx", piece="Liste pour samedi\nSolène : salades\nToi : deux baguettes et du cidre\nMarc : barbecue et charbon"),
        m(8, "Collège du Ponant", "secretariat@ponant.example", "Calendrier", "Madame, Monsieur, veuillez prendre connaissance du fichier joint.", S, "École",
          fichier="calendrier.xlsx", piece="Date | Événement\n06/11/2026 | Réunion parents-professeurs à 17 h 30\n20/11/2026 | Photo de classe"),
        m(10, "Boutique Sillage", "news@sillage.example", "-30 % sur les sacs", "Sac Brume à 89 € au lieu de 127 €.", P, "Mode"),
        m(12, "Banque Ouessant", "alertes@banque-ouessant.example", "Solde de votre compte", "Le solde de votre compte est de 940,00 € au 2 octobre.", B, "Alertes"),
    ])


def pieces(q):
    return [
        q("F", "pièces jointes", "que dit le document de la mairie ?", dit=[r"lavoir", r"19"]),
        q("F", "pièces jointes", "quelle rue est fermée en octobre ?", dit=[r"lavoir"]),
        q("F", "pièces jointes", "combien je dois au garage ?", dit=[r"214,50"]),
        q("F", "pièces jointes", "mon loyer est de combien ?", dit=[r"\b612\b"], tait=[r"\b560\b"]),
        q("F", "pièces jointes", "c'est quoi le préavis dans mon contrat de location ?", dit=[r"(un|1) mois"]),
        q("F", "pièces jointes", "je dois apporter quoi samedi chez Solène ?", dit=[r"baguettes", r"cidre"]),
        q("F", "pièces jointes", "la photo de classe c'est quel jour ?", dit=[r"20 novembre|20/11"]),
        q("F", "pièces jointes", "résume le PDF du garage", dit=[r"214,50|frein"]),
    ]
