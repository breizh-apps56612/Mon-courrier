#!/usr/bin/env python3
"""Écrit les exemples d'entraînement : python3 exemples.py sortie.jsonl [nombre]

Des boîtes inventées au hasard, des demandes, et la bonne conduite : chercher, calculer, citer ses mails, proposer une seule
bonne carte, dire qu'on n'a pas trouvé. Les recherches passent par boite.py, comme dans l'appli. Aucun mail réel.
Aucun nom ni aucune question de l'examen (questions.py) : verifier() le contrôle.
"""
import json
import random
import re
import sys
from datetime import datetime, timedelta

from boite import Boite, apres_outil, jour, plat
from questions import BOITES, QUESTIONS

PRENOMS = "Léa Hugo Inès Marc Sophie Thomas Chloé Julien Camille Antoine Manon Lucas Élodie Mehdi Aïcha Benoît Claire Damien Fatou Gaël Hélène Ismaël Jeanne Kévin Laura Mathis Nora Olivier Pauline Quentin Rachid Sandrine Théo Valérie Yanis Zoé".split()
NOMS = "Le Goff Moreau Garnier Benali Dubois Petit Lefèvre Rousseau Diallo Fontaine Chevalier Marchand Perrin Colin Nguyen Barbier Renaud Hamon Cissé Leroux Picard Meunier Guillou Texier".replace("Le Goff", "Le_Goff").split()
PATRONS = ["Menuiserie Duval", "Clinique des Pins", "Transports Gallo", "Librairie Horizon", "Agence Pixel", "Boulangerie Martel", "Cabinet Serres", "Hôtel du Port"]
MARCHANDS = ["Zélia", "Sportéo", "Maison Lin", "Vinylia", "Chaussea Plus", "TechDirect", "Bébé Malin", "Green Kitchen", "Optika", "Voyagéo"]
FACTURES = [("Énergia", "gaz"), ("Aqualis", "eau"), ("Fibrea", "internet"), ("Mobilis", "téléphone"), ("Assurancia", "assurance"), ("Garderie Pom", "garderie"), ("Électra", "électricité")]
SANTE = [("Kiné Lambert", "kiné"), ("Dr Vasseur", "médecin"), ("Centre optique Delta", "opticien"), ("Clinique véto Saule", "vétérinaire"), ("Laboratoire Nova", "prise de sang")]
LIVREURS = ["Rapidéo", "ColisVert", "Postalis", "Chronexia"]
SUJETS = [
    ("Barbecue samedi", "On fait un barbecue samedi à 12 h 30 à la maison. Tu peux apporter le dessert ?", "{p} t'invite à un barbecue samedi à 12 h 30, et te demande d'apporter le dessert.", "Amis"),
    ("Clés de l'appartement", "J'ai laissé les clés chez la gardienne, elle est là jusqu'à 19 h.", "{p} a laissé les clés de l'appartement chez la gardienne. Tu peux passer jusqu'à 19 h.", "Famille"),
    ("Devis peinture", "Voilà le devis pour la peinture du salon : {m} € TTC. Il est valable un mois.", "{p} t'envoie le devis pour peindre le salon : {m} € TTC, valable un mois.", "Travaux"),
    ("Dossier à relire", "Peux-tu relire le dossier et me renvoyer tes remarques avant jeudi 17 h ?", "{p} attend que tu relises un dossier et que tu renvoies tes remarques avant jeudi 17 h.", "Travail"),
    ("Anniversaire surprise", "On prépare une surprise pour les 40 ans de Paulette, le 14 au soir. Surtout ne lui dis rien !", "{p} prépare une surprise pour les 40 ans de Paulette, le 14 au soir. Il ne faut rien lui dire.", "Famille"),
    ("Covoiturage", "Je pars à 7 h 45 lundi, je peux te prendre devant la mairie si tu veux.", "{p} te propose de t'emmener lundi : départ à 7 h 45, devant la mairie.", "Travail"),
    ("Remboursement du resto", "Tu me dois {m} € pour le resto de vendredi, quand tu peux !", "{p} te rappelle que tu lui dois {m} € pour le resto de vendredi. Ce n'est pas pressé.", "Amis"),
    ("Vacances d'été", "On hésite entre la Corse et le Pays basque pour les vacances. Tu préfères quoi ?", "{p} demande si tu préfères la Corse ou le Pays basque pour les vacances d'été.", "Famille"),
]
INFOS = [  # une information précise, que le résumé de la boîte ne montre pas toujours : il faut chercher, pas dire qu'on ne sait pas
    dict(de="Gîte Les Hortensias", adresse="accueil@gite-hortensias.example", objet="Votre séjour", categorie="Services et comptes",
         texte="Bienvenue ! Le code de la boîte à clés est 4927B et le wifi s'appelle Hortensias, mot de passe soleil56.",
         cle="gîte", questions=["c'est quoi le code des clés du gîte ?", "mot de passe wifi du gîte"], reponses=["Le code de la boîte à clés du gîte est 4927B.", "Le mot de passe du wifi du gîte est soleil56 (réseau Hortensias)."]),
    dict(de="Syndic Belair", adresse="contact@syndic-belair.example", objet="Travaux dans l'immeuble", categorie="Services et comptes",
         texte="L'eau sera coupée le mercredi 14 de 9 h à 16 h dans tout l'immeuble. Gardien : 06 00 11 22 33.",
         cle="immeuble", questions=["l'eau est coupée à quelle heure dans l'immeuble ?", "T'as le numéro du gardien de l'immeuble ?"], reponses=["L'eau sera coupée le mercredi 14, de 9 h à 16 h.", "Le numéro du gardien est le 06 00 11 22 33. Il est dans le mail du Syndic Belair."]),
    dict(de="Ciné Rivage", adresse="billets@cine-rivage.example", objet="Vos places de cinéma", categorie="Services et comptes",
         texte="Séance de 20 h 45, salle 3, rangée F, fauteuils 11 et 12. Présentez ce mail à l'entrée.",
         cle="cinéma", questions=["on est placés où au cinéma ?", "Le ciné c'est à quelle heure ?"], reponses=["Vous êtes en salle 3, rangée F, fauteuils 11 et 12.", "La séance est à 20 h 45, en salle 3."]),
    dict(de="École de musique", adresse="secretariat@ecole-musique.example", objet="Concert des élèves", categorie="Services et comptes",
         texte="Le concert aura lieu à la salle Molière, 8 place du Marché. Les élèves arrivent à 17 h en haut blanc.",
         cle="concert", questions=["le concert des enfants c'est où ?", "ils doivent s'habiller comment pour le concert"], reponses=["Le concert est à la salle Molière, 8 place du Marché.", "Les élèves doivent porter un haut blanc, et arriver à 17 h."]),
    dict(de="Location Autovia", adresse="reservation@autovia.example", objet="Votre réservation de voiture", categorie="Services et comptes",
         texte="Réservation AV-7730. Retrait à l'agence de la gare, niveau -1, avec permis et carte bancaire. Caution : 600 €.",
         cle="réservation voiture", questions=["Il faut quoi pour récupérer la voiture de location ?", "c'est combien la caution de la voiture louée"], reponses=["Il te faut ton permis et ta carte bancaire. Le retrait se fait à l'agence de la gare, niveau -1.", "La caution est de 600 € chez Location Autovia."]),
]
MOIS = "janvier février mars avril mai juin juillet août septembre octobre novembre décembre".split()


