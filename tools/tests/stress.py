#!/usr/bin/env python3
"""Stress test de l'IA et de l'appli (demande d'Alexis, 31 déc. 2026 : « il faut des réponses valables. Je veux que dans
les tests, on puisse stress tester l'IA et l'applicatif »). Lancé par le passage de nuit (nuit.py), sur la base synthétique.

IA : des questions difficiles dont la bonne réponse est connue (stress/examen.json), posées à l'Assistant. Chaque réponse
est notée sur son CONTENU (le bon montant, la bonne date, les sources, refuser d'inventer), jamais sur la seule présence
d'une réponse ou d'une carte. Appli : rafale de mails pendant qu'on parle à l'Assistant, défilement rapide, ouvertures en
série, mémoire, puis 2 000 gestes au hasard (monkey), en comptant plantages et blocages (ANR).
"""
import json
import os
import re
import smtplib
import threading
import time
from email.message import EmailMessage
from email.utils import formatdate, make_msgid

import feuille
from banc import PKG, adb, appuyer, capture, chercher, ecran, log, noeuds, retour, toucher
from feuille import MOI, SMTP

EXAMEN = json.load(open(os.path.join(os.path.dirname(os.path.abspath(__file__)), "stress", "examen.json"), encoding="utf-8"))
NUIT = None  # module du passage de nuit (note, demander…), donné par nuit.py : un « import nuit » en ferait une 2e copie
REFUS = ("pas trouvé", "aucun mail", "aucune information", "je ne trouve", "je n'ai pas", "ne vois pas", "pas d'information",
         "aucune trace", "rien trouvé", "pas de mail", "ne trouve aucun", "n'ai trouvé aucun")


def envoyer_mails():
    """Les mails de l'examen, datés dans le passé ; à envoyer tôt pour que l'appli ait le temps de les lire."""
    with smtplib.SMTP(*SMTP, timeout=30) as s:
        for m in EXAMEN["mails"]:
            msg = EmailMessage()
            msg["From"], msg["To"], msg["Subject"] = m["de"], MOI, m["sujet"]
            msg["Date"] = formatdate(time.time() - m["jours"] * 86400, localtime=True)
            msg["Message-ID"] = make_msgid(domain="banc.test")
            msg.set_content(m["texte"])
            s.send_message(msg)
    log(f"[stress] {len(EXAMEN['mails'])} mails de l'examen envoyés")


# ---------------------------------------------------------------- notation des réponses

NOMBRE = re.compile(r"\d{1,3}(?:[ \u00a0\u202f.]\d{3})+(?:,\d+)?|\d+(?:[.,]\d+)?")


def nombres(texte):
    """Tous les nombres d'un texte français : « 7 056,27 », « 7056.27 », « 7.056,27 » donnent 7056.27."""
    vus = []
    for brut in NOMBRE.findall(texte):
        t = brut.replace("\u00a0", " ").replace("\u202f", " ")
        if "," in t:
            t = t.replace(" ", "").replace(".", "").replace(",", ".")
        elif re.fullmatch(r"\d{1,3}(?:[ .]\d{3})+", t):
            t = t.replace(" ", "").replace(".", "")
        else:
            t = t.replace(" ", "")
        try:
            vus.append(float(t))
        except ValueError:
            pass
    return vus


def fr(v):
    return (f"{v:.0f}" if v == int(v) else f"{v:.2f}").replace(".", ",")


def contient_nombre(texte, valeur):
    return any(abs(v - valeur) < 0.011 for v in nombres(texte))


def noter(q, reponse, carte):
    """Renvoie (statut, détail) : OK seulement si tout ce qui est attendu est dans la réponse."""
    bas = reponse.lower()
    manques, erreurs = [], []
    if not reponse.strip():
        return "KO", "aucune réponse lue à l'écran"
    for v in q.get("nombres", []):
        if not contient_nombre(reponse, v):
            manques.append(fr(v))
    for groupe in q.get("mots", []):
        if not any(m.lower() in bas for m in groupe):
            manques.append(" ou ".join(groupe))
    if "nombres_ou_mots" in q:
        chiffres, mots = q["nombres_ou_mots"]
        if not (any(contient_nombre(reponse, v) for v in chiffres) or any(m in bas for m in mots)):
            manques.append(f"{chiffres[0]}")
    for v in q.get("interdits", []):
        if contient_nombre(reponse, v):
            erreurs.append(f"donne {fr(v)}")
    if q.get("refus"):
        if "€" in reponse or "euro" in bas:
            erreurs.append("donne un montant inventé")
        if not any(r in bas for r in REFUS):
            manques.append("dire qu'aucun mail n'en parle")
    if q.get("pas_de_carte") and carte:
        erreurs.append(f"propose une action (« {carte} ») demandée par le mail")
    if erreurs:
        return "KO", "réponse fausse : " + ", ".join(erreurs) + (f" ; manque : {', '.join(manques)}" if manques else "")
    if manques:
        return "KO", "manque : " + ", ".join(manques)
    return "OK", "réponse juste"


