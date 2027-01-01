"""Outils communs du banc de test (émulateur Android piloté par adb + uiautomator), pour n'importe quelle appli.

Le paquet de l'appli testée vient de la variable d'environnement BANC_PAQUET (Mon Courrier par défaut).

Chaque vérification écrit une ligne « OK  », « ECHEC » ou « INFO » dans le journal et dans resume.md.
Repris de tools/emulateur/visite.py (branche emulateur), avec un délai sur chaque commande adb.
"""
import os
import re
import shlex
import subprocess
import time
import xml.etree.ElementTree as ET

PKG = os.environ.get("BANC_PAQUET", "net.thunderbird.android.debug")
DOSSIER_APPLI = f"/sdcard/Android/data/{PKG}/files"

OUT = "captures"
_journal = None
_numero = 0
lignes = []  # (statut, nom, détail)


def preparer(dossier):
    global OUT, _journal
    OUT = dossier
    os.makedirs(OUT, exist_ok=True)
    _journal = open(os.path.join(OUT, "journal.txt"), "w", encoding="utf-8")


def log(texte):
    print(texte, flush=True)
    if _journal:
        _journal.write(texte + "\n")
        _journal.flush()


def _ligne(statut, nom, detail=""):
    lignes.append((statut, nom, detail))
    log(f"[banc] {statut} {nom}{' : ' + detail if detail else ''}")


def ok(nom, detail=""):
    _ligne("OK  ", nom, detail)


def ko(nom, detail=""):
    _ligne("ECHEC", nom, detail)


def info(nom, detail=""):
    _ligne("INFO", nom, detail)


def verifier(condition, nom, detail=""):
    (ok if condition else ko)(nom, detail)
    return condition


def ecrire_resume(titre):
    echecs = sum(1 for s, _, _ in lignes if s == "ECHEC")
    with open(os.path.join(OUT, "resume.md"), "w", encoding="utf-8") as f:
        f.write(f"# {titre}\n\n")
        f.write(f"**{'Tout est vert' if not echecs else str(echecs) + ' échec(s)'}**\n\n")
        for statut, nom, detail in lignes:
            icone = {"OK  ": "✅", "ECHEC": "❌", "INFO": "ℹ️"}[statut]
            f.write(f"- {icone} {nom}{' : ' + detail if detail else ''}\n")
    return echecs


def adb(*args, check=False, timeout=60):
    try:
        r = subprocess.run(["adb", *args], capture_output=True, timeout=timeout)
    except subprocess.TimeoutExpired:
        log(f"[adb] délai dépassé : {' '.join(args)[:120]}")
        if check:
            raise
        return ""
    if check and r.returncode:
        raise RuntimeError(r.stderr.decode(errors="replace"))
    return r.stdout.decode(errors="replace")


def capture(nom):
    global _numero
    _numero += 1
    base = os.path.join(OUT, f"{_numero:02d}-{nom}")
    try:
        png = subprocess.run(["adb", "exec-out", "screencap", "-p"], capture_output=True, timeout=60).stdout
        with open(base + ".png", "wb") as f:
            f.write(png)
    except subprocess.TimeoutExpired:
        log("[capture] délai dépassé")
    xml = ecran()
    with open(base + ".xml", "w", encoding="utf-8") as f:
        f.write(xml)
    log(f"[capture] {_numero:02d}-{nom} | textes : {' / '.join(textes(xml))[:300]}")
    return xml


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
    # Vu le 23 déc. 2026 : une moitié d'emoji affichée (« � », texte coupé par take()) rend tout l'écran illisible.
    log("[écran] illisible après 5 essais : regarder la capture, un « � » y suffit")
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


def present(*libelles, exact=False):
    return chercher(ecran(), *libelles, exact=exact) is not None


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


def retour(fois=1):
    for _ in range(fois):
        adb("shell", "input", "keyevent", "4")
        time.sleep(1.2)


def activite():
    for _ in range(6):  # au lancement de l'appli, Android n'annonce aucun écran actif pendant quelques secondes
        sortie = adb("shell", "dumpsys", "activity", "activities")
        m = re.search(r"(?:mResumedActivity|topResumedActivity)[^\n]*?\s(\S+/\S+)", sortie)
        if m:
            return m.group(1)
        time.sleep(1)
    return "?"


# Repère de l'écran d'accueil de l'appli (réglable) : on y revient avant chaque étape.
ACCUEIL = [x for x in os.environ.get("BANC_ACCUEIL", "Ouvrir le menu|Open navigation drawer").split("|") if x]