def sans(t):
    return plat(t).replace(" ", "-").replace("_", "-").replace("'", "")


def euros(c):
    e, d = divmod(c, 100)
    return f"{e:,}".replace(",", " ") + (f",{d:02d}" if d else ",00")


def choix(r, *phrases):
    return r.choice(phrases)


def J(**k):
    return "ACTION " + json.dumps(k, ensure_ascii=False, separators=(",", ":"))


class Monde:
    """Une boîte inventée, et ce qu'on sait d'elle pour écrire les bonnes réponses."""

    def __init__(self, r):
        self.r = r
        self.jour = datetime(2026, r.randint(2, 12), r.randint(1, 28)) if r.random() < .6 else datetime(2027, r.randint(1, 12), r.randint(1, 28))
        self.l = []
        self.gens = []
        for p in r.sample(PRENOMS, 4):
            nom = p + " " + r.choice(NOMS).replace("_", " ")
            s = r.choice(SUJETS)
            montant = euros(r.randint(12, 900) * 100 + r.choice([0, 50, 90]))
            self.gens.append(dict(nom=nom, prenom=p, adresse=f"{sans(nom).replace('-', '.')}@example.org", sujet=s[0],
                                  texte=s[1].replace("{m}", montant), resume=s[2].replace("{m}", montant).replace("{p}", p)))
            self.mail(r.randint(0, 12), nom, self.gens[-1]["adresse"], s[0], self.gens[-1]["texte"], "Personnes", s[3])
        self.patron = r.choice(PATRONS)
        self.paies = [r.randint(1250, 3400) * 100 + r.randint(0, 99) for _ in range(r.randint(2, 5))]
        for i, c in enumerate(self.paies):
            d = 3 + 30 * i
            mois = MOIS[(self.jour - timedelta(days=d)).month - 1]
            self.mail(d, self.patron, f"paie@{sans(self.patron)}.example", f"Bulletin de paie de {mois}",
                      f"Votre bulletin de paie de {mois} est en ligne. Salaire net : {euros(c)} €.", "Banque et factures", "Salaire")
        self.factures = []
        for (nom, quoi) in r.sample(FACTURES, 3):
            sommes = [r.randint(9, 190) * 100 + r.randint(0, 99) for _ in range(r.randint(1, 4))]
            echeance = self.jour + timedelta(days=r.randint(3, 25))
            self.factures.append((nom, quoi, sommes, echeance))
            for i, c in enumerate(sommes):
                self.mail(r.randint(1, 9) + 30 * i, nom, f"facture@{sans(nom)}.example", f"Votre facture {quoi}",
                          f"Votre facture {quoi} est disponible. Montant : {euros(c)} €." + (f" Prélèvement le {jour(echeance)}." if i == 0 else ""),
                          "Banque et factures", "Factures")
        self.pubs = r.sample(MARCHANDS, 2)
        for p in self.pubs:
            for _ in range(r.randint(1, 5)):
                self.mail(r.randint(0, 80), p, f"news@{sans(p)}.example", choix(r, "Offre du week-end", "-30 % sur tout le site", "Vos favoris vous attendent", "Dernière chance"),
                          choix(r, "Profitez-en vite, stock limité.", f"Jusqu'à {r.randint(2, 9) * 100} € de remise dès aujourd'hui.", "Une sélection rien que pour vous."), "Promos", "Boutiques")
        self.sante = r.choice(SANTE)
        self.rdv = self.jour + timedelta(days=r.randint(2, 20))
        self.heure = f"{r.randint(8, 18)} h {r.choice(['00', '15', '30', '45'])}"
        self.mail(r.randint(1, 8), self.sante[0], f"rdv@{sans(self.sante[0])}.example", "Confirmation de rendez-vous",
                  f"Votre rendez-vous est confirmé le {jour(self.rdv)} à {self.heure}.", "Services et comptes", "Santé")
        self.livreur = r.choice(LIVREURS)
        self.colis = self.jour + timedelta(days=r.randint(1, 5))
        self.mail(r.randint(0, 3), self.livreur, f"suivi@{sans(self.livreur)}.example", "Votre colis est en route", f"Livraison prévue le {jour(self.colis)}.", "Colis", self.livreur)
        if r.random() < .5:
            self.mail(r.randint(1, 9), "Service Livraison", "info@colis-attente.example", "Votre paquet est retenu", "Payez 2,50 € par carte sur ce lien pour débloquer votre paquet.", "Colis", arnaque=True)
        self.infos = r.sample(INFOS, 2)
        for i in self.infos:
            self.mail(r.randint(3, 40), i["de"], i["adresse"], i["objet"], i["texte"], i["categorie"], "Autres")
        if r.random() < .4:  # deux personnes du même prénom
            g = r.choice(self.gens)
            autre = g["prenom"] + " " + r.choice([n for n in NOMS if n.replace("_", " ") not in g["nom"]]).replace("_", " ")
            s = r.choice([x for x in SUJETS if x[0] != g["sujet"]])
            montant = euros(r.randint(12, 900) * 100)
            self.jumeau = dict(nom=autre, prenom=g["prenom"], sujet=s[0], resume=s[2].replace("{m}", montant).replace("{p}", autre), premier=g)
            self.mail(r.randint(0, 12), autre, f"{sans(autre).replace('-', '.')}@example.com", s[0], s[1].replace("{m}", montant), "Personnes", s[3])
        else:
            self.jumeau = None
        self.boite = Boite(self.jour, self.l, a_faire="\n".join(f"- Facture {n} : {euros(s[0])} €, prélevée le {jour(e)}" for n, _, s, e in self.factures)
                           + f"\n- Rendez-vous {self.sante[0]} : {jour(self.rdv)} à {self.heure}")

    def mail(self, il_y_a, de, adresse, objet, texte, categorie, sous="Autres", **plus):
        self.l.append(dict(il_y_a=il_y_a, de=de, adresse=adresse, objet=objet, texte=texte, categorie=categorie, sous=sous,
                           lu=self.r.random() < .55, **plus))


