#!/usr/bin/env python3
"""Carte « fichier modifié → zones à tester » du banc de test ciblé.

Usage : python3 tools/tests/zones.py < liste_des_fichiers   (un chemin par ligne)
Écrit sur la sortie : « zones=socle,tri,… » puis « raison=… » (lisible par GitHub Actions).
Aucune zone (zones=) : rien à tester (documentation seule, workflows de livraison…).

Le socle (installation, lancement, compte démo, boîte de réception, menu, thème sombre, aucun plantage)
est toujours vérifié dès qu'une zone est testée. Pour ajouter une fonction : sa ligne ici, et son test
dans tools/tests/cibles.py, dans la fonction de sa zone.
"""
import re
import sys

TOUTES = ["socle", "suppression", "tri", "lecture", "ia", "assistant", "outils", "themes", "widget"]
# « autotest » (20 questions pièges, ~30 min) : seulement quand l'assistant lui-même change, et chaque nuit.
# « chiffres » : seulement les questions dont la bonne réponse est connue, quelques minutes.
ORDRE = TOUTES + ["autotest", "chiffres"]

ML = r"legacy/ui/legacy/src/main/java/com/fsck/k9/ui/messagelist/"

# Fichiers sans effet sur l'appli : ne lancent rien.
RIEN = [
    r".*\.md$", r"^docs/", r"^images/", r"^LICENSE", r"^NOTICE$", r"^\.github/ISSUE_TEMPLATE/",
    r"^\.github/workflows/(build-apk|thunderbird-correctifs|veille)\.yml$", r"^\.github/dependabot",
    r"^site/", r"^tools/apparences/", r"^tools/modele/", r"^tools/emulateur/", r"^tools/banc/explorateur\.py$", r"^tools/banc/histogramme_hprof\.py$", r"^tools/banc/ecran[-_]direct", r"^tools/banc/LISEZMOI",
    r"^tools/tests/(continu\.sh|direct\.py|compte_imap\.py|serveur_mails\.py|mon-courrier\.toml|ma_boite\.py|approfondi\.py|feuille\.py|feuille\.sh|nuit\.py|nuit/declencheur\.txt|stress\.py|stress/examen\.json)$",
    r"^\.github/workflows/(banc-continu|feuille|nuit-approfondie|modele)\.yml$",
]

# Premier motif qui correspond = zones de ce fichier.
CARTE = [
    (r"^tools/tests/|^tools/banc/|^\.github/workflows/tests\.yml$", TOUTES),  # le banc lui-même : tout revérifier
    (ML + r"(Assistant[^/]*|ActionJournal|InstantAnswers)\.kt$", ["assistant", "ia", "autotest"]),
    (ML + r"(AttachmentSearch|AttachmentFiles|File[^/]*|DocumentReader)\.kt$", ["assistant", "outils"]),
    (ML + r"(MailAi|AiPower|AiIntroActivity|AiLive[^/]*|AiRegister[^/]*|AiMeasure[^/]*|AiWork|ModelDownloadService|MailSummaryDialog|ConversationDigest|Conversations|WritingHelp|WritingRules|QuickReplyDialog|WritingStyle|StyleProfile)\.kt$", ["ia", "lecture"]),
    (ML + r"(MailInsight|MailReport|InsightRules|InsightView|SendRules|SendCheck)\.kt$", ["lecture", "ia"]),
    (ML + r"(MailPromises|PromiseRules|AiHome|TimeRules|MailStories|StoryRules|DayPlan|DayRules|CodeRules|Heralds|Contract[^/]*|LifeFolder[^/]*|FolderRules|Drawer[^/]*|MailCards|CardRules)\.kt$", ["outils", "themes", "ia"]),
    (ML + r"AutoDelete[^/]*\.kt$", ["suppression"]),
    (ML + r"DeferredTrash\.kt$", ["suppression", "tri"]),
    (ML + r"(MailLessons|NightSort)\.kt$", ["tri", "ia"]),
    (ML + r"Scam[^/]*\.kt$", ["lecture", "tri"]),
    (ML + r"LiveSync[^/]*\.kt$", ["outils"]),
    (r"^backend/(api|imap)/|^legacy/core/src/main/java/com/fsck/k9/controller/push/", ["socle"]),
    (ML + r"(SmartSearch|Later|AttachmentsActivity|SettingsBackup|Unsubscribe[^/]*|TourActivity|FirstRun|ToolsActivity|SmartNotifications|MonCourrierUi|BancDump|LearningSection|MorningBrief|MailTodo|TodoRules|TodoActivity)\.kt$",
     ["outils"]),
    (ML + r"(MailSorting|SortSigns|PersonSigns|SenderMemory|SenderSortDialog|DeferredTrash|CleanupActivity|MessageList[^/]*|item/[^/]*)\.(kt|java)$", ["tri"]),
    (r"legacy/ui/legacy/src/main/java/com/fsck/k9/ui/messageview/|res/menu/message_view", ["lecture"]),
    (r"legacy/ui/legacy/src/main/java/com/fsck/k9/activity/MessageCompose", ["lecture", "outils"]),
    (ML + r"Look[^/]*\.kt$|/look/[^/]*$|LookMenu\.kt$|look_[^/]*\.xml$|LookBoltTheme\.kt$|LookContextWrapper\.kt$|/res/drawable-mcc99", ["themes"]),
    (r"^feature/navigation/drawer/", ["socle", "outils", "themes"]),
    (r"^feature/widget/", ["widget", "themes"]),
    (r"^legacy/ui/legacy/src/main/res/values[^/]*/strings\.xml$", ["tri", "lecture", "outils"]),
    (r"^backend/demo/", ["tri", "lecture", "outils"]),
    (r"^legacy/core/src/main/java/com/fsck/k9/notification/", ["outils"]),
]


def zones_de(fichier):
    if any(re.search(m, fichier) for m in RIEN):
        return [], "sans effet sur l'appli"
    for motif, zones in CARTE:
        if re.search(motif, fichier):
            return zones, motif
    return TOUTES, "hors carte : tout"


def main():
    fichiers = [l.strip() for l in sys.stdin if l.strip()]
    choisies, raisons = set(), []
    for f in fichiers:
        zones, _ = zones_de(f)
        if zones:
            raisons.append(f"{f.rsplit('/', 1)[-1]} → {'+'.join(zones)}")
        choisies.update(zones)
    if choisies:
        choisies.add("socle")
    ordre = [z for z in ORDRE if z in choisies]
    print("zones=" + ",".join(ordre))
    resume = "; ".join(raisons[:12]) + (f"; … (+{len(raisons) - 12})" if len(raisons) > 12 else "")
    print("raison=" + (resume or f"{len(fichiers)} fichier(s), aucun ne touche l'appli"))


if __name__ == "__main__":
    main()
