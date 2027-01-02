#!/usr/bin/env python3
"""Rassemble les parts d'un examen : python3 bilan.py dossier/ → bilan.md (note, puis chaque réponse ratée)."""
import json
import sys
from pathlib import Path

dossier = Path(sys.argv[1])
fichiers = sorted(dossier.rglob("examen.json"))
reponses = [r for f in fichiers for r in json.loads(f.read_text(encoding="utf-8"))["reponses"]]
if not reponses:
    raise SystemExit("Aucune réponse : l'examen n'a pas tourné")
justes = [r for r in reponses if not r["fautes"]]
if len({r.get("boite") for r in reponses} - {"A", "B"}) and any(r.get("boite") in ("A", "B") for r in reponses):
    examen = [r for r in reponses if r["boite"] in ("A", "B")]
    print(f"EXAMEN (A et B) : {sum(not r['fautes'] for r in examen)}/{len(examen)}")
md = [f"**{len(justes)}/{len(reponses)}** bonnes réponses", "", "| Famille | Note |", "|---|---|"]
for f in dict.fromkeys(r["famille"] for r in reponses):
    l = [r for r in reponses if r["famille"] == f]
    md.append(f"| {f} | {sum(not r['fautes'] for r in l)}/{len(l)} |")
md += ["", "## Réponses ratées", ""]
for r in reponses:
    if r["fautes"]:
        md += [f"### {' / '.join(r['q'])}", f"Fautes : {' ; '.join(r['fautes'])}", ""]
        md += ["> " + "\n> ".join(t.replace("\n", "\n> ").split("\n")) for t in r["trace"]] + [""]
(dossier / "bilan.md").write_text("\n".join(md) + "\n", encoding="utf-8")
print("\n".join(md))