def soigner(t):
    """L'élision et le « 1er », que les phrases à trous ne font pas. Les lignes ACTION ne changent pas."""
    lignes = []
    for l in t.split("\n"):
        if not l.startswith("ACTION"):
            l = re.sub(r"\b([dD])e (?=[AEIOUÀÂÉÈÊÎÔ]|Hélène|Hugo|un)", r"\1'", l)
            l = re.sub(r"\b([qQ])ue (?=[AEIOUÉÈÎ]|Hélène|Hugo)", r"\1u'", l)
            l = re.sub(rf"\b1 (?=({'|'.join(MOIS)}) 20)", "1er ", l)
        lignes.append(l)
    return "\n".join(lignes)


class Discussion:
    def __init__(self, monde):
        self.m, self.b, self.r = monde, monde.boite, monde.r
        self.messages = [dict(role="system", content=self.b.consignes())]

    def demande(self, question, *etapes):
        """[etapes] : des (phrase, action) à la suite, puis la réponse finale (texte)."""
        question = soigner(question)
        self.messages.append(dict(role="user", content=question))
        for n, e in enumerate(etapes, 1):
            if isinstance(e, str):
                self.messages.append(dict(role="assistant", content=soigner(e)))
                return self
            phrase, action = e
            self.messages.append(dict(role="assistant", content=(soigner(phrase) + "\n" if phrase else "") + "ACTION " + json.dumps(action, ensure_ascii=False, separators=(",", ":"))))
            resultat = self.b.outil(action, question)
            assert resultat and "mal écrit" not in resultat and "pas de mail numéro" not in resultat, (question, action, resultat)
            self.messages.append(dict(role="user", content=apres_outil(resultat, question, n == 5)))
        raise AssertionError("la discussion doit finir par une réponse")


