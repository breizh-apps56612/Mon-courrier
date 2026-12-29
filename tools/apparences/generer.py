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
    "JOURNAL": ("journal", "Journal", "besley", "Casiers"),
    "ARRIVEES": ("arrivees", "Arrivees", "sofia_sans_condensed", "Casiers"),
    "FIL": ("fil_du_jour", "Fil", "familjen_grotesk", "UnParUn"),
    "BULLES": ("bulles", "Bulles", "gabarito", "UnParUn"),
    "TIMBRES": ("timbres", "Timbres", "piazzolla", "Casiers"),
}
CHAMPS = ["bg", "card", "fill", "panel", "ink", "soft", "hair", "rule", "accent", "onAccent", "primary", "onPrimary",
          "night", "onNight", "nightLine", "back1", "back2"]
CATEGORIES = ["PEOPLE", "BANK", "PARCELS", "SERVICES", "SOCIAL", "PROMO"]
B = "FFFFFF"

GARE = "C8321F/FFFFFF FFD23F/1F1800 1F6BB0/FFFFFF 7A4FA3/FFFFFF F2A3BF/2A0A18 F08A24/2A1400"
TAILLE_DOUCE = "8C1D40/FFFFFF 1F5B4A/FFFFFF 875411/FFFFFF 2B4A86/FFFFFF 5D3A7E/FFFFFF B8432A/FFFFFF"
AVION = "C2182B/FFFFFF 12407F/FFFFFF 0B6E7D/FFFFFF 44516B/FFFFFF 7B2D6B/FFFFFF F2B632/2A1B00"
AGRUMES = "D3295E/FFFFFF:FF7A1A/2A0E00:1C7C54/FFFFFF:2F5FD0/FFFFFF:7A3FC4/FFFFFF:7FD6F2/04283A".replace(":", " ")
LAGON = "FF7F66/2E0A00 FFD056/2B1D00 0A6A73/FFFFFF 3C4FA8/FFFFFF 9A3B86/FFFFFF C6E86B/1D2600"

