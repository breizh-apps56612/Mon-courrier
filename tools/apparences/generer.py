#!/usr/bin/env python3
"""Fabrique les couleurs et les styles des apparences ajoutées après Casiers et Un par un.

  python3 tools/apparences/generer.py

Une seule source, les tableaux ci-dessous. Écrit LookPalettesMore.kt, LookStylesMore.kt, look_more_themes.xml (clair et
sombre), look_more_skin.xml et les familles de polices, et refuse une couleur de texte trop peu lisible (contraste 4,5).
La forme des écrans XML est recopiée de Casiers (angles droits) ou d'Un par un (angles ronds) dans look_skin.xml.
"""
import re
import sys
from pathlib import Path

RACINE = Path(__file__).resolve().parents[2]
RES = RACINE / "app-thunderbird/src/main/res"
LOOK = RACINE / "feature/navigation/drawer/api/src/main/kotlin/net/thunderbird/feature/navigation/drawer/api/look"
STYLES = RACINE / "app-thunderbird/src/main/kotlin/net/thunderbird/android/provider/LookStylesMore.kt"

# nom Kotlin : (clé enregistrée, nom des styles XML, police, forme recopiée)
APPARENCES = {
    "PAYSAGE": ("paysage", "Paysage", "albert_sans", "UnParUn"),
    "CADRAN": ("cadran", "Cadran", "red_hat_display", "UnParUn"),
    "MOSAIQUE": ("mosaique", "Mosaique", "lexend", "UnParUn"),
}
CHAMPS = ["bg", "card", "fill", "panel", "ink", "soft", "hair", "rule", "accent", "onAccent", "primary", "onPrimary",
          "night", "onNight", "nightLine", "back1", "back2"]
CATEGORIES = ["PEOPLE", "BANK", "PARCELS", "SERVICES", "SOCIAL", "PROMO"]

SOLEIL = "7A2430/FFFFFF F2B24C/331D00 E4713A/2B0B00 7CC0A0/062A20 28607F/FFFFFF FFD34E/2B2200"
RIVAGE = "123C4A/FFFFFF FF8A5C/2E0D00 8FC1C9/06282E 2F7480/FFFFFF 7A3B63/FFFFFF F7C6C7/3B1B2E"
ROSE = "C2185B/FFFFFF 2B5FD9/FFFFFF FF7A2F/2E1000 1C7C54/FFFFFF 6B3FA0/FFFFFF FFC93C/2E2000"
MENTHE = "0B6B5C/FFFFFF 3A4FC4/FFFFFF FF8A4A/2E1000 9A2F6B/FFFFFF 5D3FA0/FFFFFF FFD24D/2E2000"
VIOLET = "FFB59E/33100A FFD84D/2B2000 A8E6CF/06301F 9CCBFF/06223F F5A8D8/3A0A2A D9D2F0/1C1730"
SORBET = "FF9FB8/3A0616 FFC247/2B1A00 C6EF6A/1D2A00 8FE0F0/05303A E0B8FF/2A0A45 D5DEEE/10203A"