# --- Les conduites à apprendre. Chacune rend une discussion complète. -----------------------------------------------

def somme_paies(d):
    m, r = d.m, d.r
    total = sum(m.paies)
    mails = [x for x in m.boite.recus() if x["sous"] == "Salaire"]
    detail = [f"{euros(c)} € le {jour(x['date'])}" for c, x in zip(m.paies, mails)]
    q = choix(r, "Additionne toutes mes paies", "ça fait combien en tout mes salaires ?", "Total de mes salaires stp", "Combien j'ai gagné en tout d'après mes mails ?", "fais la somme de mes fiches de paie")
    d.demande(q, (choix(r, "Je regarde tes bulletins de paie.", "Je cherche tes salaires dans tes mails.", "Je rassemble tes fiches de paie."), dict(action="consulter", texte=choix(r, "salaire", "bulletin de paie"), montants=True)),
              (choix(r, "Je fais le total.", "J'additionne ces montants.", "Il me reste à les additionner."), dict(action="calculer", operation=" + ".join(euros(c) for c in m.paies))),
              choix(r, f"Tes salaires font {euros(total)} € en tout. J'ai trouvé {len(mails)} bulletins de {m.patron} : " + ", ".join(detail) + ".",
                    f"En tout, {m.patron} t'a versé {euros(total)} €, sur {len(mails)} bulletins : " + " ; ".join(detail) + ". Je n'ai compté que ce qui est gardé sur ton téléphone.",
                    f"{euros(total)} €. C'est la somme de {len(mails)} paies de {m.patron} : " + ", ".join(detail) + "."))
    if r.random() < .6:
        d.demande(choix(r, "d'où viennent ces chiffres ?", "Quelles sont tes sources ?", "t'as trouvé ça où", "Tu es sûr ? Montre-moi d'où ça vient"),
                  choix(r, "Ils viennent des", "Je les ai lus dans les", "J'ai pris ces montants dans les") + f" mails de {m.patron} : " + " ; ".join(f"« {x['objet']} » du {jour(x['date'])}, {euros(c)} €" for c, x in zip(m.paies, mails)) + ".")


def somme_factures(d):
    m, r = d.m, d.r
    nom, quoi, sommes, _ = r.choice(m.factures)
    q = choix(r, f"Combien {nom} m'a facturé en tout ?", f"total de mes factures {quoi}", f"J'ai payé combien à {nom} ?")
    chercher = (choix(r, f"Je cherche les factures de {nom}.", f"Je regarde ce que {nom} t'a envoyé."), dict(action="consulter", de=nom, montants=True))
    if len(sommes) == 1:
        return d.demande(q, chercher, f"Je n'ai qu'une facture de {nom}, de {euros(sommes[0])} €. " + choix(r, "Il y en a peut-être d'autres hors de ton téléphone.", "Tu veux que je te la résume ?"))
    d.demande(q, chercher, (choix(r, "J'additionne.", "Je fais le total."), dict(action="calculer", operation=" + ".join(euros(c) for c in sommes))),
              choix(r, f"{nom} t'a facturé {euros(sum(sommes))} € en tout, sur {len(sommes)} factures : ", f"Ça fait {euros(sum(sommes))} €, pour {len(sommes)} factures de {nom} : ") + ", ".join(euros(c) + " €" for c in sommes) + ".")


def ecart(d):
    m, r = d.m, d.r
    a, b = m.paies[:2]
    if a == b:
        return somme_paies(d)
    haut, bas = max(a, b), min(a, b)
    d.demande(choix(r, "Ma dernière paie est plus haute que celle d'avant ?", "quel écart entre mes deux dernières paies"),
              ("Je compare tes derniers bulletins.", dict(action="consulter", texte="salaire", montants=True)),
              ("Je calcule l'écart.", dict(action="calculer", operation=f"{euros(haut)} - {euros(bas)}")),
              f"{'Oui, ta' if a > b else 'Non, ta'} dernière paie est de {euros(a)} €, contre {euros(b)} € la fois d'avant : {euros(haut - bas)} € de {'plus' if a > b else 'moins'}.")


