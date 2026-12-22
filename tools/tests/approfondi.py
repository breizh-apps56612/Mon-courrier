#!/usr/bin/env python3
"""Tests approfondis de Mon Courrier, sur n'importe quelle boîte déjà configurée (vraie boîte copiée, ou grosse
boîte synthétique du banc continu). LECTURE SEULE : on ouvre, on lit, on cherche ; on ne supprime, n'archive,
ne déplace et n'envoie jamais rien.

Ce qu'un humain ferait :
  - toucher chaque pièce jointe de l'écran Fichiers (tous types), la visionneuse du banc vérifie le fichier reçu
    (entier, bon type, bonne signature) ;
  - chercher un mot qu'il voit dans sa liste : la recherche doit le trouver ;
  - ouvrir des mails, les lire jusqu'en bas, revenir ;
  - passer d'une catégorie à l'autre.

Usage : python3 tools/tests/approfondi.py <dossier de sortie> [max pièces jointes] [--sans-preparer]
Utilisable aussi comme module (fonction tout()).
"""
import os
import re
import sys
import time

sys.path.insert(0, os.path.join(os.path.dirname(os.path.abspath(__file__)), "..", "banc"))
from banc import (  # noqa: E402
    adb, appuyer, attendre, capture, chercher, ecran, ecrire_resume, info, ko, menu_outil, noeuds, ouvrir_appli,
    plantages, preparer, retour, saisir, toucher, verifier,
)

FICHIER = re.compile(r"\.[A-Za-z0-9]{2,5}$")
# Ce qu'une ligne de fichier doit annoncer à l'appli qui l'ouvre : un .pdf envoyé sans type casse Drive.
TYPES = {".pdf": "pdf", ".jpg": "jpeg", ".jpeg": "jpeg", ".png": "png", ".docx": "officedocument",
         ".xlsx": "officedocument", ".zip": "zip"}
# Mots entiers sans accent : « adb input text » ne sait pas taper les accents.
MOT = re.compile(r"(?<![\wÀ-ÿ])[A-Za-z]{6,}(?![\wÀ-ÿ])")
COURANTS = {"bonjour", "madame", "monsieur", "message", "aujourd", "demain", "décembre", "novembre", "messages",
            "réception", "boîte", "courrier", "dossier", "ouvrir", "options", "rechercher", "chercher", "synced", "messages",
            "unifiée", "assistant", "rédiger"}
VIDE = ("Not synced", "No messages", "Aucun message", "Pull down to sync")


def _vu_par_visionneuse():
    return [l.split("BancVisionneuse", 1)[-1].strip(" :") for l in
            adb("logcat", "-d", "-s", "BancVisionneuse:I").splitlines() if "BancVisionneuse" in l]


def pieces_jointes(maximum=25):
    """Ouvre jusqu'à `maximum` pièces jointes, tous types, depuis l'écran Fichiers."""
    if not menu_outil("Fichiers", None):
        ko("Écran Fichiers", "bouton « Fichiers » introuvable dans le menu")
        return
    attendre("Tout", "Aucune pièce jointe", delai=120)
    time.sleep(3)
    vus, ouverts, echecs, extensions = set(), 0, 0, {}
    for _ in range(12):
        xml = capture("fichiers")
        nouvelles = [n for n in noeuds(xml)
                     if FICHIER.search((n.get("text") or "").strip()) and n.get("text") not in vus
                     and int(re.findall(r"\d+", n.get("bounds"))[1]) > 300]
        if not nouvelles:
            break
        for n in nouvelles:
            if ouverts >= maximum:
                break
            nom = n.get("text").strip()
            vus.add(n.get("text"))
            ext = FICHIER.search(nom).group(0).lower()
            extensions[ext] = extensions.get(ext, 0) + 1
            adb("logcat", "-c")
            toucher(n)
            time.sleep(2)
            appuyer("Visionneuse du banc", exact=False)
            appuyer("Toujours", "Always", "Une seule fois", "Just once", exact=False)
            time.sleep(8)
            ouverts += 1
            recu = _vu_par_visionneuse()
            dernier = recu[-1] if recu else ""
            bon = dernier.startswith("OK")
            attendu = TYPES.get(ext)
            if bon and attendu and "type=" in dernier and attendu not in dernier.split("type=", 1)[1].split()[0]:
                bon = False
                dernier = f"type annoncé faux pour un {ext} : {dernier}"
            if not bon:
                echecs += 1
                capture(f"fichier-echec-{echecs}")
            verifier(bon, f"Ouvrir la pièce jointe n° {ouverts} ({ext})", dernier or "aucun fichier reçu par la visionneuse")
            retour()
            time.sleep(2)
            if "Tout" not in ecran():
                menu_outil("Fichiers", None)
                time.sleep(4)
        if ouverts >= maximum:
            break
        adb("shell", "input", "swipe", "540", "1800", "540", "700", "500")
        time.sleep(2)
    info("Pièces jointes ouvertes", f"{ouverts} ({', '.join(f'{k} ×{v}' for k, v in sorted(extensions.items()))}), {echecs} échec(s)")
    retour()