# (apparence, clé, nom, clair, sombre) ; clair et sombre : les champs dans l'ordre, puis les catégories, puis le décor.
# Décor du Paysage : les collines, de la plus lointaine à la plus proche (la cinquième ne sert qu'au menu, la dernière
# est la couleur de la barre du bas). Décor de La mosaïque : la grande tuile et son second bouton. Le cadran n'en a pas.
PALETTES = [
    ("PAYSAGE", "plein_soleil", "Plein soleil",
     ("BFE4F5 FFFFFF E3F3FB FFFFFF 0F2B3D 28495C A5CFE2 A5CFE2 FFD34E 2B2200 0F2B3D FFFFFF 7A2430 FFFFFF 94404C A9D6C5 7CC0A0",
      SOLEIL, "A9D6C5/0B2F2A 7CC0A0/062A20 F2B24C/331D00 E4713A/2B0B00 B8403A/FFFFFF 7A2430/FFFFFF"),
     ("141B3C 202A54 202A54 202A54 F3F0FF C3C6E6 36427A 36427A F6E7B8 2B2200 F6E7B8 2B2200 451738 FFFFFF 63305A 2A3566 1B2448",
      SOLEIL, "3A4680/FFFFFF 4B3F86/FFFFFF 633A7C/FFFFFF 7A2F62/FFFFFF 5E214D/FFFFFF 451738/FFFFFF")),
    ("PAYSAGE", "rivage", "Rivage",
     ("FFE3CF FFFFFF FFF3EA FFFFFF 3B1B2E 6A4055 EFC4AE EFC4AE FF8A5C 2E0D00 3B1B2E FFFFFF 123C4A FFFFFF 2C5A69 F7C6C7 E79AA8",
      RIVAGE, "F7C6C7/3B1B2E E79AA8/34101E 8FC1C9/06282E 2F7480/FFFFFF 1F5A68/FFFFFF 123C4A/FFFFFF"),
     ("0B2030 17344A 17344A 17344A EAF6FA A9C6D2 28506A 28506A FFD9B8 2E1400 FFD9B8 2E1400 3A2148 FFFFFF 55386A 1F4358 14303F",
      RIVAGE, "1F4A5E/FFFFFF 245A66/FFFFFF 2C5F5A/FFFFFF 4A4F7A/FFFFFF 4D3560/FFFFFF 3A2148/FFFFFF")),
    ("CADRAN", "rose", "Rose",
     ("FFD9E5 FFFFFF FFEDF3 FFFFFF 3D0A22 7A2F50 F3AEC5 F3AEC5 FF7A2F 2E1000 C2185B FFFFFF 3D0A22 FFE9F1 6A2A48 F9C4D5 F3AEC5", ROSE, ""),
     ("1D0714 33101F 33101F 33101F FFE9F1 DDA9BF 4A1A33 4A1A33 FF9A5C 2E1000 FF8FB8 3D0A22 12040C FFE9F1 3A1228 3A1228 4A1A33", ROSE, "")),
    ("CADRAN", "menthe", "Menthe",
     ("CFF0E2 FFFFFF E8F8F1 FFFFFF 0B2E2A 2F5C54 9CD9C4 9CD9C4 FF8A4A 2E1000 0B6B5C FFFFFF 0B2E2A E2F7F0 2F5C54 BCE6D6 9CD9C4", MENTHE, ""),
     ("061C19 0F302B 0F302B 0F302B E2F7F0 9CC9BC 1D4A42 1D4A42 FFA36B 2E1000 7FE0C4 06302A 03110F E2F7F0 14382F 14382F 1D4A42", MENTHE, "")),
    ("MOSAIQUE", "violette", "Violette",
     ("F1EEF8 FFFFFF F1EEF8 FFFFFF 1C1730 554F6B D5CFE8 D5CFE8 6A45E8 FFFFFF 6A45E8 FFFFFF FFFFFF 1C1730 E4DFF3 E4DFF3 D5CFE8",
      VIOLET, "6A45E8/FFFFFF 4E2CC4/FFFFFF"),
     ("15131C 2C2840 2C2840 2C2840 FFFFFF C9C5D8 453F61 453F61 FFD84D 2B2000 FFD84D 2B2000 211E2C FFFFFF 3A3554 2C2840 211E2C",
      VIOLET, "6A45E8/FFFFFF 4E2CC4/FFFFFF")),
    ("MOSAIQUE", "sorbet", "Sorbet",
     ("EAF1FA FFFFFF EAF1FA FFFFFF 10203A 46587A CBD8EA CBD8EA 0F5BD7 FFFFFF 0F5BD7 FFFFFF FFFFFF 10203A DCE6F4 DCE6F4 CBD8EA",
      SORBET, "0F5BD7/FFFFFF 0A429F/FFFFFF"),
     ("0C1420 1E2B40 1E2B40 1E2B40 FFFFFF B5C3D8 354766 354766 FFC247 2B1A00 FFC247 2B1A00 152031 FFFFFF 2B3B56 1E2B40 152031",
      SORBET, "0F5BD7/FFFFFF 0A429F/FFFFFF")),
]


def lire(texte):
    simples, categories, scene = texte
    champs = dict(zip(CHAMPS, simples.split(), strict=True))
    paires = dict(zip(CATEGORIES, (p.split("/") for p in categories.split()), strict=True))
    return champs, paires, [p.split("/") for p in scene.split()]