# (apparence, clé, nom, clair, sombre) ; clair et sombre : les champs dans l'ordre, puis les catégories, puis les
# moments de la journée (nuit, matin, après-midi, soir) pour le Fil du jour.
PALETTES = [
    ("JOURNAL", "saumon", "Papier saumon",
     ("FBE4D3 FFF1E6 F5D3BC F5D3BC 1F1714 5F4A3F DDB59B 1F1714 9E1B32 FFFFFF 1F1714 FBE4D3 1F1714 FBE4D3 5F4A3F F5D3BC E9BFA3",
      "9E1B32/FFFFFF 1F1714/FBE4D3 7A4A12/FFFFFF 23405C/FFFFFF 5A2E55/FFFFFF E9BFA3/1F1714", ""),
     ("1A1311 281D19 281D19 281D19 F9E3D4 C4A795 463630 F9E3D4 E8889A 2B050D F9E3D4 1A1311 0F0A09 F9E3D4 463630 281D19 463630",
      "8E1A2E/FFFFFF F9E3D4/1A1311 7A4A12/FFFFFF 2F5377/FFFFFF 6B3965/FFFFFF E9BFA3/1F1714", "")),
    ("JOURNAL", "blanc", "Papier blanc",
     ("FFFFFF FFFFFF EDEEF0 EDEEF0 101214 54595F CDD1D6 101214 0A5CA8 FFFFFF 101214 FFFFFF 101214 FFFFFF 54595F EDEEF0 D9DCE0",
      "0A5CA8/FFFFFF 101214/FFFFFF 1D6B45/FFFFFF 5B4A9C/FFFFFF A32A5C/FFFFFF D9DCE0/101214", ""),
     ("121416 1F2225 1F2225 1F2225 F2F3F4 A9AFB6 383D42 F2F3F4 7DB8F0 04203A F2F3F4 121416 0A0B0C F2F3F4 383D42 1F2225 383D42",
      "0A5CA8/FFFFFF F2F3F4/121416 1D6B45/FFFFFF 5B4A9C/FFFFFF A32A5C/FFFFFF 383D42/F2F3F4", "")),
    ("ARRIVEES", "vert", "Vert gare",
     ("F3F8F5 FFFFFF E0EDE6 E0EDE6 0B2A1F 466055 C2D6CB 0E4A35 FFD23F 1F1800 0E4A35 FFFFFF 0E4A35 FFFFFF 2F6B54 E0EDE6 C2D6CB", GARE, ""),
     ("08201A 12332A 12332A 12332A EAF5EF A2BDB0 23493D 23493D FFD23F 1F1800 FFD23F 1F1800 061813 EAF5EF 23493D 12332A 23493D", GARE, "")),
    ("ARRIVEES", "bleu", "Bleu gare",
     ("F3F6FB FFFFFF DFE7F4 DFE7F4 0A1E42 485A7A C1CEE4 113A7D FFE04A 1F1900 113A7D FFFFFF 113A7D FFFFFF 3B62A3 DFE7F4 C1CEE4", GARE, ""),
     ("0A1630 15264A 15264A 15264A EAF0FA A3B3D1 2A4070 2A4070 FFE04A 1F1900 FFE04A 1F1900 060F22 EAF0FA 2A4070 15264A 2A4070", GARE, "")),
    ("FIL", "ciel", "Plein ciel",
     ("EEF4FA FFFFFF EEF4FA FFFFFF 16224A 4D5A80 CBD8E6 CBD8E6 FF8A6B 300C00 1E2A5A FFFFFF 1E2A5A FFFFFF 5463A0 CBD8E6 B3C5D8",
      " ".join(["1E2A5A/FFFFFF"] * 6), "1E2A5A/FFFFFF FFD58F/3A2200 97D3F5/06283D FF8A6B/300C00"),
     ("0C1228 1A2344 1A2344 1A2344 EEF2FB A8B4D3 2E3A64 2E3A64 FF9D82 300C00 FF9D82 300C00 070B1A EEF2FB 2E3A64 1A2344 121A35",
      " ".join(["FF9D82/300C00"] * 6), "20295A/E3E8FF 5E4214/FFE6BD 17506F/D9F1FD 7A2E1E/FFDDD3")),
    ("FIL", "lagune", "Lagune",
     ("E9F5F1 FFFFFF E9F5F1 FFFFFF 0E3433 44625F C3DDD5 C3DDD5 F79AB6 380A1B 124543 FFFFFF 124543 FFFFFF 47807C C3DDD5 A9CCC2",
      " ".join(["124543/FFFFFF"] * 6), "124543/FFFFFF F3E27A/2E2700 7ED9BF/03302A F79AB6/380A1B"),
     ("081D1C 143433 143433 143433 EAF6F3 A1C1BB 265250 265250 F79AB6 380A1B F79AB6 380A1B 041110 EAF6F3 265250 143433 0E2928",
      " ".join(["F79AB6/380A1B"] * 6), "174C49/DDF5F0 554B10/FBF0B4 11604F/D4F7EC 7A2C47/FFDCE7")),
    ("BULLES", "agrumes", "Agrumes",
     ("FFDE59 FFFFFF FFDE59 FFFFFF 2A1B00 5A4300 E8C23A E8C23A D3295E FFFFFF 2A1B00 FFFFFF 2A1B00 FFDE59 7A5F1C F5CC38 E8BC22", AGRUMES, ""),
     ("211700 382900 382900 382900 FFF3CC D6BE7E 574208 574208 FFDE59 2A1B00 FFDE59 2A1B00 120C00 FFF3CC 574208 382900 2C2000", AGRUMES, "")),
    ("BULLES", "lagon", "Lagon",
     ("A9E6DE FFFFFF A9E6DE FFFFFF 06302F 1F5552 84CFC5 84CFC5 FF7F66 2E0A00 06403F FFFFFF 06403F FFFFFF 3B7A77 8FD8CE 78C6BB", LAGON, ""),
     ("05211F 0F3835 0F3835 0F3835 E3F8F5 9CC8C2 1F544F 1F544F FF8F78 2E0A00 FF8F78 2E0A00 021110 E3F8F5 1F544F 0F3835 0A2C2A", LAGON, "")),
    ("TIMBRES", "taille_douce", "Taille-douce",
     ("DEDCE8 FFFFFF EBE9F2 EBE9F2 221C36 565069 C3BFD3 221C36 8C1D40 FFFFFF 3A2E63 FFFFFF 221C36 FFFFFF 565069 EBE9F2 C3BFD3", TAILLE_DOUCE, ""),
     ("15121F 262135 262135 262135 F0EDF8 B4AECB 3C3552 3C3552 F0A3B8 33040F D3C8F5 211642 0C0A13 F0EDF8 3C3552 262135 3C3552", TAILLE_DOUCE, "")),
    ("TIMBRES", "par_avion", "Par avion",
     ("D5E4F2 FFFFFF E8F0F8 E8F0F8 0E2240 45597A B4CADF 0E2240 C2182B FFFFFF 12407F FFFFFF 0E2240 FFFFFF 45597A E8F0F8 B4CADF", AVION, ""),
     ("0B1526 1A2840 1A2840 1A2840 EAF1FA A6B7D1 2F4263 2F4263 FF9AA5 38040A A9CBF5 08234A 060C17 EAF1FA 2F4263 1A2840 2F4263", AVION, "")),
]


