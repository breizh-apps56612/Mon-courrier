#!/usr/bin/env python3
"""Visite de Mon Courrier sur un émulateur : compte démo (mails en dur), captures d'écran de chaque étape.

Usage : python3 tools/emulateur/visite.py <apk> <dossier de sortie> [modèle .litertlm]
"""
import os
import re
import subprocess
import sys
import time
import xml.etree.ElementTree as ET

PKG = "net.thunderbird.android.debug"
APK, OUT = sys.argv[1], sys.argv[2]
MODELE = sys.argv[3] if len(sys.argv) > 3 else None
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


def attendre(*libelles, delai=300, absent=None):
    """Attend qu'un des libellés apparaisse (ou que « absent » disparaisse). Renvoie True si c'est arrivé."""
    debut = time.time()
    while time.time() - debut < delai:
        xml = ecran()
        if absent is not None:
            if chercher(xml, absent, exact=False) is None:
                return True
        elif chercher(xml, *libelles, exact=False) is not None:
            return True
        time.sleep(5)
    log(f"[délai dépassé] {libelles or absent} après {delai} s")
    return False


def pastille(libelle):
    """Fait défiler la rangée de pastilles jusqu'à trouver celle-ci, et la touche."""
    for sens in range(2):
        for _ in range(5):
            n = chercher(ecran(), libelle, exact=False)
            if n is not None:
                log(f"[appui] {n.get('text')}")
                toucher(n)
                return True
            if sens == 0:
                adb("shell", "input", "swipe", "900", "370", "300", "370", "300")
            else:
                adb("shell", "input", "swipe", "300", "370", "900", "370", "300")
            time.sleep(1)
    log(f"[absent] pastille {libelle}")
    return False


def sous_filtres():
    log("[test] sous-filtres et sous-sous-filtres")
    for categorie, sous in [("Personnes", ["Nouveaux messages", "Conversations"]),
                            ("Banque et factures", ["Paiements", "Factures", "Impôts"])]:
        if not pastille(categorie):
            continue
        time.sleep(1.5)
        capture(f"sous-filtres-{categorie.split()[0].lower()}")
        n = chercher(ecran(), *sous, exact=False)
        if n is not None and "Tout" not in (n.get("text") or ""):
            toucher(n)
            time.sleep(1.5)
            capture(f"sous-filtre-{categorie.split()[0].lower()}")
            # Troisième rangée : ce qu'il y a dans le sous-filtre (expéditeurs).
            xml = ecran()
            lignes = sorted({int(re.search(r"\[\d+,(\d+)\]", x.get("bounds", "[0,0]")).group(1))
                             for x in noeuds(xml) if (x.get("text") or "").startswith("Tout «")})
            log(f"[sous-sous] rangées « Tout » : {len(lignes)} ; textes : " +
                ", ".join(t for t in textes(xml) if t and t[-1:].isdigit())[:400])
            detail = next((x for x in noeuds(xml)
                           if (x.get("text") or "")[-1:].isdigit() and len(lignes) >= 2
                           and int(re.search(r"\[\d+,(\d+)\]", x.get("bounds")).group(1)) == lignes[-1]
                           and not (x.get("text") or "").startswith("Tout")), None)
            if detail is not None:
                toucher(detail)
                time.sleep(1.5)
                capture(f"sous-sous-filtre-{categorie.split()[0].lower()}")
        pastille(categorie)  # désélectionne
    for libelle in ["Suivis", "Pièces jointes"]:
        if pastille(libelle):
            capture(f"puce-{libelle.split()[0].lower()}")
            pastille(libelle)
    for _ in range(4):
        adb("shell", "input", "swipe", "200", "370", "1000", "370", "300")
    appuyer("Tout", exact=False)