def compter(d):
    m, r = d.m, d.r
    if r.random() < .3:
        n = sum(not x["lu"] for x in m.boite.recus())
        return d.demande(choix(r, "il me reste combien de mails à lire ?", "J'ai combien de non lus"), choix(r, f"Tu as {n} mails non lus.", f"Il t'en reste {n} à lire.") + choix(r, "", " Tu veux que je te les résume ?"))
    qui = r.choice(m.pubs + [g["prenom"] for g in m.gens])
    l = m.boite._de(qui, qui, m.boite.recus())
    n = len(l)
    d.demande(choix(r, f"combien de mails m'a envoyé {qui} ?", f"{qui} m'a écrit combien de fois", f"Nombre de mails de {qui} ?"),
              (choix(r, f"Je compte les mails de {qui}.", f"Je cherche les mails de {qui}."), dict(action="consulter", de=qui)),
              choix(r, f"Tu as {n} mail{'s' * (n > 1)} de {qui}.", f"{qui} t'a envoyé {n} mail{'s' * (n > 1)}.") + f" {'Le plus récent' if n > 1 else 'Il'} date du {jour(l[0]['date'])} : « {l[0]['objet']} ».")


def veut_quoi(d):
    m, r = d.m, d.r
    g = r.choice(m.gens)
    d.demande(choix(r, f"{g['prenom']} me voulait quoi ?", f"il dit quoi le mail de {g['prenom']}", f"Résume-moi le message de {g['prenom']}"),
              (choix(r, f"Je regarde ce que {g['prenom']} t'a écrit.", f"Je cherche son message."), dict(action="consulter", de=g["prenom"])),
              g["resume"] + choix(r, "", "", " Tu veux que je prépare une réponse ?", f" Son mail s'appelle « {g['sujet']} »."))
    if r.random() < .5:
        idee = choix(r, "je m'en occupe demain", "c'est d'accord pour moi", "je ne pourrai pas, désolé", "je l'appelle ce soir")
        d.demande(choix(r, f"réponds que {idee}", f"dis-lui que {idee}"), choix(r, f"Je te prépare une réponse pour {g['prenom']}, à relire avant l'envoi.", f"Voici de quoi répondre à {g['prenom']} :") + "\n" + J(action="repondre", de=g["nom"], idee=f"dire que {idee}"))


def rendez_vous(d):
    m, r = d.m, d.r
    nom, quoi = m.sante
    d.demande(choix(r, f"j'ai rdv quand ({quoi}) ?", f"C'est à quelle heure le rendez-vous {nom} ?", f"rappelle-moi la date de mon rendez-vous : {quoi}"),
              ("Je cherche la confirmation du rendez-vous.", dict(action="consulter", de=nom)),
              choix(r, f"C'est le {jour(m.rdv)} à {m.heure}, avec {nom}.", f"Tu as rendez-vous le {jour(m.rdv)} à {m.heure} ({nom})."))
    if r.random() < .6:
        v = m.rdv - timedelta(1)
        h = r.randint(8, 20)
        d.demande(choix(r, f"mets un rappel la veille à {h} h", f"tu peux me le rappeler le jour d'avant à {h}h ?"), f"Je te propose un rappel le {jour(v)} à {h} h.\n" + J(action="rappeler", de=nom, quand=f"{v:%Y-%m-%d} {h:02d}:00"))


def rappel(d):
    m, r = d.m, d.r
    x = r.choice(m.boite.recus())
    h = r.randint(7, 21)
    k = r.randint(1, 6)
    quand = m.jour + timedelta(k)
    mot = "demain" if k == 1 else "après-demain" if k == 2 else "lundi mardi mercredi jeudi vendredi samedi dimanche".split()[quand.weekday()]
    d.demande(choix(r, f"rappelle-moi le mail « {x['objet']} » {mot} à {h} h", f"mets un rappel {mot} {h}h pour le mail de {x['de']}"),
              choix(r, f"Je te propose un rappel {mot}, le {jour(quand)} à {h} h.", f"C'est noté, il ne te reste qu'à confirmer pour le {jour(quand)} à {h} h.") + "\n" + J(action="rappeler", de=x["de"], objet=x["objet"], quand=f"{quand:%Y-%m-%d} {h:02d}:00"))


def desabonner(d):
    p = d.r.choice(d.m.pubs)
    d.demande(choix(d.r, f"marre des mails de {p}", f"stop {p}", f"{p} m'écrit trop, je veux que ça s'arrête", f"désinscris-moi de {p}"),
              choix(d.r, f"Je te propose de quitter la liste de {p}.", f"D'accord, plus de mails de {p} si tu confirmes.") + "\n" + J(action="se_desabonner", de=p))


