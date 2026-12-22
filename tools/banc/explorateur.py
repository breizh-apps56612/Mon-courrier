#!/usr/bin/env python3
"""Explorateur du banc : utilise une appli Android comme un humain pressé, sans scénario écrit à l'avance.

Usage : python3 tools/banc/explorateur.py <réglages .toml> <dossier de sortie> [durée en minutes]

Il touche chaque bouton jamais essayé, remplit les champs, fait défiler, revient en arrière, relance l'appli
quand il en sort, et note tout ce qu'un humain remarquerait :
  - plantage de l'appli, appli qui ne répond plus ;
  - message d'erreur à l'écran (motifs réglables : « Impossible de… », « Erreur », « a cessé »…) ;
  - fichier ouvert illisible, vide ou abîmé (la « visionneuse du banc », installée à côté, le vérifie) ;
  - écran vide.
Chaque constat garde la capture, l'arbre de l'écran et les derniers gestes pour le reproduire.
Résultat : resume.md, constats.json, gestes.txt. Code de sortie 1 s'il y a au moins un constat.

Rien de propre à une appli ici : tout se règle dans le fichier .toml (voir tools/banc/LISEZMOI.md).
"""
import hashlib
import json
import os
import random
import re
import sys
import time
import tomllib

REGLAGES = tomllib.load(open(sys.argv[1], "rb"))
os.environ.setdefault("BANC_PAQUET", REGLAGES["paquet"])
sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import banc  # noqa: E402
from banc import adb, capture, centre, ecran, log, noeuds, retour, taper, toucher  # noqa: E402

OUT = sys.argv[2]
DUREE = float(sys.argv[3]) * 60 if len(sys.argv) > 3 else REGLAGES.get("duree_minutes", 20) * 60
PKG = REGLAGES["paquet"]
VISIONNEUSE = "banc.visionneuse"
INTERDITS = [re.compile(m, re.I) for m in REGLAGES.get("boutons_interdits", [])]
ERREURS = [re.compile(m, re.I) for m in REGLAGES.get("motifs_erreur", [])]
TOLERES = [re.compile(m, re.I) for m in REGLAGES.get("textes_toleres", [])]
SAISIES = REGLAGES.get("saisies", ["bonjour", "facture", "2"])
PAQUETS_AMIS = set(REGLAGES.get("paquets_amis", [])) | {PKG, VISIONNEUSE}
random.seed(REGLAGES.get("graine", 7))

essayes = set()        # (écran, élément) déjà touchés
vus_libelles = set()   # libellés déjà touchés n'importe où : on préfère la nouveauté
ecrans_vus = set()
defilements = set()
gestes = []
constats = []
signatures_constats = set()


def geste(texte):
    gestes.append(f"{time.strftime('%H:%M:%S')} {texte}")
    log(f"[geste] {texte}")


def libelle(n):
    t = (n.get("text") or n.get("content-desc") or "").strip()
    if not t:
        for d in n.iter("node"):
            t = (d.get("text") or d.get("content-desc") or "").strip()
            if t:
                break
    return t or n.get("resource-id", "").split("/")[-1] or n.get("class", "").split(".")[-1]


def actionnables(xml):
    sortie = []
    for n in noeuds(xml):
        if n.get("package") not in PAQUETS_AMIS and n.get("package") != "android":
            continue
        if n.get("enabled") != "true":
            continue
        if n.get("clickable") == "true" or n.get("long-clickable") == "true" or n.get("class") == "android.widget.EditText":
            nom = libelle(n)
            if any(r.search(nom) for r in INTERDITS):
                continue
            a, b, c, d = map(int, re.findall(r"\d+", n.get("bounds")))
            if c - a < 8 or d - b < 8 or b < 60:  # invisible ou barre d'état
                continue
            sortie.append(n)
    return sortie


