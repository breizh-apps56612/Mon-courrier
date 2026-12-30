#!/usr/bin/env python3
"""Fabrique les couleurs et les styles des apparences ajoutées après Casiers et Un par un.

  python3 tools/apparences/generer.py

Une seule source, les tableaux ci-dessous. Écrit LookPalettesMore.kt, LookStylesMore.kt, look_more_themes.xml (clair et
sombre), look_more_skin.xml, les familles de polices, les figures et les plis de L'origami, et refuse une couleur de texte trop peu lisible (contraste 4,5).
La forme des écrans XML est recopiée de Casiers (angles droits) ou d'Un par un (angles ronds) dans look_skin.xml.
"""
import re
import sys
from pathlib import Path

RACINE = Path(__file__).resolve().parents[2]
RES = RACINE / "app-thunderbird/src/main/res"
LOOK = RACINE / "feature/navigation/drawer/api/src/main/kotlin/net/thunderbird/feature/navigation/drawer/api/look"
WIDGET = RACINE / "feature/widget/message-list-glance/src/main/res/drawable"
STYLES = RACINE / "app-thunderbird/src/main/kotlin/net/thunderbird/android/provider/LookStylesMore.kt"

# nom Kotlin : (clé enregistrée, nom des styles XML, police, forme recopiée)
APPARENCES = {
    "PAYSAGE": ("paysage", "Paysage", "albert_sans", "UnParUn"),
    "CADRAN": ("cadran", "Cadran", "red_hat_display", "UnParUn"),
    "MOSAIQUE": ("mosaique", "Mosaique", "lexend", "UnParUn"),
    "ORIGAMI": ("origami", "Origami", "kumbh_sans", "Origami"),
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

PAPIER = "D23B22/FFFFFF F7BE38/14243A 2B3A8C/FFFFFF 0C6F6E/FFFFFF F7B3C8/14243A F4E3A1/3A2A00"
# L'origami : l'ombre de chaque papier, dans l'ordre de foldKeys (LookFold.kt).
OMBRES = "AC2C17/FFFFFF 1F2B6C/FFFFFF DDA01E/14243A 085453/FFFFFF E58FAC/14243A E3CC78/3A2A00"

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
    ("ORIGAMI", "papiers", "Papiers de couleur",
     ("BDE7DC FFFFFF D9F1EA FFFFFF 14243A 2F4A57 9CD0C3 9CD0C3 D23B22 FFFFFF 2B3A8C FFFFFF 14243A FFFFFF 2F4A57 D9F1EA 9FD8CA",
      PAPIER, OMBRES),
     ("11222E 1D3442 263C4B 1D3442 FFFFFF C4D6DC 35505F 35505F D23B22 FFFFFF F7BE38 14243A 0B1821 FFFFFF 263C4B 263C4B 35505F",
      PAPIER, OMBRES)),
]

# Les figures de L'origami, dans un carré de 100 : (points, clarté du papier). Dessinées dans l'appli et sur le widget.
FACES = {"a": "FFFFFF", "b": "DDE4EE", "c": "B4C0D3", "n": "14243A"}
FIGURES = {
    "CRANE": "6,26 30,46 40,40 b|6,26 2,32 14,33 c|30,46 58,4 62,52 a|62,52 58,4 78,38 b|30,46 62,52 50,74 c|62,52 98,22 70,60 a|50,74 62,52 70,60 b",
    "BOAT": "4,56 96,56 78,80 22,80 a|22,80 50,56 78,80 c|50,10 50,54 20,54 b|50,10 50,54 80,54 a",
    "PLANE": "2,46 98,10 40,58 a|98,10 40,58 46,84 c|98,10 46,84 58,62 b|98,10 58,62 80,72 a",
    "BOX": "50,16 92,34 50,52 8,34 b|8,34 50,52 50,92 8,72 a|92,34 50,52 50,92 92,72 c|30,25 40,21 82,39 72,43 a",
    "FOX": "8,8 42,36 12,50 b|92,8 58,36 88,50 c|42,36 58,36 50,86 a|12,50 42,36 50,86 a|88,50 58,36 50,86 b|42,76 58,76 50,90 n"
           "|27,50 38,52 33,57 n|73,50 62,52 67,57 n",
    "FISH": "4,50 40,22 40,78 a|40,22 72,50 40,50 b|40,78 72,50 40,50 c|72,50 96,28 88,50 a|72,50 96,72 88,50 b",
    "BUTTERFLY": "47,44 4,12 10,52 a|47,44 10,52 34,58 c|47,48 34,58 18,60 b|47,48 18,62 30,88 a|53,44 96,12 90,52 b|53,44 90,52 66,58 c"
                 "|53,48 66,58 82,60 a|53,48 82,62 70,88 b|50,28 54,48 50,78 46,48 n",
    "BOLT": "58,4 22,54 48,54 a|48,54 78,44 40,96 b|58,4 48,54 78,44 c",
}
# Les plis du widget, étirés à sa taille et teintés par lui : la feuille, et sa moitié à l'ombre.
PLIS = {
    "down": ("0,0 100,0 96,100 4,100", "0,0 100,0 96,100"),
    "up": ("4,0 96,0 100,100 0,100", "4,0 96,0 100,100"),
    "left": ("0,0 100,8 100,100 0,100", "100,8 100,100 0,100"),
    "right": ("0,8 100,0 100,100 0,100", "100,0 100,100 0,100"),
}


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