def lire(texte):
    simples, categories, moments = texte
    champs = dict(zip(CHAMPS, simples.split(), strict=True))
    paires = dict(zip(CATEGORIES, (p.split("/") for p in categories.split()), strict=True))
    return champs, paires, [p.split("/") for p in moments.split()]


def contraste(a, b):
    def lum(h):
        v = [int(h[i:i + 2], 16) / 255 for i in (0, 2, 4)]
        v = [x / 12.92 if x <= 0.03928 else ((x + 0.055) / 1.055) ** 2.4 for x in v]
        return 0.2126 * v[0] + 0.7152 * v[1] + 0.0722 * v[2]
    x, y = sorted((lum(a), lum(b)), reverse=True)
    return (x + 0.05) / (y + 0.05)


def verifier(nom, mode, c, paires, moments):
    textes = [("ink", "bg"), ("ink", "card"), ("ink", "fill"), ("ink", "panel"), ("soft", "bg"), ("soft", "card"),
              ("soft", "fill"), ("onAccent", "accent"), ("onPrimary", "primary"), ("onNight", "night"),
              ("onNight", "nightLine")]
    if nom[0] in ("FIL", "BULLES", "ARRIVEES"):
        textes.append(("accent", "night"))  # l'onglet choisi, les heures du tableau
    if nom[0] == "JOURNAL":
        textes.append(("accent", "bg"))  # le surtitre
    essais = [(f"{a} sur {b}", c[a], c[b]) for a, b in textes]
    essais += [(cle, *p) for cle, p in paires.items()] + [(f"moment {i}", *p) for i, p in enumerate(moments)]
    # L'onglet choisi du Fil et des Bulles est une icône avec un mot en gras : 3 suffit.
    return [f"{nom} {mode} {quoi} : {contraste(a, b):.1f}" for quoi, a, b in essais
            if contraste(a, b) < (3 if quoi == "accent sur night" else 4.5)]


def kotlin_couleurs(mode, c, paires, moments):
    lignes = [f"        {mode} = LookColors(", f"            isDark = {'true' if mode == 'dark' else 'false'},"]
    lignes += [f"            {k} = Color(0xFF{v})," for k, v in c.items()]
    lignes.append("            categories = mapOf(")
    lignes += [f'                "{k}" to LookPair(Color(0xFF{a}), Color(0xFF{b})),' for k, (a, b) in paires.items()]
    lignes.append("            ),")
    if moments:
        lignes.append("            moments = listOf(")
        lignes += [f"                LookPair(Color(0xFF{a}), Color(0xFF{b}))," for a, b in moments]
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
            c, paires, moments = lire(texte)
            faibles += verifier((look, cle), mode, c, paires, moments)
            kt += kotlin_couleurs(mode, c, paires, moments)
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