def mots_de_la_liste(nombre=8):
    """Des mots peu courants que l'on voit dans la liste des mails (sujets, expéditeurs, aperçus)."""
    ouvrir_appli()
    time.sleep(3)
    mots = []
    for _ in range(3):
        xml = capture("liste-mots")
        if any(v in xml for v in VIDE):
            return []
        for n in noeuds(xml):
            t = (n.get("text") or "").strip()
            if len(t) < 12 or int(re.findall(r"\d+", n.get("bounds"))[1]) < 520:
                continue
            for m in sorted(MOT.findall(t), key=len, reverse=True):
                if m.lower() not in COURANTS and m.lower() not in (x.lower() for x in mots):
                    mots.append(m)
                    break
            if len(mots) >= nombre:
                return mots
        adb("shell", "input", "swipe", "540", "1700", "540", "900", "400")
        time.sleep(2)
    return mots


def recherche_coherente(nombre=8):
    """Un mot visible dans la liste doit être trouvé par la recherche (elle lit le texte complet des mails)."""
    mots = mots_de_la_liste(nombre)
    if not mots:
        info("Recherche de mots vus dans la liste", "aucun mot lisible dans la liste")
        return
    if not menu_outil("Chercher", None):
        ko("Recherche", "bouton « Chercher » introuvable dans le menu")
        return
    attendre("Par exemple", "mails gardés", delai=60)
    for i, mot in enumerate(mots, 1):
        saisir(mot, vider=True)
        time.sleep(4)
        textes = ecran()
        if "Je cherche" in textes:
            time.sleep(6)
            textes = ecran()
        trouve = re.search(r"(\d+) résultat", textes)
        capture(f"recherche-mot-{i}")
        verifier(bool(trouve) and "Aucun résultat" not in textes, f"Recherche d'un mot vu dans la liste (n° {i})",
                 f"{trouve.group(1)} résultat(s)" if trouve else "aucun résultat alors que le mot est affiché dans la liste")
    retour(2)


def lire_des_mails(nombre=10):
    """Ouvre des mails de la liste, les lit jusqu'en bas, revient."""
    ouvrir_appli()
    time.sleep(3)
    lus, vides = 0, 0
    deja = set()
    for _ in range(4):
        lignes = [n for n in noeuds(capture("liste-lecture"))
                  if len((n.get("text") or "").strip()) >= 12 and int(re.findall(r"\d+", n.get("bounds"))[1]) > 520
                  and n.get("text") not in deja]
        for n in lignes[:max(0, nombre - lus)]:
            deja.add(n.get("text"))
            toucher(n)
            time.sleep(4)
            for _ in range(3):
                adb("shell", "input", "swipe", "540", "1800", "540", "600", "300")
                time.sleep(1)
            xml = capture(f"mail-{lus + 1}")
            if chercher(xml, "Répondre", "Reply", "Répondre à tous", "Reply all", "Transférer", "Forward") is None:
                if "Ouvrir le menu" not in xml:
                    retour()
                    time.sleep(2)
                continue  # ce n'était pas un mail (bandeau, titre de jour…)
            if len([x for x in noeuds(xml) if (x.get("text") or "").strip()]) < 3 and "WebView" not in xml:
                vides += 1
            lus += 1
            retour()
            time.sleep(2)
            if "Ouvrir le menu" not in xml and "Open navigation drawer" not in ecran():
                ouvrir_appli()
        if lus >= nombre:
            break
        adb("shell", "input", "swipe", "540", "1700", "540", "700", "400")
        time.sleep(2)
    verifier(lus > 0 and vides == 0, "Lire des mails jusqu'en bas", f"{lus} mail(s) ouverts, {vides} écran(s) vide(s)")


