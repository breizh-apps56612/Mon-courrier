#!/usr/bin/env python3
"""Dit si la démo du site suit encore les écrans de l'appli.

  python3 site/verifier.py            compare avec le dernier commit de dev qui a réussi le banc
  python3 site/verifier.py --version  note dans version.json le dernier APK validé (secours si GitHub ne répond pas)
  python3 site/verifier.py --noter    régénère palettes.js et note ce commit comme repris dans la démo

Sans rien à faire, la première ligne est « A JOUR ». Demande `gh` et un `git fetch origin dev` récent.
"""
import json
import re
import subprocess
import sys
from pathlib import Path

SITE = Path(__file__).resolve().parent
NOTE = SITE / "sources.json"
LISTE = "legacy/ui/legacy/src/main/java/com/fsck/k9/ui/messagelist/"
MENU = "feature/navigation/drawer/"
LOOK = MENU + "api/src/main/kotlin/net/thunderbird/feature/navigation/drawer/api/look/"
PALETTES = [LOOK + "LookPalettes.kt", LOOK + "LookPalettesMore.kt"]
LOOKS = {"CASIERS": "casiers", "UN_PAR_UN": "unparun", "PAYSAGE": "paysage", "CADRAN": "cadran", "MOSAIQUE": "mosaique", "ORIGAMI": "origami"}
SOURCES = [
    *(LISTE + f"{nom}.kt" for nom in ("LookCasiers", "LookUnParUn", "LookRead", "LookInbox", "LookHome", "AiMailActions", "AiIntroActivity", "AiHome", "InsightView", "TodoActivity", "LookActivity",
                                    "LookMore", "LookPaysage", "LookCadran", "LookMosaique", "LookOrigami", "LookPreview", "DayPlan", "ContractGuard", "LifeFolders")),
    MENU + "dropdown/src/main/kotlin/net/thunderbird/feature/navigation/drawer/dropdown/ui/LookMenu.kt",
    MENU + "dropdown/src/main/kotlin/net/thunderbird/feature/navigation/drawer/dropdown/ui/LookMoreMenu.kt",
    *PALETTES, LOOK + "Look.kt", LOOK + "LookHills.kt", LOOK + "LookAi.kt", LOOK + "LookFold.kt", LOOK + "LookFigures.kt", LOOK + "LookIcons.kt", LOOK + "LookIconSet.kt", LOOK + "LookIconPaths.kt",
]
RUNS = "repos/breizh-apps56612/mon-courrier/actions/workflows/tests.yml/runs?branch=dev&status=success&per_page=30"


def run(*commande):
    return subprocess.run(commande, cwd=SITE, check=True, capture_output=True, text=True).stdout.strip()


def commit_valide():
    runs = json.loads(run("gh", "api", RUNS))["workflow_runs"]
    return next(r["head_sha"] for r in runs if r["event"] != "workflow_dispatch")


def empreintes(commit):
    lignes = run("git", "ls-tree", "-r", "--full-tree", commit, "--", *SOURCES).splitlines()
    return {ligne.split("\t")[1]: ligne.split()[2] for ligne in lignes}


def ecrire_palettes(commit):
    couleur = r"Color\(0xFF(\w{6})\)"
    palettes = []
    vues = set(re.findall(r"^    ([A-Z_]+)\(", run("git", "show", f"{commit}:{LOOK}Look.kt").split("enum class Look(")[1].split("\n}")[0], re.M))
    if vues != {*LOOKS, "CLASSIC"}:
        sys.exit(f"Les apparences ont changé dans Look.kt : {sorted(vues)}. À reprendre dans la démo.")
    blocs = [b for source in PALETTES for b in run("git", "show", f"{commit}:{source}").split("LookPalette(\n")[1:]]
    for bloc in blocs:
        palette = {
            "look": LOOKS[re.search(r"look = Look\.(\w+)", bloc)[1]],
            "key": re.search(r'key = "(\w+)"', bloc)[1],
            "label": re.search(r'label = "(.*?)"', bloc)[1].replace("'", "’"),
        }
        for mode in ("light", "dark"):
            simples, categories = bloc.split(f"{mode} = LookColors(")[1].split("categories", 1)
            couleurs = {nom: f"#{valeur}" for nom, valeur in re.findall(rf"(\w+) = {couleur}", simples)}
            for nom, fond, texte in re.findall(rf'"(\w+)" to LookPair\({couleur}, {couleur}', categories.split("dark =")[0]):
                couleurs[nom], couleurs[f"{nom}t"] = f"#{fond}", f"#{texte}"
            scene = categories.split("dark =")[0].partition("scene =")[2]
            for rang, (fond, texte) in enumerate(re.findall(rf"LookPair\({couleur}, {couleur}", scene)):
                couleurs[f"S{rang}"], couleurs[f"S{rang}t"] = f"#{fond}", f"#{texte}"
            # Une catégorie sans couleur prend le fond neutre, comme LookColors.category().
            couleurs.setdefault("SERVICES", couleurs["fill"])
            couleurs.setdefault("SERVICESt", couleurs["ink"])
            palette[mode] = couleurs
        palettes.append(palette)
    if len(palettes) != 15:
        sys.exit(f"{len(palettes)} palettes trouvées au lieu de 15 : les fichiers LookPalettes ont changé de forme.")
    texte = json.dumps(palettes, ensure_ascii=False, indent=1)
    (SITE / "palettes.js").write_text(f"/* Tiré de LookPalettes.kt et LookPalettesMore.kt par verifier.py. */\nconst PALETTES = {texte};\n")


def ecrire_version():
    valide = commit_valide()
    releases = json.loads(run("gh", "api", "repos/breizh-apps56612/mon-courrier/releases?per_page=60"))
    release = next(r for r in releases if r["target_commitish"] == valide)
    apk = next(a["browser_download_url"] for a in release["assets"] if a["name"].endswith(".apk"))
    version = {"n": int(release["tag_name"].removeprefix("build-")), "date": release["published_at"], "url": apk}
    (SITE / "version.json").write_text(json.dumps(version, indent=1) + "\n")
    print(f"Dernier APK validé : {version['n']}")


def main():
    arguments = sys.argv[1:]
    if "--version" in arguments:
        return ecrire_version()
    commit = next((a for a in arguments if not a.startswith("-")), None) or commit_valide()
    note = json.loads(NOTE.read_text())
    if "--noter" in arguments:
        ecrire_palettes(commit)
        NOTE.write_text(json.dumps({"commit": run("git", "rev-parse", commit), "fichiers": empreintes(commit)}, indent=1) + "\n")
        return print(f"Noté : {commit[:8]}")
    ancien = subprocess.run(["git", "merge-base", "--is-ancestor", commit, note["commit"]], cwd=SITE, check=False).returncode == 0
    actuels = empreintes(commit)
    changes = [f for f in SOURCES if actuels.get(f) != note["fichiers"].get(f)]
    if ancien or not changes:
        return print(f"A JOUR : la démo suit déjà {note['commit'][:8]}, dernier commit validé {commit[:8]}")
    print(f"A REPRENDRE : {note['commit'][:8]} -> {commit[:8]}", *changes, sep="\n")


if __name__ == "__main__":
    main()
