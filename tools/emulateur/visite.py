#!/usr/bin/env python3
"""Visite de Mon Courrier sur un émulateur : compte démo (mails en dur), captures d'écran de chaque étape.

Usage : python3 tools/emulateur/visite.py <apk> <dossier de sortie>
"""
import os
import re
import subprocess
import sys
import time
import xml.etree.ElementTree as ET

PKG = "net.thunderbird.android.debug"
APK, OUT = sys.argv[1], sys.argv[2]
os.makedirs(OUT, exist_ok=True)
journal = open(os.path.join(OUT, "journal.txt"), "w", encoding="utf-8")
numero = 0


def log(texte):
    print(texte, flush=True)
    journal.write(texte + "\n")
    journal.flush()


def adb(*args, check=False, timeout=60):
    r = subprocess.run(["adb", *args], capture_output=True, timeout=timeout)
    if check and r.returncode:
        raise RuntimeError(r.stderr.decode(errors="replace"))
    return r.stdout.decode(errors="replace")


def capture(nom):
    global numero
    numero += 1
    base = os.path.join(OUT, f"{numero:02d}-{nom}")
    with open(base + ".png", "wb") as f:
        f.write(subprocess.run(["adb", "exec-out", "screencap", "-p"], capture_output=True, timeout=60).stdout)
    xml = ecran()
    with open(base + ".xml", "w", encoding="utf-8") as f:
        f.write(xml)
    log(f"[capture] {numero:02d}-{nom} | textes : {' / '.join(textes(xml))[:300]}")


def ecran():
    for _ in range(5):
        adb("shell", "uiautomator", "dump", "/sdcard/ui.xml", timeout=40)
        xml = adb("shell", "cat", "/sdcard/ui.xml")
        if xml.strip().startswith("<?xml"):
            if "responding" in xml or "ne répond pas" in xml:  # fenêtre « appli qui ne répond pas » du système
                n = chercher_brut(xml, "Wait", "Attendre")
                if n is not None:
                    log("[système] fenêtre « ne répond pas » fermée")
                    x, y = centre(n)
                    adb("shell", "input", "tap", str(x), str(y))
                    time.sleep(2)
                    continue
            return xml
        time.sleep(1)
    return "<hierarchy/>"


def noeuds(xml):
    try:
        return list(ET.fromstring(xml).iter("node"))
    except ET.ParseError:
        return []


def textes(xml):
    return [t for n in noeuds(xml) for t in (n.get("text") or n.get("content-desc") or "",) if t.strip()]


def centre(n):
    a, b, c, d = map(int, re.findall(r"\d+", n.get("bounds")))
    return (a + c) // 2, (b + d) // 2


def toucher(n):
    x, y = centre(n)
    adb("shell", "input", "tap", str(x), str(y))
    time.sleep(1.5)


def chercher_brut(xml, *libelles):
    for n in noeuds(xml):
        if (n.get("text") or "").strip() in libelles:
            return n
    return None


def chercher(xml, *libelles, exact=True):
    voulus = [l.lower() for l in libelles]
    for voulu in voulus:  # l'ordre des libellés compte
        for n in noeuds(xml):
            for t in (n.get("text") or "", n.get("content-desc") or ""):
                t = t.strip().lower()
                if t and (t == voulu if exact else voulu in t):
                    return n
    return None


def appuyer(*libelles, exact=True, nom=None):
    n = chercher(ecran(), *libelles, exact=exact)
    if n is None:
        log(f"[absent] {libelles}")
        return False
    log(f"[appui] {n.get('text') or n.get('content-desc')}")
    toucher(n)
    if nom:
        time.sleep(1.5)
        capture(nom)
    return True


def activite():
    sortie = adb("shell", "dumpsys", "activity", "activities")
    m = re.search(r"(?:mResumedActivity|topResumedActivity)[^\n]*?\s(\S+/\S+)", sortie)
    return m.group(1) if m else "?"


BOUTONS = ["Ajouter un compte de courriel", "Add email account", "Get started", "Commencer", "Démarrer", "Next", "Suivant", "Continue", "Continuer", "Allow", "Autoriser",
           "Finish", "Terminer", "Terminé", "Done", "OK", "Skip", "Passer", "Ignorer", "Plus tard", "Later"]