def signature_ecran(act, elements):
    noms = sorted({libelle(n) for n in elements})
    # Les nombres changent (compteurs, heures) : on les retire pour reconnaître le même écran.
    brut = act + "|" + "|".join(re.sub(r"\d+", "#", x) for x in noms)
    return hashlib.sha1(brut.encode()).hexdigest()[:12]


def petite_fenetre(xml):
    """Menu ou bulle posé par-dessus l'écran : la fenêtre ne commence pas au bord gauche."""
    tous = noeuds(xml)
    return bool(tous) and int(re.findall(r"\d+", tous[0].get("bounds"))[0]) > 0


def constat(genre, detail, xml=None):
    cle = genre + re.sub(r"\d+", "#", detail)[:120]
    if cle in signatures_constats:
        return
    signatures_constats.add(cle)
    nom = f"constat-{len(constats) + 1}-{genre}"
    try:
        capture(nom)
    except Exception:
        pass
    constats.append({"genre": genre, "detail": detail, "capture": nom, "activite": banc.activite(),
                     "derniers_gestes": gestes[-12:]})
    log(f"[banc] ECHEC {genre} : {detail}")


def observer(xml):
    """Ce qu'un humain verrait de travers sur cet écran."""
    for n in noeuds(xml):
        t = (n.get("text") or "").strip()
        if not t or len(t) > 300:
            continue
        if any(r.search(t) for r in ERREURS) and not any(r.search(t) for r in TOLERES):
            constat("message-erreur", f"« {t[:160]} » ({n.get('package')})", xml)
    if "ne répond pas" in xml or "isn't responding" in xml or "keeps stopping" in xml or "s'est arrêtée" in xml:
        constat("blocage", "fenêtre système « ne répond pas / s'est arrêtée »", xml)
    for ligne in adb("logcat", "-d", "-s", "BancVisionneuse:I").splitlines():
        if "BancVisionneuse" not in ligne:
            continue
        resultat = ligne.split("BancVisionneuse", 1)[-1].strip(" :")
        geste(f"fichier ouvert → {resultat}")
        if resultat.startswith("OK"):
            fichiers_ok.append(resultat)
        else:
            constat("fichier-illisible", resultat, xml)
    adb("logcat", "-c")
    crash = adb("logcat", "-d", "-b", "crash")
    if PKG in crash:
        lignes = [l for l in crash.splitlines() if "Exception" in l or "Error" in l][:3]
        constat("plantage", " | ".join(l.split(": ", 1)[-1] for l in lignes)[:300] or "plantage de l'appli")
        adb("logcat", "-c", "-b", "crash")


fichiers_ok = []


def hors_appli(xml, pkg):
    """On est sorti de l'appli : choisir la visionneuse si Android demande avec quoi ouvrir, sinon revenir."""
    if banc.chercher(xml, "Visionneuse du banc", exact=False) is not None:
        banc.appuyer("Visionneuse du banc", exact=False)
        banc.appuyer("Always", "Toujours", "Just once", "Une seule fois", exact=False)
        time.sleep(2)
        return
    if banc.chercher(xml, "Allow", "Autoriser", "While using the app", "Lorsque vous utilisez l'appli", exact=False) is not None:
        banc.appuyer("While using the app", "Lorsque vous utilisez l'appli", "Allow", "Autoriser", exact=False)
        return
    geste(f"sorti vers {pkg} → retour")
    retour()
    if banc.premier_plan() not in PAQUETS_AMIS:
        banc.ouvrir_appli()