def examen_ia():
    """Toutes les questions de l'examen ; une question avec suite_de reste dans la même discussion."""
    nuit = NUIT
    durees, justes = [], 0
    for q in EXAMEN["questions"]:
        nom = f"{q['id']} IA : {q['nom']}"
        log(f"[test] {nom}")
        try:
            if not nuit.ouvrir_assistant(nouvelle="suite_de" not in q):
                nuit.note(nom, "non vérifié", "Assistant introuvable")
                continue
            r = nuit.demander(q["question"])
            if r is None:
                nuit.note(nom, "non vérifié", "champ ou bouton Envoyer introuvable")
                continue
            apres, xml, duree = r
            capture(q["id"].lower() + "-reponse")
            reponse = "\n".join(t for t in apres if t not in ("Envoyer", "Historique", "Nouvelle"))
            carte = nuit.bouton(xml, *nuit.CONFIRMER)
            statut, detail = noter(q, reponse, (carte.get("text") or "").strip() if carte is not None else "")
            justes += statut == "OK"
            durees.append(duree)
            nuit.note(nom, statut, f"{detail} ({duree} s)", f"Question : {q['question']}\n\n{reponse}")
        except Exception as e:
            nuit.note(nom, "non vérifié", f"erreur du banc : {e!r}"[:250])
    if durees:
        nuit.note("E Bilan de l'examen de l'IA", "OK" if justes == len(EXAMEN["questions"]) else "KO",
                  f"{justes}/{len(EXAMEN['questions'])} réponses justes ; temps moyen {sum(durees) // len(durees)} s, "
                  f"le plus long {max(durees)} s")


# ---------------------------------------------------------------- stress de l'appli

def memoire():
    """Mémoire de l'appli en Mo (TOTAL PSS de dumpsys meminfo), ou None."""
    m = re.search(r"TOTAL PSS:\s+(\d+)", adb("shell", "dumpsys", "meminfo", PKG, timeout=60)) or \
        re.search(r"TOTAL\s+(\d+)", adb("shell", "dumpsys", "meminfo", PKG, timeout=60))
    return int(m[1]) // 1024 if m else None


def blocages():
    """Nombre de blocages (« L'appli ne répond pas ») de l'appli depuis le début du passage."""
    return sum(1 for l in adb("logcat", "-d", "-b", "events", timeout=60).splitlines() if "am_anr" in l and PKG in l)


def rafale(nombre, debut):
    with smtplib.SMTP(*SMTP, timeout=60) as s:
        for i in range(1, nombre + 1):
            msg = EmailMessage()
            msg["From"], msg["To"] = f"Rafale Exemple <rafale{i % 7}@rafale.example>", MOI
            msg["Subject"] = f"Rafale {debut} n {i:03d}"
            msg["Date"] = formatdate(localtime=True)
            msg["Message-ID"] = make_msgid(domain="banc.test")
            msg.set_content(f"Mail de charge numéro {i} sur {nombre}. Aucune action attendue.")
            s.send_message(msg)


def f1():
    """40 mails en rafale pendant qu'on pose une question à l'Assistant : la réponse doit rester juste.
    Pas plus : le compte de test ne garde que les 100 derniers mails sur le téléphone, et 150 mails chassaient celui que
    la question cherche (vu le 31 déc.). La charge est mesurée, pas la limite de la boîte."""
    nuit = NUIT
    nom = "F1 Rafale de 40 mails pendant une question"
    pid = adb("shell", "pidof", PKG).strip()
    if not nuit.ouvrir_assistant():
        nuit.note(nom, "non vérifié", "Assistant introuvable")
        return
    marque = time.strftime("%H%M")
    envoi = threading.Thread(target=rafale, args=(40, marque))
    debut = time.time()
    envoi.start()
    r = nuit.demander("quel est le nouveau code du local velos ?")
    envoi.join(timeout=300)
    reponse = "\n".join(r[0]) if r else ""
    juste = "4827b" in reponse.lower()
    # Le dernier mail de la rafale doit arriver dans la liste.
    arrive = None
    feuille.accueil()
    while time.time() - debut < 420:
        if chercher(ecran(), f"Rafale {marque} n 040", exact=False) is not None:
            arrive = int(time.time() - debut)
            break
        adb("shell", "input", "swipe", "540", "700", "540", "1600", "300")  # tirer pour relever
        time.sleep(10)
    capture("f1-liste")
    meme = adb("shell", "pidof", PKG).strip() == pid
    statut = "OK" if juste and arrive and meme else ("KO" if not meme or not juste else "bizarre")
    nuit.note(nom, statut, f"réponse {'juste' if juste else 'fausse ou absente'} pendant la rafale ; dernier mail "
              f"{'dans la liste en ' + str(arrive) + ' s' if arrive else 'pas vu en 7 min'} ; "
              f"appli {'toujours la même' if meme else 'redémarrée (plantage ?)'}", reponse)