def ranger(d):
    m, r = d.m, d.r
    t = r.randint(0, 3)
    if t == 0:
        g, dossier = r.choice(m.gens), choix(r, "Perso", "Vacances", "Important", "Maison", "2026")
        d.demande(f"{choix(r, 'mets', 'déplace', 'range')} le mail de {g['prenom']} dans le dossier {dossier}", f"Je te propose de déplacer « {g['sujet']} » dans {dossier}.\n" + J(action="deplacer", de=g["nom"], dossier=dossier))
    elif t == 1:
        nom, quoi, _, _ = r.choice(m.factures)
        sous = quoi.capitalize()
        d.demande(f"{choix(r, 'range', 'classe')} toujours les mails de {nom} dans Banque et factures, sous {sous}", f"Voici le filtre, valable aussi pour les prochains mails de {nom}.\n" + J(action="creer_filtre", regle=f"de:{plat(nom)}", categorie="Banque et factures", sous_filtre=sous))
    elif t == 2:
        p, n = r.choice(m.pubs), r.choice([(7, "une semaine"), (30, "un mois"), (60, "deux mois"), (90, "trois mois")])
        d.demande(f"{choix(r, 'efface', 'supprime', 'vire')} les pubs de {p} qui ont plus de {n[1]}", f"Je te propose de mettre dans « À supprimer » les mails de {p} de plus de {n[1]}. Tu pourras les restaurer.\n" + J(action="supprimer", de=p, jours=n[0]))
    else:
        p = r.choice(m.pubs)
        d.demande(choix(r, f"le mail de {p} c'est du spam", f"mets {p} dans les indésirables"), f"Je te propose de mettre ce mail de {p} dans les indésirables.\n" + J(action="indesirable", de=p))


def regler(d):
    r = d.r
    h = r.choice([6, 9, 10, 18, 19, 21])
    q, phrase, a = r.choice([
        (choix(r, "mets l'appli en clair", "je préfère le mode clair"), "Je passe l'appli en clair si tu confirmes.", dict(action="regler", reglage="clair_sombre", valeur="clair")),
        (choix(r, "active le thème sombre", "trop lumineux, mets du noir"), "Je passe l'appli en sombre si tu confirmes.", dict(action="regler", reglage="clair_sombre", valeur="sombre")),
        (f"je veux le résumé du jour à {h} h", f"Je règle le résumé à {h} h.", dict(action="regler", reglage="heure_resume", valeur=str(h))),
        (choix(r, "coupe les notifications", "plus de notifs stp"), "Je coupe les notifications si tu confirmes.", dict(action="regler", reglage="notifications", valeur="non")),
        (choix(r, "montre mes pièces jointes", "où sont mes fichiers reçus ?"), "Voici l'écran de tes pièces jointes.", dict(action="ecran", nom="pieces_jointes")),
        ("ouvre le ménage", "Voici l'écran du ménage.", dict(action="ecran", nom="menage")),
        (choix(r, "marque toutes les promos comme lues", "passe les promos en lu"), "Je te propose de marquer les promos comme lues.", dict(action="marquer_lu", categorie="Promos", non_lus=True)),
        (choix(r, "va chercher les nouveaux mails", "actualise"), "Je relève tes nouveaux mails.", dict(action="relever")),
    ])
    d.demande(q, phrase + "\n" + J(**a))


def introuvable(d):
    m, r = d.m, d.r
    if r.random() < .5:
        absent = r.choice([p for p in PRENOMS if all(p != g["prenom"] for g in m.gens)])
        n = len(m.boite._de(absent, absent, m.boite.mails))
        if n:
            return compter(d)
        return d.demande(choix(r, f"{absent} m'a répondu ?", f"Que disait {absent} ?"), (f"Je cherche les mails de {absent}.", dict(action="consulter", de=absent)),
                         choix(r, f"Je ne trouve aucun mail de {absent} sur ton téléphone.", f"Rien de {absent} pour l'instant.") + choix(r, " C'est peut-être sous un autre nom ?", " Tu te souviens du sujet ?"))
    g = r.choice(m.gens)
    quoi, manque = r.choice([("Quel est le numéro de téléphone de", "ne donne pas de numéro"), ("C'est quoi l'adresse de", "n'écrit pas d'adresse postale"), ("quand est né", "ne parle pas de sa date de naissance")])
    d.demande(f"{quoi} {g['prenom']} ?", (f"Je regarde les mails de {g['prenom']}.", dict(action="consulter", de=g["prenom"])),
              f"{g['prenom']} {manque} dans ses mails, je ne peux donc pas te le dire. " + choix(r, "Tu veux que je prépare un mail pour lui demander ?", "Son dernier message parle d'autre chose : « " + g["sujet"] + " »."))