def configurer_compte():
    for etape in range(30):
        act = activite()
        xml = ecran()
        log(f"[étape {etape}] activité {act}")
        if ("MessageList" in act or "MessageHome" in act) and chercher(xml, "Get started", "Commencer") is None:
            return True
        capture(f"installation-{etape}")
        champs = [n for n in noeuds(xml) if n.get("class") == "android.widget.EditText"]
        vide = next((n for n in champs if not (n.get("text") or "").strip() or n.get("text") == n.get("hint")), None)
        if vide is not None and chercher(xml, *BOUTONS) is not None and etape < 25:
            mot_de_passe = vide.get("password") == "true"
            texte = "demo" if mot_de_passe else ("demo@example.com" if not champs.index(vide) else "Alexis")
            for _ in range(3):  # l'émulateur peut perdre la saisie s'il est lent : on vérifie
                toucher(vide)
                adb("shell", "input", "text", texte)
                time.sleep(1.5)
                if any(texte in (n.get("text") or "") for n in noeuds(ecran())):
                    break
                log("[saisie perdue] nouvel essai")
            adb("shell", "input", "keyevent", "111")  # ferme le clavier
            log(f"[saisie] {texte}")
            time.sleep(1)
            if not mot_de_passe and texte == "demo@example.com":
                continue
        n = chercher(ecran(), *BOUTONS)
        if n is None:
            log("[bloqué] aucun bouton connu, retour arrière")
            adb("shell", "input", "keyevent", "4")
            time.sleep(2)
            continue
        log(f"[appui] {n.get('text') or n.get('content-desc')}")
        toucher(n)
        time.sleep(2)
    return False


def main():
    adb("shell", "settings", "put", "global", "hide_error_dialogs", "1")
    time.sleep(45)  # laisse le système finir de démarrer (sinon « Pixel Launcher ne répond pas »)
    adb("install", "-r", "-g", APK, check=True, timeout=300)
    adb("shell", "cmd", "locale", "set-app-locales", PKG, "--locales", "fr-FR")
    adb("shell", "pm", "grant", PKG, "android.permission.POST_NOTIFICATIONS")
    adb("logcat", "-c")
    adb("shell", "monkey", "-p", PKG, "-c", "android.intent.category.LAUNCHER", "1")
    time.sleep(8)
    ok = configurer_compte()
    log(f"[compte] {'configuré' if ok else 'ÉCHEC'}")
    time.sleep(10)  # synchronisation du compte démo
    capture("liste-clair")
    for puce in ["Non lus", "Colis", "Banque et factures", "Réseaux sociaux", "Promos", "Personnes", "Règles"]:
        trouve = False
        for _ in range(4):
            n = chercher(ecran(), puce, exact=False)
            if n is not None:
                break
            adb("shell", "input", "swipe", "900", "370", "300", "370", "300")  # fait défiler les pastilles
            time.sleep(1)
        if n is not None:
            log(f"[appui] {n.get('text')}")
            toucher(n)
            time.sleep(1.5)
            capture(f"puce-{puce.replace(' ', '-').lower()}")
            trouve = True
        else:
            log(f"[absent] puce {puce}")
        if trouve and puce == "Règles":
            adb("shell", "input", "keyevent", "4")
            time.sleep(1.5)
    for _ in range(4):
        adb("shell", "input", "swipe", "200", "370", "1000", "370", "300")
    time.sleep(1)
    appuyer("Tout", exact=False)
    time.sleep(1)
    adb("shell", "input", "swipe", "540", "1800", "540", "700", "400")
    time.sleep(1)
    capture("liste-defilee")
    adb("shell", "input", "swipe", "540", "700", "540", "1900", "400")
    time.sleep(1)
    if appuyer("Repas de Noël", exact=False, nom="lecture-mail"):
        appuyer("More options", "Plus d'options", nom="lecture-menu")
        adb("shell", "input", "keyevent", "4")
        time.sleep(1)
        adb("shell", "input", "keyevent", "4")
        time.sleep(2)
    appuyer("Revenir en haut de la page", "Open navigation drawer", "Ouvrir le menu",
            exact=False, nom="menu")
    adb("shell", "input", "swipe", "300", "1800", "300", "800", "400")
    time.sleep(1)
    capture("menu-defile")
    if appuyer("ménage", exact=False, nom="menage"):
        time.sleep(4)
        capture("menage-analyse")
        adb("shell", "input", "swipe", "540", "1800", "540", "600", "400")
        time.sleep(1)
        capture("menage-bas")
        adb("shell", "input", "swipe", "540", "1800", "540", "600", "400")
        time.sleep(1)
        capture("menage-bas-2")
        adb("shell", "input", "keyevent", "4")
        time.sleep(2)
    adb("shell", "monkey", "-p", PKG, "-c", "android.intent.category.LAUNCHER", "1")
    time.sleep(3)
    adb("shell", "cmd", "uimode", "night", "yes")
    time.sleep(4)
    capture("liste-sombre")
    appuyer("Revenir en haut de la page", "Open navigation drawer", exact=False, nom="menu-sombre")
    adb("shell", "input", "keyevent", "4")
    time.sleep(1)
    if appuyer("Photos de la randonnée", exact=False, nom="lecture-sombre"):
        adb("shell", "input", "keyevent", "4")
    with open(os.path.join(OUT, "plantages.txt"), "w", encoding="utf-8") as f:
        f.write(adb("logcat", "-d", "-b", "crash"))
        f.write(adb("logcat", "-d", "AndroidRuntime:E", "*:S"))
    log("[fin]")


if __name__ == "__main__":
    try:
        main()
    except Exception as e:  # on garde les captures déjà prises
        log(f"[erreur] {e!r}")
        try:
            capture("erreur")
        except Exception:
            pass