def un_pas():
    xml = ecran()
    act = banc.activite()
    pkg = act.split("/")[0] if "/" in act else "?"
    if pkg == VISIONNEUSE:
        observer(xml)
        retour()
        return
    if pkg not in PAQUETS_AMIS:
        hors_appli(xml, pkg)
        return
    observer(xml)
    elements = actionnables(xml)
    ecran_id = signature_ecran(act, elements)
    if ecran_id not in ecrans_vus:
        ecrans_vus.add(ecran_id)
        if len(ecrans_vus) <= REGLAGES.get("captures_max", 60):
            capture(f"ecran-{len(ecrans_vus)}")
        # Un petit menu (« Plus d'options ») n'a parfois qu'une seule ligne : ce n'est pas un écran vide.
        if not elements and len(banc.textes(xml)) < (1 if petite_fenetre(xml) else 2):
            constat("ecran-vide", f"aucun texte ni bouton sur {act}", xml)
    neufs = [n for n in elements if (ecran_id, libelle(n)) not in essayes]
    if neufs:
        # Comme un humain curieux : d'abord ce qu'il n'a encore jamais touché nulle part.
        jamais = [n for n in neufs if libelle(n) not in vus_libelles]
        n = random.choice(jamais or neufs)
        nom = libelle(n)
        essayes.add((ecran_id, nom))
        vus_libelles.add(nom)
        if n.get("class") == "android.widget.EditText":
            texte = random.choice(SAISIES)
            toucher(n)
            taper(texte)
            adb("shell", "input", "keyevent", "66" if random.random() < 0.5 else "111")
            geste(f"saisie « {texte} » dans {nom} ({act.split('/')[-1]})")
        elif n.get("clickable") != "true" and n.get("long-clickable") == "true":
            x, y = centre(n)
            adb("shell", "input", "swipe", str(x), str(y), str(x), str(y), "900")
            geste(f"appui long sur « {nom} » ({act.split('/')[-1]})")
        else:
            toucher(n)
            geste(f"appui sur « {nom} » ({act.split('/')[-1]})")
        time.sleep(REGLAGES.get("pause_secondes", 1.5))
        return
    if ecran_id not in defilements and any(n.get("scrollable") == "true" for n in noeuds(xml)):
        defilements.add(ecran_id)
        banc.defiler(True)
        geste(f"défile ({act.split('/')[-1]})")
        return
    geste(f"retour ({act.split('/')[-1]})")
    retour()
    if banc.premier_plan() not in PAQUETS_AMIS:
        banc.ouvrir_appli()


def main():
    banc.preparer(OUT)
    adb("logcat", "-c")
    adb("logcat", "-c", "-b", "crash")
    banc.ouvrir_appli()
    debut = time.time()
    pas = 0
    while time.time() - debut < DUREE:
        pas += 1
        try:
            un_pas()
        except Exception as e:
            log(f"[explorateur] erreur du banc : {e!r}")
            banc.ouvrir_appli()
        if pas % 40 == 0:
            log(f"[explorateur] {pas} gestes, {len(ecrans_vus)} écrans, {len(constats)} constat(s)")
    with open(os.path.join(OUT, "gestes.txt"), "w", encoding="utf-8") as f:
        f.write("\n".join(gestes))
    with open(os.path.join(OUT, "constats.json"), "w", encoding="utf-8") as f:
        json.dump(constats, f, ensure_ascii=False, indent=1)
    with open(os.path.join(OUT, "resume.md"), "w", encoding="utf-8") as f:
        f.write(f"# Exploration de {PKG}\n\n")
        f.write(f"{pas} gestes en {int((time.time() - debut) / 60)} min, {len(ecrans_vus)} écrans différents, "
                f"{len(fichiers_ok)} fichier(s) ouvert(s) correctement.\n\n")
        if not constats:
            f.write("**Aucun problème vu.**\n")
        for i, c in enumerate(constats, 1):
            f.write(f"## ❌ {i}. {c['genre']} : {c['detail']}\n\nÉcran : {c['activite']} — capture `{c['capture']}`\n\n"
                    "Derniers gestes :\n" + "".join(f"- {g}\n" for g in c["derniers_gestes"]) + "\n")
    for c in constats:
        print(f"[banc] ECHEC {c['genre']} : {c['detail']}")
    print(f"[banc] INFO exploration : {pas} gestes, {len(ecrans_vus)} écrans, {len(fichiers_ok)} fichiers ouverts")
    sys.exit(1 if constats else 0)


if __name__ == "__main__":
    main()
