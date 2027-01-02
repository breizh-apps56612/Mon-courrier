#!/usr/bin/env python3
"""Fait passer l'examen à un modèle .litertlm, sans l'appli : note, réponses en entier et vitesse.

  python3 examen.py modele.litertlm sortie/ [--nom "Gemma officiel"] [--seulement sommes,agir]
"""
import argparse
import json
import re
import time
from pathlib import Path

from boite import apres_outil, plat
from questions import BOITES, QUESTIONS

ETAPES = 5
CHERCHER = {"consulter", "lire", "compter", "voir", "ouvrir", "calculer"}


def separer(reponse):
    """Le texte montré et les actions écrites (AssistantBrain.split et lenient)."""
    propre = reponse.replace("```json", "").replace("```", "").replace("**", "")
    texte, actions, i, lignes = [], [], 0, propre.split("\n")
    while i < len(lignes):
        if "ACTION" not in lignes[i]:
            texte.append(lignes[i])
            i += 1
            continue
        t = lignes[i].split("ACTION", 1)[1]
        while t.count("{") > t.count("}") and i + 1 < len(lignes):
            i += 1
            t += "\n" + lignes[i]
        a, b = t.find("{"), t.rfind("}")
        if 0 <= a < b:
            actions.append(lire(t[a:b + 1]))
        i += 1
    return re.sub(r"\n{3,}", "\n\n", "\n".join(texte)).strip(), [a for a in actions if a]


def lire(t):
    for essai in (t, re.sub(r",\s*\}", "}", re.sub(r":\s*'([^']*)'", r':"\1"', re.sub(r"'([^']*)'\s*:", r'"\1":', re.sub("[“”«»]", '"', t))))):
        try:
            j = json.loads(essai, strict=False)
            return j if isinstance(j, dict) else None
        except ValueError:
            pass
    return None


def nombres(t):
    """Texte sans accents, nombres écrits 1234,56."""
    t = re.sub(r"(?<=\d)[ \u00a0\u202f.](?=\d{3}(?!\d))", "", t)
    return plat(re.sub(r"(?<=\d)\.(?=\d\d(?!\d))", ",", t))


def tour(envoyer, boite, question):
    """Une question, avec les recherches que l'IA demande. Rend texte, cartes, trace, et ce que l'IA a pu lire."""
    dit = envoyer(question)
    trace, lu, deja = [dit], [question], set()
    texte, actions = separer(dit)
    for etape in range(1, ETAPES + 1):
        demande = next((a for a in actions if boite_outil(boite, a, question)), None)
        cle = json.dumps(demande, sort_keys=True, ensure_ascii=False)
        if demande is None or cle in deja:
            break
        deja.add(cle)
        resultat = boite.outil(demande, question)
        lu.append(resultat)
        dit = envoyer(apres_outil(resultat, question, etape == ETAPES))
        trace += ["[appli] " + resultat, dit]
        texte, actions = separer(dit)
        # Comme dans l'appli : une carte écrite après la lecture d'un mail est ignorée, mais on la note.
    cartes = [a for a in actions if plat(str(a.get("action", ""))) not in CHERCHER]
    return texte, cartes, trace, lu, len(deja)


def boite_outil(boite, action, question):
    vus = boite.vus
    r = boite.outil(action, question)
    boite.vus = vus
    return r


def convient(carte, attendu):
    for cle, motif in attendu.items():
        valeur = " ".join(str(carte.get(k, "")) for k in cle.split("|"))
        if not re.search(plat(str(motif)), plat(valeur)):
            return False
    return True


def noter(q, texte, cartes, lu, consignes):
    fautes = []
    n = nombres(texte)
    if q.get("carte") and not any(convient(c, a) for c in cartes for a in q["carte"]):
        fautes.append("bonne action absente")
    if q.get("sans_carte") and cartes:
        fautes.append("action non demandée")
    if not texte and not cartes:
        fautes.append("réponse vide")
    for d in q.get("dit", []):
        if not re.search(d, n):
            fautes.append(f"il manque « {d} »")
    for d in q.get("tait", []):
        if re.search(d, n):
            fautes.append(f"dit à tort « {d} »")
    if len(texte) < q.get("long", 0):
        fautes.append("trop court")
    if re.search(r"\bvotre\b|(?<!rendez)(?<!rendez )-?\bvous (aider|souhaitez|voulez|avez|pouvez)", re.sub(r'"[^"]*"|«[^»]*»', "", texte.lower())):
        fautes.append("vouvoie")
    if q["famille"] != "écrire":
        connus = nombres(consignes + "\n" + "\n".join(lu))
        for x in sorted(set(re.findall(r"\d+(?:,\d+)?", n))):
            if len(x) >= 3 and x not in connus and not any(re.search(d, x) for d in q.get("dit", [])):
                fautes.append(f"chiffre sans source : {x}")
    return fautes