def faces(texte):
    for face in texte.split("|"):
        *points, clarte = face.split()
        yield points, FACES[clarte]


def vecteur(chemins):
    lignes = ['<vector xmlns:android="http://schemas.android.com/apk/res/android"', '    android:width="100dp"',
              '    android:height="100dp"', '    android:viewportWidth="100"', '    android:viewportHeight="100"', "    >"]
    for points, couleur in chemins:
        lignes += ["    <path", f'        android:fillColor="#FF{couleur}"', f'        android:pathData="M{" L".join(points)}z"', "        />"]
    return EN_TETE + "\n".join(lignes + ["</vector>", ""])


def origami():
    """Les figures pliées, pour Compose et pour le widget."""
    kt = ["package net.thunderbird.feature.navigation.drawer.api.look", "",
          "/** The folded figures of L'origami, in a square of 100. Written by tools/apparences/generer.py. */",
          '@Suppress("MagicNumber")', "enum class LookFigure(internal val faces: List<FigureFace>) {"]
    for nom, texte in FIGURES.items():
        kt += [f"    {nom}(", "        listOf("]
        for points, couleur in faces(texte):
            kt.append(f"            FigureFace(0xFF{couleur}, listOf({', '.join(f'{v}f' for p in points for v in p.split(','))})),")
        kt += ["        ),", "    ),"]
        (WIDGET / f"widget_look_figure_{nom.lower()}.xml").write_text(vecteur(faces(texte)))
    (LOOK / "LookFigures.kt").write_text("\n".join(kt + ["}", ""]))
    for nom, (feuille, ombre) in PLIS.items():
        (WIDGET / f"widget_look_fold_{nom}.xml").write_text(vecteur([(feuille.split(), "000000")]))
        (WIDGET / f"widget_look_fold_{nom}_shade.xml").write_text(vecteur([(ombre.split(), "000000")]))


def plier(bloc):
    """La forme d'Un par un, avec le coin du haut plié au lieu des angles ronds, et un rabat en haut des fenêtres."""
    def coin(m):
        taille = 0 if m[1] == "ExtraLarge" else min(int(m[2]), 14)
        return (f'<style name="ShapeAppearance.LookOrigami.{m[1]}" parent="">\n        <item name="cornerFamily">cut</item>\n'
                f'        <item name="cornerSize">0dp</item>\n        <item name="cornerSizeTopRight">{taille}dp</item>')
    bloc = bloc.replace("LookUnParUn", "LookOrigami").replace("look_un_par_un_popup", "look_origami_popup")
    bloc = re.sub(r'<style name="ShapeAppearance\.LookOrigami\.(\w+)" parent="">\s*<item name="cornerFamily">rounded</item>\s*'
                  r'<item name="cornerSize">(\d+)dp</item>', coin, bloc)
    bloc = bloc.replace('<item name="dialogCornerRadius">28dp</item>', '<item name="dialogCornerRadius">0dp</item>')
    titre = '        <item name="materialAlertDialogTitleTextStyle">'
    assert titre in bloc and "rounded" not in bloc
    bloc = bloc.replace(titre, '        <item name="materialAlertDialogTitlePanelStyle">@style/MaterialAlertDialog.LookOrigami.Panel</item>\n' + titre)
    return """
    <style name="MaterialAlertDialog.LookOrigami.Panel" parent="MaterialAlertDialog.Material3.Title.Panel">
        <item name="android:background">@drawable/look_origami_flap</item>
        <item name="android:paddingTop">52dp</item>
    </style>""" + bloc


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
    unparun = unparun.split("</resources>")[0]
    formes = {"Casiers": (casiers, "look_casiers"), "UnParUn": (unparun, "look_un_par_un"), "Origami": (plier(unparun), "look_un_par_un")}
    blocs = []
    for _, (cle, style, police, forme) in APPARENCES.items():
        bloc, ancienne = formes[forme]
        blocs.append(f"    <!-- {style} -->" + bloc.replace(f"Look{forme}", f"Look{style}").replace(f"@font/{ancienne}", f"@font/look_{cle}").rstrip())
        base, tt = {"Casiers": ("look_casiers", "bricolage_grotesque"), "UnParUn": ("look_un_par_un", "schibsted_grotesk")}[
            "Casiers" if forme == "Casiers" else "UnParUn"]
        texte = (RES / f"font/{base}.xml").read_text().replace(f"navigation_drawer_{tt}", f"navigation_drawer_{police}")
        (RES / f"font/look_{cle}.xml").write_text(texte)
    (RES / "values/look_more_skin.xml").write_text(EN_TETE + "<resources>\n" + "\n\n".join(blocs) + "\n</resources>\n")
    origami()


if __name__ == "__main__":
    main()