def contraste(a, b):
    def lum(h):
        v = [int(h[i:i + 2], 16) / 255 for i in (0, 2, 4)]
        v = [x / 12.92 if x <= 0.03928 else ((x + 0.055) / 1.055) ** 2.4 for x in v]
        return 0.2126 * v[0] + 0.7152 * v[1] + 0.0722 * v[2]
    x, y = sorted((lum(a), lum(b)), reverse=True)
    return (x + 0.05) / (y + 0.05)


def verifier(nom, mode, c, paires, scene):
    textes = [("ink", "bg"), ("ink", "card"), ("ink", "fill"), ("ink", "panel"), ("soft", "bg"), ("soft", "card"),
              ("soft", "fill"), ("onAccent", "accent"), ("onPrimary", "primary"), ("onNight", "night"),
              ("onNight", "nightLine")]
    textes.append(("accent", "night"))  # l'onglet choisi de la barre du bas
    if nom[0] == "CADRAN":
        textes.append(("soft", "back1"))  # les jours sans rien
    essais = [(f"{a} sur {b}", c[a], c[b]) for a, b in textes]
    essais += [(cle, *p) for cle, p in paires.items()] + [(f"décor {i}", *p) for i, p in enumerate(scene)]
    # L'onglet choisi est une icône avec un mot en gras : 3 suffit.
    return [f"{nom} {mode} {quoi} : {contraste(a, b):.1f}" for quoi, a, b in essais
            if contraste(a, b) < (3 if quoi == "accent sur night" else 4.5)]


def kotlin_couleurs(mode, c, paires, scene):
    lignes = [f"        {mode} = LookColors(", f"            isDark = {'true' if mode == 'dark' else 'false'},"]
    lignes += [f"            {k} = Color(0xFF{v})," for k, v in c.items()]
    lignes.append("            categories = mapOf(")
    lignes += [f'                "{k}" to LookPair(Color(0xFF{a}), Color(0xFF{b})),' for k, (a, b) in paires.items()]
    lignes.append("            ),")
    if scene:
        lignes.append("            scene = listOf(")
        lignes += [f"                LookPair(Color(0xFF{a}), Color(0xFF{b}))," for a, b in scene]
        lignes.append("            ),")
    return lignes + ["        ),"]


def xml_couleurs(nom, mode, base, c, carre):
    paires = [
        ("colorPrimary", "primary"), ("colorOnPrimary", "onPrimary"), ("colorPrimaryContainer", "primary"),
        ("colorOnPrimaryContainer", "onPrimary"), ("colorSecondary", "primary"), ("colorOnSecondary", "onPrimary"),
        ("colorSecondaryContainer", "accent"), ("colorOnSecondaryContainer", "onAccent"), ("colorTertiary", "primary"),
        ("colorOnTertiary", "onPrimary"), ("colorTertiaryContainer", "accent"), ("colorOnTertiaryContainer", "onAccent"),
        ("colorSurfaceDim", "bg"), ("colorSurface", "bg"), ("colorSurfaceBright", "card"), ("colorOnSurface", "ink"),
        ("colorOnSurfaceVariant", "soft"), ("colorSurfaceContainerLowest", "bg"), ("colorSurfaceContainerLow", "panel"),
        ("colorSurfaceContainer", "panel" if carre else "bg"), ("colorSurfaceContainerHigh", "panel"),
        ("colorSurfaceContainerHighest", "back1"), ("colorSurfaceInverse", "night"), ("colorOnSurfaceInverse", "onNight"),
        ("colorPrimaryInverse", "accent"), ("colorOutline", "soft"), ("colorOutlineVariant", "hair"),
        ("android:colorBackground", "bg"), ("colorOnBackground", "ink"), ("colorSurfaceVariant", "back1"), ("lookRule", "rule"),
    ]
    lignes = [f'    <style name="{nom}.{mode}" parent="{base}.{mode}">']
    return lignes + [f'        <item name="{a}">#{c[k]}</item>' for a, k in paires] + ["    </style>", ""]