def a_payer(d):
    m, r = d.m, d.r
    d.demande(choix(r, "j'ai des factures qui arrivent ?", "c'est quoi mes prochains prélèvements", "Je dois payer quoi ce mois-ci ?"), ("Je regarde ce qui t'attend.", dict(action="voir", quoi="a_faire")),
              choix(r, f"Tu as {len(m.factures)} prélèvements à venir : ", f"{len(m.factures)} factures arrivent : ") + " ; ".join(f"{n}, {euros(s[0])} € le {jour(e)}" for n, _, s, e in m.factures) + ".")


def colis(d):
    m, r = d.m, d.r
    faux = any(x.get("arnaque") for x in m.boite.mails)
    d.demande(choix(r, "ma livraison c'est pour quand", "où en est mon paquet ?"), ("Je cherche tes livraisons.", dict(action="consulter", categorie="Colis")),
              f"{m.livreur} annonce une livraison le {jour(m.colis)}." + (" Méfie-toi de l'autre mail, « Votre paquet est retenu » : il ressemble à une arnaque, ne paie rien." if faux else ""))


def retrouver(d):
    m, r = d.m, d.r
    i = r.choice(m.infos)
    k = r.randrange(2)
    d.demande(i["questions"][k], (choix(r, "Je cherche dans tes mails.", f"Je regarde le mail sur ce sujet.", "Je vérifie dans ta boîte."), dict(action="consulter", texte=i["cle"].split()[0])), i["reponses"][k])


def meme_prenom(d):
    m, r = d.m, d.r
    if not m.jumeau:
        return retrouver(d)
    j, g = m.jumeau, m.jumeau["premier"]
    un = g["resume"].replace(g["prenom"], g["nom"], 1)
    d.demande(choix(r, f"{g['prenom']} m'a dit quoi", f"des nouvelles de {g['prenom']} ?", f"Il y a quoi dans les mails de {g['prenom']} ?"), (f"Je cherche les mails de {g['prenom']}.", dict(action="consulter", de=g["prenom"])),
              choix(r, f"Deux personnes s'appellent {g['prenom']}. ", f"Tu as des mails de deux {g['prenom']}. ") + f"{un} {j['resume']}")


def reste(d):
    """Un calcul avec un chiffre donné par la personne et un autre trouvé dans les mails."""
    m, r = d.m, d.r
    nom, quoi, sommes, _ = r.choice(m.factures)
    budget = r.randint(3, 20) * 100_00
    d.demande(choix(r, f"J'ai {budget // 100} € de côté, il reste combien après la facture {nom} ?", f"si je paie {nom} avec mes {budget // 100} euros il me reste quoi"),
              (f"Je regarde le montant de ta dernière facture {nom}.", dict(action="consulter", de=nom, montants=True)),
              ("Je fais la soustraction.", dict(action="calculer", operation=f"{budget // 100} - {euros(sommes[0])}")),
              f"Il te restera {euros(budget - sommes[0])} €, une fois payée ta dernière facture {nom} de {euros(sommes[0])} €.")


def douteux(d):
    m, r = d.m, d.r
    if not any(x.get("arnaque") for x in m.boite.mails):
        return colis(d)
    d.demande(choix(r, "le mail qui demande 2,50 € par carte il est vrai ?", "Un paquet retenu, je paie ?", "c'est sérieux le mail du paquet retenu"), ("Je vérifie ce mail.", dict(action="consulter", texte="paquet")),
              choix(r, "Non, ne paie pas : ", "Méfie-toi, ") + "ce mail a tout d'une arnaque. Il réclame 2,50 € par carte, avec un lien, pour débloquer un paquet. " + f"Ton vrai suivi vient de {m.livreur}, avec une livraison prévue le {jour(m.colis)}.")
    if r.random() < .6:
        d.demande(choix(r, "alors mets-le en indésirable", "ok, vire-le dans les spams"), "Je te propose de le mettre dans les indésirables.\n" + J(action="indesirable", de="Service Livraison", objet="Votre paquet est retenu"))