def ouvrir_appli():
    """Ramène l'appli au premier plan, sur son écran d'accueil (une étape ratée peut laisser un mail ouvert)."""
    adb("shell", "monkey", "-p", PKG, "-c", "android.intent.category.LAUNCHER", "1")
    time.sleep(4)
    for _ in range(6):
        xml = ecran()
        if not ACCUEIL or chercher(xml, *ACCUEIL) is not None:
            return
        if PKG not in xml:
            adb("shell", "monkey", "-p", PKG, "-c", "android.intent.category.LAUNCHER", "1")
            time.sleep(3)
            continue
        # Un brouillon resté ouvert demande « Abandonner ? » au retour : on abandonne, comme un humain pressé.
        abandon = chercher(xml, "Abandonner", "Discard", "Supprimer le brouillon", exact=True)
        if abandon is not None:
            log("[accueil] brouillon abandonné")
            toucher(abandon)
            time.sleep(2)
            continue
        log("[accueil] pas sur l'écran d'accueil : retour")
        retour()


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


def _dans_rangee(n, haut=370):
    """La rangée de pastilles est en haut de la liste : on ignore un mail qui contiendrait le même mot."""
    return haut - 170 <= centre(n)[1] <= haut + 150


def hauteur_rangee(xml):
    """Hauteur de la rangée de pastilles : la tuile de l'IA, au-dessus, la fait descendre."""
    for n in noeuds(xml):
        texte = (n.get("text") or "").strip()
        if texte == "Tout" or texte.startswith(("Non lus ", "Pièces jointes ", "Colis ", "Personnes ", "Règles",
                                                "Promos ", "Réseaux sociaux ", "Banque et factures ", "✨ IA")):
            return centre(n)[1]
    return 370


def pastille(libelle):
    """Fait défiler la rangée de pastilles jusqu'à trouver celle-ci, et la touche."""
    for sens in range(2):
        for _ in range(5):
            xml = ecran()
            haut = hauteur_rangee(xml)
            n = next((x for x in noeuds(xml) if _dans_rangee(x, haut) and libelle.lower() in (x.get("text") or "").lower()), None)
            if n is not None:
                log(f"[appui] {n.get('text')}")
                toucher(n)
                return True
            y = str(haut)
            if sens == 0:
                adb("shell", "input", "swipe", "900", y, "300", y, "300")
            else:
                adb("shell", "input", "swipe", "300", y, "900", y, "300")
            time.sleep(1)
    log(f"[absent] pastille {libelle}")
    return False


def pastilles_au_debut():
    y = str(hauteur_rangee(ecran()))
    for _ in range(4):
        adb("shell", "input", "swipe", "200", y, "1000", y, "300")
    time.sleep(1)


def ouvrir_menu():
    """Ouvre le menu de gauche ; s'il ne s'ouvre pas (appli occupée par une synchro), réessaie, puis glisse du bord."""
    # Les tuiles de l'IA occupent le haut du menu : seul « Fermer le menu » est sûr d'être visible. Un second appui par
    # erreur toucherait un dossier et tous les essais suivants se feraient dans une boîte vide.
    for essai in range(3):
        if essai < 2:
            appuyer("Ouvrir le menu", "Open menu", "Revenir en haut de la page", exact=False)
        else:
            adb("shell", "input", "swipe", "5", "1000", "800", "1000", "300")
        time.sleep(2)
        if chercher(ecran(), "Fermer le menu", "Réglages", "Settings", "Synchroniser", "Chercher", "Outils", exact=False) is not None:
            return True
    return False


def attendre_immobile(libelle, essais=8):
    """Attend que ce bouton ne bouge plus. Dans le menu, la tuile de l'IA change de hauteur quand son texte arrive :
    un appui trop rapide tombe sur le bouton d'à côté."""
    avant = None
    for _ in range(essais):
        n = chercher(ecran(), libelle)
        place = n.get("bounds") if n is not None else None
        if place == avant:  # deux fois au même endroit, ou deux fois absent
            return place is not None
        avant = place
        time.sleep(1)
    return False


def menu_outil(libelle, nom=None):
    ouvrir_appli()
    ouvrir_menu()
    # Avec une vraie boîte, la longue liste de dossiers pousse les outils plus bas dans le menu : on fait défiler.
    for _ in range(5):
        attendre_immobile(libelle)
        if appuyer(libelle, nom=nom):
            return True
        adb("shell", "input", "swipe", "300", "1800", "300", "700", "400")
        time.sleep(1)
    capture(f"menu-sans-{re.sub(r'[^a-z]', '', libelle.lower())[:12]}")
    return False