def ia():
    log("[test] IA locale")
    if not pastille("✨ IA"):
        return
    capture("ia-dialogue")
    if appuyer("Télécharger"):
        time.sleep(15)
        capture("ia-telechargement")
        dossier = f"/sdcard/Android/data/{PKG}/files"
        debut = time.time()

        def taille_part():
            m = re.search(r"\s(\d+)\s+\S+\s+\S+\s+\S*\.part", adb("shell", "ls", "-l", dossier))
            return int(m.group(1)) if m else 0

        # Coupure en plein téléchargement : l'appli est tuée vers 30 %, puis rouverte. Il doit reprendre, pas repartir de zéro.
        while time.time() - debut < 900 and taille_part() < 750_000_000:
            time.sleep(5)
        capture("ia-telechargement-30")
        avant = taille_part()
        adb("shell", "am", "force-stop", PKG)
        time.sleep(5)
        apres_arret = taille_part()
        adb("shell", "monkey", "-p", PKG, "-c", "android.intent.category.LAUNCHER", "1")
        time.sleep(20)
        reprise = taille_part()
        log(f"[ia] coupure : {avant} octets avant l'arrêt, {apres_arret} après, {reprise} 20 s après la réouverture")
        log("[ia] " + adb("logcat", "-d", "-s", "MonCourrierIA:*").strip()[-600:])
        if pastille("✨ IA"):
            capture("ia-reprise")
            adb("shell", "input", "keyevent", "4")
        while time.time() - debut < 1500:
            taille = adb("shell", "ls", "-l", dossier)
            if "2481831936" in taille and ".part" not in taille:
                break
            time.sleep(15)
        log(f"[ia] téléchargement : {int(time.time() - debut)} s | {adb('shell', 'ls', '-l', dossier).strip()}")
        capture("ia-telechargement-fin")
        adb("shell", "input", "keyevent", "4")
        time.sleep(2)
        adb("shell", "monkey", "-p", PKG, "-c", "android.intent.category.LAUNCHER", "1")
        time.sleep(5)
    else:
        adb("shell", "input", "keyevent", "4")
    capture("ia-activee")
    debut = time.time()
    # Pendant le tri, l'écran « IA en direct » montre le lot en cours et la réponse mot à mot.
    direct = pastille("👁 IA en direct")
    n = 0
    while time.time() - debut < 900:
        lots = adb("logcat", "-d", "-s", "MonCourrierIA:I")
        if direct and n < 6:
            n += 1
            capture(f"ia-direct-{n}")
        if "réponses" in lots:
            break
        time.sleep(10)
    if direct:
        time.sleep(2)
        capture("ia-direct-fin")
        adb("shell", "input", "swipe", "540", "1800", "540", "500", "300")
        capture("ia-direct-graphique")
        adb("shell", "input", "keyevent", "4")
        time.sleep(2)
    log("[ia] " + adb("logcat", "-d", "-s", "MonCourrierIA:I").strip()[-800:])
    capture("liste-apres-tri-ia")
    if pastille("✨ IA"):
        capture("ia-etat")
        adb("shell", "input", "keyevent", "4")
        time.sleep(1)
    log(f"[ia] attente du tri : {int(time.time() - debut)} s")

    if not pastille("💬 Assistant"):
        return
    time.sleep(2)
    capture("assistant")
    if appuyer("Propose-moi des filtres", exact=False):
        debut = time.time()
        time.sleep(2)
        capture("assistant-filtres-immediats")
        attendre(absent="J'écris ma réponse", delai=600)
        log(f"[assistant] réponse en {int(time.time() - debut)} s")
        capture("assistant-filtres")
        adb("shell", "input", "swipe", "540", "1500", "540", "700", "300")
        capture("assistant-filtres-bas")
        if appuyer("Ajouter le filtre", nom="assistant-filtre-ajoute"):
            appuyer("Annuler", nom="assistant-filtre-annule")
    champ = next((n for n in noeuds(ecran()) if n.get("class") == "android.widget.EditText"), None)
    if champ is not None:
        toucher(champ)
        adb("shell", "input", "text", "Supprime%sles%spromos")
        adb("shell", "input", "keyevent", "111")
        time.sleep(1)
        if appuyer("Envoyer"):
            debut = time.time()
            attendre(absent="J'écris ma réponse", delai=600)
            log(f"[assistant] réponse en {int(time.time() - debut)} s")
            capture("assistant-suppression")
            appuyer("Supprimer", nom="assistant-supprime")
    # Historique : nouvelle conversation, puis on rouvre l'ancienne.
    if appuyer("＋ Nouvelle", nom="assistant-nouvelle"):
        if appuyer("🕘 Historique", nom="assistant-historique"):
            appuyer("Propose-moi des filtres", exact=False, nom="assistant-historique-rouverte")
    if appuyer("📜 Journal", nom="assistant-journal"):
        adb("shell", "input", "keyevent", "4")
        time.sleep(1)
    # Les pastilles du haut défilent : on pousse la rangée vers la gauche pour voir Rappels et Désabonnement.
    adb("shell", "input", "swipe", "900", "360", "100", "360", "400")
    time.sleep(1)
    if appuyer("⏰ Rappels", nom="assistant-rappels"):
        adb("shell", "input", "keyevent", "4")
        time.sleep(1)
    if appuyer("📭 Désabonnement", nom="assistant-desabonnement"):
        adb("shell", "input", "keyevent", "4")
        time.sleep(1)
    if appuyer("＋ Nouvelle") and appuyer("☀️ Résumé du jour", exact=False):
        debut = time.time()
        time.sleep(15)
        capture("resume-jour-en-cours")
        attendre(absent="J'écris ma réponse", delai=600)
        log(f"[resume-jour] {int(time.time() - debut)} s")
        capture("resume-jour")
    adb("shell", "input", "keyevent", "4")
    time.sleep(3)
    capture("liste-apres-assistant")
    if pastille("À supprimer"):
        capture("corbeille-attente")
        # Vider à la main : une confirmation est demandée, on annule.
        if appuyer("Supprimer…", nom="corbeille-confirmation"):
            appuyer("Annuler")
            time.sleep(1)
            pastille("À supprimer")
        appuyer("Tout restaurer", nom="corbeille-restauree")
        time.sleep(2)
    # Bouton flottant en bas à gauche : il ouvre l'assistant. L'autotest tourne sur la boîte complète (corbeille restaurée).
    ouvert = False
    for essai in range(4):
        n = chercher(ecran(), "✨ Assistant", "Ouvrir l'assistant IA")
        if n is not None:
            log(f"[appui] bouton flottant (essai {essai + 1})")
            toucher(n)
            time.sleep(3)
            capture("bouton-assistant")
            ouvert = "AssistantActivity" in activite()
            if ouvert:
                break
        time.sleep(3)
    if not ouvert:
        log("[bouton] le bouton flottant n'a pas ouvert l'assistant, ouverture directe pour l'autotest")
        adb("shell", "am", "start", "-n", f"{PKG}/com.fsck.k9.ui.messagelist.AssistantActivity")
        time.sleep(4)
    if True:
        appuyer("＋ Nouvelle")
        autotest()
        adb("shell", "input", "keyevent", "4")
        time.sleep(2)