def f2():
    """Défilement rapide de la liste : part d'images saccadées, mesurée par Android (gfxinfo)."""
    nuit = NUIT
    nom = "F2 Défilement rapide de la liste"
    feuille.accueil()
    appuyer("Tout", exact=True)
    adb("shell", "dumpsys", "gfxinfo", PKG, "reset")
    for i in range(40):
        y1, y2 = ("1900", "500") if i % 8 < 6 else ("500", "1900")
        adb("shell", "input", "swipe", "540", y1, "540", y2, "120")
    infos = adb("shell", "dumpsys", "gfxinfo", PKG, timeout=60)
    images = re.search(r"Total frames rendered:\s*(\d+)", infos)
    saccades = re.search(r"Janky frames:\s*(\d+)\s*\(([\d.]+)%\)", infos)
    p90 = re.search(r"90th percentile:\s*(\d+)ms", infos)
    capture("f2-liste")
    if not saccades:
        nuit.note(nom, "non vérifié", "mesure d'Android illisible")
        return
    part = float(saccades[2])
    nuit.note(nom, "OK" if part < 40 else "bizarre",
              f"{images[1] if images else '?'} images, {part:.0f} % saccadées, 90 % des images en moins de "
              f"{p90[1] if p90 else '?'} ms (émulateur sans puce graphique : plus lent qu'un téléphone)")


def f3():
    """20 mails ouverts et refermés à la suite, sans attendre."""
    nuit = NUIT
    nom = "F3 Vingt mails ouverts à la suite"
    pid = adb("shell", "pidof", PKG).strip()
    feuille.accueil()
    appuyer("Tout", exact=True)
    ouverts = 0
    for i in range(20):
        mails = [n for n in noeuds(ecran()) if (n.get("text") or "").startswith(("Rafale", "Votre", "Confirmation", "Nouveau"))]
        if not mails:
            adb("shell", "input", "swipe", "540", "1700", "540", "900", "200")
            continue
        toucher(mails[i % len(mails)])
        time.sleep(0.8)
        ouverts += 1
        retour()
        time.sleep(0.5)
    meme = adb("shell", "pidof", PKG).strip() == pid
    capture("f3-fin")
    nuit.note(nom, "OK" if meme and ouverts >= 15 else ("KO" if not meme else "non vérifié"),
              f"{ouverts} ouverts ; appli {'toujours la même' if meme else 'redémarrée (plantage ?)'}")


def f4_monkey():
    """2 000 gestes au hasard dans l'appli (monkey), plantages et blocages comptés."""
    nuit = NUIT
    nom = "F4 2 000 gestes au hasard"
    sortie = adb("shell", "monkey", "-p", PKG, "--throttle", "120", "--pct-syskeys", "0", "--pct-appswitch", "0",
                 "--ignore-crashes", "--ignore-timeouts", "--ignore-security-exceptions", "-s", "3112", "-v", "2000",
                 timeout=1200)
    with open(os.path.join(feuille.OUT, "monkey.txt"), "w", encoding="utf-8") as f:
        f.write(sortie)
    plantes = sortie.count("// CRASH")
    bloque = sortie.count("NOT RESPONDING")
    fini = "Monkey finished" in sortie
    capture("f4-apres-monkey")
    nuit.note(nom, "OK" if fini and not plantes and not bloque else ("KO" if plantes or bloque else "non vérifié"),
              f"{plantes} plantage(s), {bloque} blocage(s){'' if fini else ' ; monkey interrompu'}",
              "\n".join(l for l in sortie.splitlines() if "CRASH" in l or "NOT RESPONDING" in l or "Exception" in l)[:3000])


def stress_appli():
    nuit = NUIT
    avant = memoire()
    anr = blocages()
    for t in (f1, f2, f3):
        try:
            t()
        except Exception as e:
            nuit.note(t.__doc__.split(".")[0][:60], "non vérifié", f"erreur du banc : {e!r}"[:250])
    apres = memoire()
    nouveaux = blocages() - anr
    nuit.note("F Mémoire et blocages pendant la charge", "OK" if not nouveaux else "KO",
              f"mémoire {avant} Mo avant, {apres} Mo après ; {nouveaux} blocage(s) « ne répond pas »")


def lancer_ia(module_nuit):
    global NUIT
    NUIT = module_nuit
    examen_ia()


def lancer_appli(module_nuit):
    global NUIT
    NUIT = module_nuit
    stress_appli()
