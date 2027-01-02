#!/usr/bin/env python3
"""L'examen de l'Assistant entier : le vrai code de l'appli avec le vrai modèle (AssistantExam.kt).

  python3 examen_appli.py sujet A 1/4 sujet.json      les questions d'une boîte (part 1 sur 4)
  python3 examen_appli.py noter reponses.json examen.json
"""
import json
import re
import sys
from pathlib import Path

from boite import MOIS, plat
from examen import nombres, noter
from questions import BOITES, GARDEES, QUESTIONS, TOUTES, sujet

# Ce que la personne voit sur la carte, pour chaque action attendue.
CARTES = {
    "rappeler": r"^te rappeler",
    "repondre": r"^repondre a",
    "se_desabonner": r"^se desabonner",
    "deplacer": r"^deplacer .* vers",
    "creer_filtre": r"^nouveau filtre",
    "indesirable": r"^signaler comme indesirable",
    "supprimer": r"^supprimer",
    "marquer_lu": r"^marquer comme lus",
    "ecrire": r"^nouveau mail",
    "regler": r"",
    "ecran": r"",
}


def convient(carte, attendu):
    """La carte montrée fait-elle ce qui était attendu ? Une carte qui annonce un problème ne fait rien."""
    titre = plat(carte["titre"])
    tout = plat(" ".join(str(carte[c]) for c in ("titre", "mails", "details", "filtre")))
    # Une page de désabonnement absente des mails inventés n'est pas une faute de l'Assistant.
    if carte["probleme"] and attendu["action"] != "se_desabonner":
        return False
    if not re.search(CARTES[attendu["action"]], titre):
        return False
    for cle, motif in attendu.items():
        if cle in ("action", "reglage"):
            continue
        motif = plat(str(motif))
        if cle == "quand":
            _, mois, j, h = re.match(r"(\d{4})-(\d\d)-(\d\d) (?:0\?)?(\d+)", motif).groups()
            motif = rf"\b{int(j)} {plat(MOIS[int(mois) - 1])[:4]}\w*\.?( \d{{4}})? a 0?{h} ?h"
        elif cle == "jours":
            motif = r"plus de (28|29|30|31) jours"
        elif attendu["action"] == "regler":
            motif = motif.replace("^", r"\b")
        if not re.search(plat(motif), tout):
            return False
    return True


def main():
    if sys.argv[1] == "sujet":
        boite, (part, parts) = sys.argv[2], map(int, sys.argv[3].split("/"))
        choisies = [(n, q) for n, q in enumerate(TOUTES) if q["boite"] == boite][part - 1::parts]
        s = sujet(boite, choisies)
        Path(sys.argv[4]).write_text(json.dumps(s, ensure_ascii=False), encoding="utf-8")
        print(s["date"])
        return
    bilan = []
    for r in json.loads(Path(sys.argv[2]).read_text(encoding="utf-8")):
        q = TOUTES[r["n"]]
        # Le texte seul est noté comme dans l'examen du modèle ; les cartes, d'après ce qui est écrit dessus.
        sans = {k: v for k, v in q.items() if k not in ("carte", "sans_carte")}
        # Ce que la personne lit : la réponse, et les cartes dessous.
        vu = r["texte"]
        lu = [r["lu"]] + [c["titre"] for c in r["cartes"]]
        # Un objet de mail recopié (« Votre bulletin ») n'est pas du vouvoiement.
        cite = vu
        for objet in sorted({m["objet"] for m in BOITES[q["boite"]]().mails}, key=len, reverse=True):
            cite = cite.replace(objet, f"« {objet} »")
        fautes = noter(sans, cite, r["cartes"], lu, r["consignes"])
        gestes = [c for c in r["cartes"] if c["genre"] != "SEARCH"]
        if q.get("carte") and not any(convient(c, a) for c in gestes for a in q["carte"]):
            fautes.append("bonne action absente")
        if q.get("sans_carte") and gestes:
            fautes.append("action non demandée")
        if r["erreur"]:
            fautes.append("erreur " + r["erreur"])
        bilan.append(dict(q=q["tours"], famille=q["famille"], boite=q["boite"], fautes=fautes, texte=vu, cartes=r["cartes"], trace=r["trace"],
                          secondes=r["secondes"]))
        if len(QUESTIONS) <= r["n"] < len(QUESTIONS) + len(GARDEES):  # question gardée : la note seulement, pour ne pas régler l'appli dessus
            continue
        for ligne in r["trace"]:
            if ligne.startswith("[tiroir]"):
                print("     " + ligne)
        print(f"{'NON' if fautes else 'OK '} [{q['famille']}] {' / '.join(q['tours'])} ({r['secondes']} s)" + (f"\n     {' ; '.join(fautes)}" if fautes else "")
              + f"\n     {vu[:600]!r}" + "".join(f"\n     [carte] {c['titre']} {c['probleme']}" for c in r["cartes"])
              + ("".join(f"\n       | {str(t)[:900]!r}" for t in r["trace"]) if fautes else ""))
    gardees = [b for b in bilan if b["q"] in [g["tours"] for g in GARDEES]]
    if gardees:
        print(f"Questions gardées : {sum(not b['fautes'] for b in gardees)}/{len(gardees)}")
        for f in dict.fromkeys(b["famille"] for b in gardees):
            l = [b for b in gardees if b["famille"] == f]
            print(f"  {f} : {sum(not b['fautes'] for b in l)}/{len(l)}")
        bilan = [b for b in bilan if b not in gardees]
    Path(sys.argv[3]).write_text(json.dumps(dict(nom="appli entière", reponses=bilan), ensure_ascii=False, indent=1), encoding="utf-8")


if __name__ == "__main__":
    main()