TRANSPARENT = """        <item name="android:windowBackground">@android:color/transparent</item>
        <item name="android:colorBackgroundCacheHint">@null</item>
        <item name="android:windowIsTranslucent">true</item>
        <item name="android:windowNoTitle">true</item>
        <item name="windowNoTitle">true</item>
        <item name="android:windowContentOverlay">@null</item>
        <item name="android:windowAnimationStyle">@android:style/Animation.Translucent</item>
    </style>
"""
EN_TETE = '<?xml version="1.0" encoding="utf-8"?>\n<!-- Mon Courrier : fabriqué par tools/apparences/generer.py, ne pas modifier à la main. -->\n'


def main():
    faibles = []
    kt = ["package net.thunderbird.feature.navigation.drawer.api.look", "", "import androidx.compose.ui.graphics.Color", "",
          "/** The colour sets of the looks added in December 2026. Written by tools/apparences/generer.py. */",
          '@Suppress("MagicNumber")', "internal val lookPalettesMore: List<LookPalette> = listOf("]
    styles = ["package net.thunderbird.android.provider", "", "import net.thunderbird.android.R", "",
              "/** The XML styles of the looks added in December 2026. Written by tools/apparences/generer.py. */",
              "internal val stylesMore = mapOf("]
    clair, nuit = [], []
    for look, cle, label, light, dark in PALETTES:
        cle_look, style, _, forme = APPARENCES[look]
        nom = f"Theme.Thunderbird.Look.{style}.{''.join(m.capitalize() for m in cle.split('_'))}"
        kt += ["    LookPalette(", f"        look = Look.{look},", f'        key = "{cle}",', f'        label = "{label}",']
        for mode, texte in (("light", light), ("dark", dark)):
            c, paires, scene = lire(texte)
            faibles += verifier((look, cle), mode, c, paires, scene)
            kt += kotlin_couleurs(mode, c, paires, scene)
            clair += xml_couleurs(nom, mode.capitalize(), f"Theme.Thunderbird.Look{style}", c, forme == "Casiers")
        kt.append("    ),")
        clair += [f'    <style name="{nom}" parent="{nom}.Light" />', f'    <style name="{nom}.Translucent" parent="{nom}">', TRANSPARENT]
        nuit.append(f'    <style name="{nom}" parent="{nom}.Dark" />')
        r = "R.style." + nom.replace(".", "_")
        styles += [f'    "{cle_look}/{cle}" to LookStyles(', f"        dayNight = {r},", f"        light = {r}_Light,",
                   f"        dark = {r}_Dark,", f"        translucent = {r}_Translucent,", "    ),"]
    if faibles:
        sys.exit("Texte trop peu lisible :\n" + "\n".join(faibles))
    (LOOK / "LookPalettesMore.kt").write_text("\n".join(kt + [")", ""]))
    STYLES.write_text("\n".join(styles + [")", ""]))
    (RES / "values/look_more_themes.xml").write_text(EN_TETE + "<resources>\n" + "\n".join(clair) + "</resources>\n")
    (RES / "values-night/look_more_themes.xml").write_text(EN_TETE + "<resources>\n" + "\n".join(nuit) + "\n</resources>\n")

    # La forme : les blocs de look_skin.xml, avec une autre police.
    skin = (RES / "values/look_skin.xml").read_text()
    casiers, unparun = skin.split("<!-- Casiers -->")[1].split("<!-- UnParUn -->")
    formes = {"Casiers": (casiers, "look_casiers"), "UnParUn": (unparun.split("</resources>")[0], "look_un_par_un")}
    blocs = []
    for _, (cle, style, police, forme) in APPARENCES.items():
        bloc, ancienne = formes[forme]
        blocs.append(f"    <!-- {style} -->" + bloc.replace(f"Look{forme}", f"Look{style}").replace(f"@font/{ancienne}", f"@font/look_{cle}").rstrip())
        base, tt = {"Casiers": ("look_casiers", "bricolage_grotesque"), "UnParUn": ("look_un_par_un", "schibsted_grotesk")}[forme]
        texte = (RES / f"font/{base}.xml").read_text().replace(f"navigation_drawer_{tt}", f"navigation_drawer_{police}")
        (RES / f"font/look_{cle}.xml").write_text(texte)
    (RES / "values/look_more_skin.xml").write_text(EN_TETE + "<resources>\n" + "\n\n".join(blocs) + "\n</resources>\n")


if __name__ == "__main__":
    main()