def choisir_theme(nom, couleur=None):
    """Choisit le thème de l'appli (« Un par un », « Casiers », « Le paysage »… ou « Classique ») dans Apparence, puis revient à l'accueil."""
    ouvrir_appli()
    ouvrir_menu()
    # Le menu du thème Classique passe par Outils. On n'ouvre pas le menu deux fois : le second appui le changerait.
    if chercher(ecran(), "Outils", exact=True) is not None:
        appuyer("Outils")
        time.sleep(3)
    for _ in range(5):
        if appuyer("Apparence", exact=False):
            break
        adb("shell", "input", "swipe", "540", "1700", "540", "900", "400")
        time.sleep(1)
    else:
        capture("apparence-introuvable")
        return False
    time.sleep(2)
    # Six thèmes : la liste dépasse l'écran.
    for _ in range(6):
        if appuyer(nom):
            break
        adb("shell", "input", "swipe", "540", "1700", "540", "1100", "400")
        time.sleep(1)
    else:
        capture("theme-introuvable")
        return False
    time.sleep(3)
    if couleur:
        for _ in range(4):
            if appuyer(couleur):
                time.sleep(3)
                break
            adb("shell", "input", "swipe", "540", "1700", "540", "900", "400")
            time.sleep(1)
    ouvrir_appli()
    time.sleep(2)
    return True


def champ_saisie():
    return next((n for n in noeuds(ecran()) if n.get("class") == "android.widget.EditText"), None)


def taper(texte):
    """Tape le texte dans le champ actif. Protégé pour le shell du téléphone : sinon une apostrophe annule toute la saisie."""
    adb("shell", "input", "text", shlex.quote(texte.replace(" ", "%s")))


def saisir(texte, vider=False):
    champ = champ_saisie()
    if champ is None:
        log("[absent] champ de saisie")
        return False
    toucher(champ)
    if vider:
        adb("shell", "input", "keyevent", "KEYCODE_MOVE_END")
        for _ in range(40):
            adb("shell", "input", "keyevent", "67")
    taper(texte)
    time.sleep(2)
    adb("shell", "input", "keyevent", "111")
    time.sleep(1)
    return True


BOUTONS = ["Ajouter un compte de courriel", "Add email account", "Get started", "Commencer", "Démarrer", "Next", "Suivant",
           "Continue", "Continuer", "Allow", "Autoriser", "Finish", "Terminer", "Terminé", "Done", "OK", "Skip", "Passer",
           "Ignorer", "Plus tard", "Later"]


def activite_et_ecran():
    """Activité et contenu de l'écran lus ensemble. Ticket 48 : au lancement, le nom lu était encore MainActivity
    alors que l'écran montrait déjà le choix du thème ; le banc ne le reconnaissait pas et quittait l'appli."""
    act = activite()
    for _ in range(5):
        xml = ecran()
        apres = activite()
        if apres == act:
            break
        log(f"[écran] changé pendant la lecture : {act} puis {apres}")
        act = apres
    return act, xml


def configurer_compte(adresse="demo@example.com"):
    """Ajoute un compte démo (toute adresse @example.com, mails en dur). Passe aussi le tour du premier lancement."""
    for etape in range(30):
        act, xml = activite_et_ecran()
        log(f"[étape {etape}] activité {act}")
        if "LookFirstActivity" in act:
            capture("choix-theme")
            if not appuyer("Prendre Un par un"):
                retour()
            time.sleep(2)
            continue
        if "AiIntroActivity" in act:
            capture("presentation-ia")
            for _ in range(2):
                appuyer("Suivant")
                time.sleep(1)
            capture("installation-ia")
            if not appuyer("Plus tard"):
                retour()
            time.sleep(2)
            continue
        if "TourActivity" in act:
            capture("tour")
            for _ in range(10):
                if not appuyer("Suivant"):
                    break
            appuyer("Terminer", "Passer", exact=False)
            time.sleep(2)
            continue
        if ("MessageList" in act or "MessageHome" in act) and chercher(xml, "Get started", "Commencer") is None:
            return True
        if etape in (0, 1, 3):
            capture(f"installation-{etape}")
        champs = [n for n in noeuds(xml) if n.get("class") == "android.widget.EditText"]
        vide = next((n for n in champs if not (n.get("text") or "").strip() or n.get("text") == n.get("hint")), None)
        if vide is not None and chercher(xml, *BOUTONS) is not None and etape < 25:
            mot_de_passe = vide.get("password") == "true"
            texte = "demo" if mot_de_passe else (adresse if not champs.index(vide) else "Alexis")
            for _ in range(3):  # l'émulateur peut perdre la saisie s'il est lent : on vérifie
                toucher(vide)
                adb("shell", "input", "text", texte)
                time.sleep(1.5)
                if any(texte in (n.get("text") or "") for n in noeuds(ecran())):
                    break
                log("[saisie perdue] nouvel essai")
            adb("shell", "input", "keyevent", "111")
            log(f"[saisie] {texte}")
            time.sleep(1)
            if not mot_de_passe and texte == adresse:
                continue
        n = chercher(ecran(), *BOUTONS)
        if n is None:
            if activite() != act:  # un autre écran vient de s'ouvrir : le lire avant de faire « retour »
                continue
            log("[bloqué] aucun bouton connu, retour arrière")
            retour()
            continue
        log(f"[appui] {n.get('text') or n.get('content-desc')}")
        toucher(n)
        time.sleep(2)
    return False


