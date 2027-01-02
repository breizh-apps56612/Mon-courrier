"""Les consignes de l'Assistant, lues dans le code de l'appli : l'examen et l'entraînement suivent donc l'appli."""
import re
from functools import lru_cache
from pathlib import Path

RACINE = Path(__file__).resolve().parents[2]
CODE = RACINE / "legacy/ui/legacy/src/main/java/com/fsck/k9/ui/messagelist"
LOOK = RACINE / "feature/navigation/drawer/api/src/main/kotlin/net/thunderbird/feature/navigation/drawer/api/look/Look.kt"
CATEGORIES = ["Colis", "Banque et factures", "Services et comptes", "Réseaux sociaux", "Promos", "Personnes"]


@lru_cache
def _lire(nom):
    return (CODE / nom).read_text(encoding="utf-8")


def _bloc(texte, debut):
    """Le texte entre triples guillemets qui suit [debut]."""
    a = texte.index('"""', texte.index(debut)) + 3
    return texte[a:texte.index('"""', a)]


def _sans_retrait(bloc):
    lignes = bloc.split("\n")
    lignes = lignes[0 if lignes[0].strip() else 1:len(lignes) if lignes[-1].strip() else -1]
    n = min(len(l) - len(l.lstrip()) for l in lignes if l.strip())
    return "\n".join(l[n:] for l in lignes)


def _sans_marge(bloc):
    return "\n".join(re.sub(r"^\s*\|", "", l) for l in bloc.strip("\n").split("\n")).rstrip()


@lru_cache
def outils():
    code = _lire("AssistantTools.kt")
    themes = re.findall(r'^    [A-Z][A-Z_0-9]*\(\s*"[^"]+",\s*"([^"]+)"', LOOK.read_text(encoding="utf-8"), re.M)
    ecrans = re.findall(r'^        "(\w+)" to [sS]creen\(', code, re.M)
    if not themes or not ecrans:
        raise SystemExit("Thèmes ou écrans introuvables dans le code : consignes.py est à mettre à jour")
    texte = _sans_marge(_bloc(code, "val prompt ="))
    texte = re.sub(r"\$\{Look\.entries.*?\}\}", lambda _: ", ".join(themes), texte)
    return texte.replace('${screens.keys.joinToString(", ")}', ", ".join(ecrans))


def consignes(resume):
    """[resume] : date, total, non_lus, categories, expediteurs, recents, regles (textes déjà écrits)."""
    t = _sans_retrait(_bloc(_lire("AssistantPrompt.kt"), "return \"\"\""))
    for avant, apres in {
        "AUTRES_FONCTIONS": outils(),
        "$categories": ", ".join(CATEGORIES),
        "$today": resume["date"],
        "${mails.size}": str(resume["total"]),
        "${mails.count { !it.isRead }}": str(resume["non_lus"]),
        "$perCategory": resume["categories"],
        "$senders": resume["expediteurs"],
        "$recent": resume["recents"],
        '${rulesText.take(800).ifBlank { "(aucune)" }}': resume.get("regles") or "(aucune)",
    }.items():
        t = t.replace(avant, apres)
    reste = re.findall(r"\$\{[^}]*\}+|\$[a-z]\w+", t)
    if reste:
        raise SystemExit(f"Les consignes de l'appli ont changé, consignes.py est à mettre à jour : {reste}")
    return t


def suite(question, derniere=False):
    """Ce que l'appli ajoute après le résultat d'une recherche (AssistantBrain.nextStep)."""
    code = _lire("AssistantBrain.kt")
    corps = _sans_marge(_bloc(code, "private fun nextStep")).replace("$question", question).lstrip()
    if derniere:
        return corps
    morceaux = code[code.index("const val MORE_TOOLS"):].split("\n\n")[0].split("private val")[0]
    return "".join(re.findall(r'"([^"]*)"', morceaux)).replace("\\n", "\n") + corps


if __name__ == "__main__":
    print(consignes(dict(date="jeudi 31 décembre 2026", total=0, non_lus=0, categories="", expediteurs="", recents="")))
    print("-----\n" + suite("Bonjour ?"))