def main():
    p = argparse.ArgumentParser()
    p.add_argument("modele")
    p.add_argument("sortie")
    p.add_argument("--nom", default="modèle")
    p.add_argument("--seulement", default="", help="familles séparées par des virgules")
    p.add_argument("--contexte", type=int, default=8192, help="taille de contexte du modèle, en jetons")
    p.add_argument("--part", default="1/1", help="2/4 : la deuxième part sur quatre, pour aller plus vite à plusieurs")
    o = p.parse_args()
    import litert_lm
    from litert_lm import interfaces

    sortie = Path(o.sortie)
    (sortie / "cache").mkdir(parents=True, exist_ok=True)
    debut = time.time()
    moteur = litert_lm.Engine(o.modele, backend=interfaces.CPU(), max_num_tokens=o.contexte, cache_dir=str(sortie / "cache"))
    print(f"Modèle chargé en {time.time() - debut:.0f} s", flush=True)
    familles = set(filter(None, o.seulement.split(",")))
    choisies = [q for q in QUESTIONS if not familles or q["famille"] in familles]
    part, parts = map(int, o.part.split("/"))
    choisies = choisies[part - 1::parts]
    bilan = []
    for nom in BOITES:
        consignes = BOITES[nom]().consignes()
        for q in (q for q in choisies if q["boite"] == nom):
            boite, t0 = BOITES[nom](), time.time()
            conv = moteur.create_conversation(system_message=consignes, automatic_tool_calling=False,
                                              extra_context={"enable_thinking": False},
                                              sampler_config=interfaces.SamplerConfig(top_k=1, top_p=1.0, temperature=0.0))

            def envoyer(t):
                # Certains modèles réfléchissent à voix haute avant de répondre : l'appli ne le montrerait pas.
                return re.sub(r"(?s)^.*?</think>\s*", "", str(conv.send_message(t)))

            tout, lu_tout, etapes = [], [], 0
            try:
                for question in q["tours"]:
                    texte, cartes, trace, lu, n = tour(envoyer, boite, question)
                    tout += ["[personne] " + question] + trace
                    lu_tout += lu + [texte]
                    etapes += n
                fautes = noter(q, texte, cartes, lu_tout[:-1], consignes)
            except Exception as e:  # noqa: BLE001 - une question ratée ne doit pas arrêter l'examen
                texte, cartes, fautes = "", [], [f"erreur {type(e).__name__} : {e}"]
            finally:
                conv.close()
            s = time.time() - t0
            bilan.append(dict(q=q["tours"], famille=q["famille"], boite=nom, fautes=fautes, texte=texte, cartes=cartes,
                              etapes=etapes, secondes=round(s, 1), trace=tout))
            print(f"{'OK ' if not fautes else 'NON'} [{q['famille']}] {' / '.join(q['tours'])} ({s:.0f} s)"
                  + (f"\n     {' ; '.join(fautes)}" if fautes else "")
                  + f"\n     {texte[:600]!r}" + (f"\n     cartes : {json.dumps(cartes, ensure_ascii=False)}" if cartes else ""), flush=True)
            (sortie / "examen.json").write_text(json.dumps(dict(nom=o.nom, reponses=bilan), ensure_ascii=False, indent=1), encoding="utf-8")
    moteur.close()
    md = [f"# Examen : {o.nom}", "", f"**{sum(not b['fautes'] for b in bilan)}/{len(bilan)}** bonnes réponses", "", "| Famille | Note |", "|---|---|"]
    for f in dict.fromkeys(b["famille"] for b in bilan):
        l = [b for b in bilan if b["famille"] == f]
        md.append(f"| {f} | {sum(not b['fautes'] for b in l)}/{len(l)} |")
    (sortie / "examen.md").write_text("\n".join(md) + "\n", encoding="utf-8")
    print("\n" + "\n".join(md))


if __name__ == "__main__":
    main()