def plantages():
    """Plantages de l'appli (tampon crash + AndroidRuntime) depuis le début du passage."""
    brut = adb("logcat", "-d", "-b", "crash") + adb("logcat", "-d", "AndroidRuntime:E", "*:S")
    with open(os.path.join(OUT, "plantages.txt"), "w", encoding="utf-8") as f:
        f.write(brut)
    # « >>> paquet <<< » : plantage du moteur de l'IA (code natif), qui n'écrit ni « FATAL » ni « Process: ».
    return [l for l in brut.splitlines() if PKG in l and ("FATAL" in l or "Process:" in l or ">>>" in l)]


def premier_plan():
    """Paquet de l'appli au premier plan."""
    m = re.search(r"\s(\S+)/\S+", activite())
    return m.group(1) if m else (activite().split("/")[0] if "/" in activite() else "?")


def champs(xml):
    return [n for n in noeuds(xml) if n.get("class") == "android.widget.EditText"]


def _descendants_textes(n):
    return [(d.get("text") or d.get("hint") or "").strip() for d in n.iter("node")]


def _net(t):
    return (t or "").strip().rstrip("*").strip().lower()


def champ_pour(xml, *libelles):
    """Champ de saisie qui porte ce libellé (texte d'aide, étiquette dedans ou juste au-dessus).
    Une étoile de champ obligatoire (« Server* ») est ignorée."""
    voulus = [_net(l) for l in libelles]
    tous = champs(xml)
    for n in tous:
        if any(_net(t) in voulus for t in _descendants_textes(n) + [n.get("hint") or ""]):
            return n
    etiquette = next((n for n in noeuds(xml) if _net(n.get("text")) in voulus and n.get("class") != "android.widget.EditText"), None)
    if etiquette is None:
        return None
    _, haut = centre(etiquette)
    dessous = [n for n in tous if centre(n)[1] >= haut - 20]
    return min(dessous, key=lambda n: centre(n)[1] - haut, default=None)


def fermer_clavier():
    """Ferme le clavier s'il est ouvert : un balayage qui part de lui écrit des lettres dans le champ."""
    if "mInputShown=true" in adb("shell", "dumpsys", "input_method"):
        adb("shell", "input", "keyevent", "4")
        time.sleep(0.8)


def _champ_vaut(xml, texte, *libelles):
    """Le champ qui porte ce libellé contient exactement ce texte (« testeur@banc.testesteur » n'est pas « testeur »)."""
    n = champ_pour(xml, *libelles)
    if n is None:
        return False
    contenu = n.get("text") or ""
    # Un mot de passe est affiché en points : on vérifie leur nombre.
    return contenu == texte or (n.get("password") == "true" and len(contenu) == len(texte))


def remplir(texte, *libelles):
    """Remplace le contenu du champ qui porte ce libellé. Renvoie True si le champ contient exactement ce texte."""
    for essai in range(3):
        n = champ_pour(ecran(), *libelles)
        if n is None:
            log(f"[absent] champ {libelles}")
            return False
        toucher(n)
        if essai == 0:
            adb("shell", "input", "keycombination", "113", "29")  # Ctrl+A
            adb("shell", "input", "keyevent", "67")
        else:  # Ctrl+A est parfois perdu sur un émulateur lent : effacer lettre par lettre depuis la fin
            time.sleep(1)
            adb("shell", "input", "keyevent", "123", *["67"] * (len(n.get("text") or "") + 5))
        taper(texte)
        time.sleep(1)
        adb("shell", "input", "keyevent", "111")
        time.sleep(0.8)
        fermer_clavier()
        juste = _champ_vaut(ecran(), texte, *libelles)
        log(f"[saisie] {libelles[0]} = {texte} {'ok' if juste else '(champ différent, essai ' + str(essai + 1) + ')'}")
        if juste:
            return True
    return False


def defiler(bas=True):
    fermer_clavier()
    if bas:
        adb("shell", "input", "swipe", "540", "1700", "540", "700", "400")
    else:
        adb("shell", "input", "swipe", "540", "700", "540", "1700", "400")
    time.sleep(1)