def autotest():
    """20 questions variées, mal écrites ou pièges, vérifiées automatiquement par l'appli."""
    champ = next((n for n in noeuds(ecran()) if n.get("class") == "android.widget.EditText"), None)
    if champ is None:
        log("[autotest] champ de saisie absent")
        return
    toucher(champ)
    adb("shell", "input", "text", "\\#autotest")
    adb("shell", "input", "keyevent", "111")
    time.sleep(1)
    if not appuyer("Envoyer"):
        return
    fichier = f"/sdcard/Android/data/{PKG}/files/autotest.txt"
    debut = time.time()
    contenu = ""
    while time.time() - debut < 3000:
        contenu = adb("shell", "cat", fichier)
        if "Autotest terminé" in contenu:
            break
        time.sleep(30)
    log(f"[autotest] {int(time.time() - debut)} s")
    with open(os.path.join(OUT, "autotest.txt"), "w", encoding="utf-8") as f:
        f.write(contenu)
    for ligne in contenu.splitlines():
        if ligne.startswith("[") or ligne.startswith("Résultat"):
            log("[autotest] " + ligne)
    capture("autotest")


def main():
    adb("shell", "settings", "put", "global", "hide_error_dialogs", "1")
    time.sleep(45)  # laisse le système finir de démarrer (sinon « Pixel Launcher ne répond pas »)
    adb("install", "-r", "-g", APK, check=True, timeout=300)
    adb("shell", "cmd", "locale", "set-app-locales", PKG, "--locales", "fr-FR")
    adb("shell", "pm", "grant", PKG, "android.permission.POST_NOTIFICATIONS")
    # Ce banc teste la liste classique (pastilles) : on choisit le thème « Classique » avant le premier lancement.
    prefs = '<?xml version="1.0" encoding="utf-8" standalone="yes" ?><map><string name="look">classique</string></map>'
    local = os.path.join(OUT, "look-prefs.xml")
    with open(local, "w", encoding="utf-8") as f:
        f.write(prefs)
    adb("push", local, "/data/local/tmp/mon_courrier.xml")
    adb("shell", "chmod", "644", "/data/local/tmp/mon_courrier.xml")
    adb("shell", f"run-as {PKG} mkdir -p shared_prefs")
    adb("shell", f"run-as {PKG} cp /data/local/tmp/mon_courrier.xml shared_prefs/mon_courrier.xml")
    log("[look] " + adb("shell", f"run-as {PKG} cat shared_prefs/mon_courrier.xml")[:200])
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
    try:
        sous_filtres()
    except Exception as e:
        log(f"[erreur sous-filtres] {e!r}")
    try:
        ia()
    except Exception as e:
        log(f"[erreur ia] {e!r}")
    with open(os.path.join(OUT, "ia-journal.txt"), "w", encoding="utf-8") as f:
        f.write(adb("logcat", "-d", "-s", "MonCourrierIA:I", "litert:W", "native:W", "AndroidRuntime:E"))
    adb("shell", "monkey", "-p", PKG, "-c", "android.intent.category.LAUNCHER", "1")
    time.sleep(3)
    adb("shell", "input", "swipe", "540", "1800", "540", "700", "400")
    time.sleep(1)
    capture("liste-defilee")
    adb("shell", "input", "swipe", "540", "700", "540", "1900", "400")
    time.sleep(1)
    # « Qui est-ce ? » : une entreprise (recherche web du seul nom de domaine), puis une personne (aucune recherche).
    for sujet, nom in [("Reçu de votre paiement", "qui-paypal"), ("Repas de Noël", "qui-maman")]:
        if appuyer(sujet, exact=False):
            time.sleep(2)
            appuyer("More options", "Plus d'options")
            if appuyer("🔎 Qui est-ce ?", exact=False):
                debut = time.time()
                time.sleep(3)
                capture(f"{nom}-debut")
                attendre("Sources", "rien trouvé", "adresse personnelle", "Trouvé sur le web", delai=400)
                log(f"[qui] {nom} : {int(time.time() - debut)} s | " + " ".join(textes(ecran()))[:600])
                capture(nom)
                appuyer("Fermer")
                time.sleep(1)
            adb("shell", "input", "keyevent", "4")
            time.sleep(2)
    if appuyer("Repas de Noël", exact=False, nom="lecture-mail"):
        appuyer("More options", "Plus d'options", nom="lecture-menu")
        if appuyer("✨ Résumer avec l'IA", exact=False):
            debut = time.time()
            capture("resume-mail-debut")
            attendre("écrit sur ton téléphone", "pas réussi", delai=600)
            log(f"[resume] {int(time.time() - debut)} s")
            capture("resume-mail")
            appuyer("Fermer")
            time.sleep(1)
            appuyer("More options", "Plus d'options")
            if appuyer("✨ Répondre avec l'IA", exact=False, nom="reponse-idees"):
                if appuyer("Remercier"):
                    debut = time.time()
                    time.sleep(10)
                    capture("reponse-en-cours")
                    attendre(absent="▌", delai=600)
                    time.sleep(2)
                    log(f"[reponse] {int(time.time() - debut)} s")
                    capture("reponse-brouillon")
                    if appuyer("Ouvrir dans la réponse", nom="reponse-editeur"):
                        time.sleep(2)
                        capture("reponse-editeur-2")
                        adb("shell", "input", "keyevent", "4")
                        time.sleep(1)
                        adb("shell", "input", "keyevent", "4")
                        time.sleep(1)
                        capture("reponse-apres-retour")
        else:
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
    appuyer("Ouvrir le menu", "Revenir en haut de la page", exact=False, nom="menu-sombre")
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