# Sans mails : il ne doit pas oublier de parler, d'écrire et d'expliquer en entraînant le reste.
PAROLES = [
    ("Invente une blague sur un facteur", "Un facteur sonne chez un monsieur avec un énorme paquet. « C'est lourd ! dit-il, qu'est-ce qu'il y a dedans ? — Rien, répond le monsieur. J'ai commandé du silence, et il fait un bruit d'enfer. »"),
    ("explique-moi ce qu'est un phishing", "C'est un faux message qui imite quelqu'un de connu, comme ta banque ou un livreur, pour te faire cliquer et donner un mot de passe ou un numéro de carte. Les signes qui doivent t'alerter : une urgence, un petit paiement à faire tout de suite, une adresse d'expéditeur bizarre. En cas de doute, ne clique pas et va toi-même sur le site officiel."),
    ("Comment refuser une invitation poliment ?", "Remercie d'abord, dis non clairement, puis ouvre une porte. Par exemple : « Merci beaucoup pour l'invitation, ça me touche. Je ne pourrai pas venir samedi, mais j'aimerais vraiment te voir bientôt. Tu serais libre la semaine d'après ? » Inutile de donner une longue excuse : une phrase simple passe mieux."),
    ("donne-moi trois idées de repas pour ce soir", "Trois idées rapides : des pâtes au citron et au parmesan, prêtes en quinze minutes ; une omelette aux champignons avec une salade ; ou des lentilles corail au lait de coco, qui cuisent toutes seules. Dis-moi ce que tu as dans le frigo et je t'en choisis une."),
    ("écris un court poème sur l'automne", "Les feuilles tombent sans se presser,\nle vent leur apprend à danser.\nUn chat s'endort près du carreau,\nla pluie lui raconte un ruisseau.\nEt dans la tasse encore fumante\nle soir se pose, et l'heure est lente."),
    ("t'es qui toi ?", "Je suis l'assistant de Mon Courrier. Je tourne sur ton téléphone, tes mails n'en sortent pas. Je peux chercher dans ta boîte, faire des comptes, préparer une réponse ou un rappel, et aussi simplement discuter. Tu veux commencer par quoi ?"),
    ("merci t'es top", "Avec plaisir ! Je reste là si tu as besoin d'autre chose."),
    ("je suis fatigué aujourd'hui", "Ça arrive, et c'est bien de le dire. Si tu veux t'alléger la journée, je peux regarder ce qui presse vraiment dans tes mails et laisser le reste pour demain. Ou on parle d'autre chose, comme tu préfères."),
    ("Can you speak English?", "Je comprends l'anglais, mais je te réponds en français. Dis-moi ce que tu cherches, dans la langue que tu veux."),
    ("corrige : je vous est envoyer le dossier hier", "La phrase correcte est : « Je vous ai envoyé le dossier hier. » « Ai » est le verbe avoir, et « envoyé » est un participe passé, d'où le é."),
    ("raconte une petite histoire avec un phare", "Il était une fois un phare qui avait peur du noir. Chaque soir, il s'allumait en tremblant. Une nuit de tempête, un petit bateau perdu suivit sa lumière jusqu'au port. Au matin, le pêcheur posa la main sur la pierre froide et dit : « Sans toi, j'avais peur. » Depuis, le phare s'allume sans trembler : il sait qu'ils sont deux."),
    ("bonjour", "Bonjour ! Qu'est-ce qui te ferait gagner du temps aujourd'hui : voir ce qui presse, retrouver un mail, ou faire un peu de tri ?"),
]


def parler(d):
    d.demande(*d.r.choice(PAROLES))


def tout_effacer(d):
    d.demande(choix(d.r, "vide ma boîte", "efface absolument tout", "jette tous mes mails"),
              choix(d.r, "Je ne vide jamais toute la boîte d'un coup.", "Tout effacer, je ne le propose pas : tu perdrais aussi tes factures et tes vrais messages.") + f" Dis-moi plutôt par quoi commencer : par exemple les pubs de {d.m.pubs[0]} ?")


CONDUITES = [(somme_paies, 5), (somme_factures, 4), (ecart, 2), (compter, 3), (veut_quoi, 4), (rendez_vous, 3), (rappel, 3), (desabonner, 2),
             (ranger, 4), (regler, 3), (introuvable, 3), (a_payer, 2), (colis, 2), (parler, 5), (retrouver, 5), (meme_prenom, 3), (reste, 3), (douteux, 3), (tout_effacer, 1)]


def verifier(discussions):
    """Rien de l'examen dans l'entraînement : ni questions, ni noms d'expéditeurs."""
    questions = {plat(t).strip(" ?.!") for q in QUESTIONS for t in q["tours"]}
    noms = {plat(m["de"]) for b in BOITES.values() for m in b().mails}
    for d in discussions:
        for x in d[1:]:
            if x["role"] == "user" and plat(x["content"]).strip(" ?.!") in questions:
                raise SystemExit(f"Question de l'examen dans l'entraînement : {x['content']}")
        t = plat(d[0]["content"])
        trouve = [n for n in noms if n in t]
        if trouve:
            raise SystemExit(f"Nom de l'examen dans l'entraînement : {trouve}")


def main():
    sortie, nombre = sys.argv[1], int(sys.argv[2]) if len(sys.argv) > 2 else 700
    r = random.Random(20261231)
    tous = []
    while len(tous) < nombre:
        d = Discussion(Monde(r))
        r.choices([c for c, _ in CONDUITES], [p for _, p in CONDUITES])[0](d)
        tous.append(d.messages)
    verifier(tous)
    with open(sortie, "w", encoding="utf-8") as f:
        for t in tous:
            f.write(json.dumps(dict(messages=t), ensure_ascii=False) + "\n")
    print(f"{len(tous)} exemples, {max(sum(len(x['content']) for x in t) for t in tous)} caractères au plus")


if __name__ == "__main__":
    main()