def categories():
    """Passe par chaque pastille de catégorie visible en haut de la liste."""
    ouvrir_appli()
    time.sleep(2)
    xml = capture("pastilles")
    pastilles = [n for n in noeuds(xml) if (n.get("text") or "").strip() and n.get("clickable") == "true"
                 and 200 < int(re.findall(r"\d+", n.get("bounds"))[1]) < 520]
    faites = 0
    for n in pastilles[:10]:
        toucher(n)
        time.sleep(3)
        capture(f"categorie-{faites + 1}")
        faites += 1
    info("Catégories visitées", str(faites))


def _ouvrir_piece_du_mail(motif=".pdf"):
    """Dans un mail ouvert : touche la pièce jointe (puis le fichier dans la feuille « Fichiers joints »)."""
    n = None
    for _ in range(4):
        n = next((x for x in noeuds(ecran()) if (x.get("text") or "").lower().strip().endswith(motif)), None)
        if n is not None:
            break
        adb("shell", "input", "swipe", "540", "1800", "540", "800", "400")
        time.sleep(1)
    if n is None:
        return None
    nom = n.get("text").strip()
    adb("logcat", "-c")
    toucher(n)
    time.sleep(3)
    xml = ecran()
    if "Fichiers joints" in xml or "Enregistrer le fichier joint" in xml:
        dedans = [x for x in noeuds(xml) if nom[:20] in (x.get("text") or "")]
        if dedans:
            toucher(dedans[-1])
            time.sleep(3)
    appuyer("Visionneuse du banc", exact=False)
    appuyer("Toujours", "Always", "Une seule fois", "Just once", exact=False)
    for _ in range(18):  # gros PDF : téléchargé depuis le serveur avant l'ouverture
        vu = _vu_par_visionneuse()
        if vu:
            return vu[-1]
        time.sleep(5)
    return ""


def pdf_du_serveur(nombre=6):
    """Cherche « pdf » dans tous les dossiers (recherche sur le serveur), ouvre les mails trouvés et leur PDF."""
    if not menu_outil("Chercher", None):
        ko("PDF du serveur", "bouton « Chercher » introuvable")
        return
    attendre("Par exemple", "mails gardés", delai=60)
    saisir("pdf", vider=True)
    time.sleep(4)
    if not appuyer("dans tous les dossiers", exact=False):
        info("PDF du serveur", "pas de bouton « dans tous les dossiers » (les PDF sont déjà sur le téléphone)")
        retour(2)
        return
    time.sleep(20)
    capture("pdf-serveur-liste")
    ouverts = 0
    for i in range(nombre * 2):
        lignes = [x for x in noeuds(ecran()) if len((x.get("text") or "").strip()) > 12
                  and int(re.findall(r"\d+", x.get("bounds"))[1]) > 400]
        if i >= len(lignes) or ouverts >= nombre:
            break
        toucher(lignes[i])
        time.sleep(6)
        vu = _ouvrir_piece_du_mail(".pdf")
        if vu is not None:
            ouverts += 1
            capture(f"pdf-serveur-{ouverts}")
            verifier(vu.startswith("OK"), f"PDF du serveur n° {ouverts}", vu or "aucun fichier reçu après 90 s")
            retour()
        retour()
        time.sleep(3)
    info("PDF du serveur ouverts", str(ouverts))
    retour(2)


def tout(max_pieces=25):
    for nom, etape in (("Pièces jointes", lambda: pieces_jointes(max_pieces)), ("Recherche", recherche_coherente),
                       ("Lecture", lire_des_mails), ("Catégories", categories)):
        try:
            etape()
        except Exception as e:  # une étape cassée par le banc ne doit pas cacher les autres
            ko(nom, f"erreur du banc : {e!r}"[:300])
            ouvrir_appli()
    crashs = plantages()
    verifier(not crashs, "Aucun plantage pendant les tests approfondis", " | ".join(crashs)[:300] if crashs else "")


if __name__ == "__main__":
    preparer(sys.argv[1])
    tout(int(sys.argv[2]) if len(sys.argv) > 2 else 25)
    sys.exit(1 if ecrire_resume("Tests approfondis") else 0)
