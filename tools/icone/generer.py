"""Écrit l'icône dans l'appli (vecteurs) et des aperçus SVG. Usage : generer.py apercu <dossier> | generer.py appli <nom>."""
import pathlib, sys

from dessins import TOUS, rond

RACINE = pathlib.Path(__file__).resolve().parents[2]


def svg_calques(calques, pre):
    defs, corps = [], []
    for i, (d, f, o) in enumerate(calques):
        if isinstance(f, tuple):
            x1, y1, x2, y2, arrets = f[1:]
            stops = "".join(f'<stop offset="{p}" stop-color="{c}"/>' for p, c in arrets)
            defs.append(f'<linearGradient id="{pre}{i}" gradientUnits="userSpaceOnUse" x1="{x1}" y1="{y1}" x2="{x2}" y2="{y2}">{stops}</linearGradient>')
            f = f"url(#{pre}{i})"
        corps.append(f'<path d="{d}" fill="{f}" fill-opacity="{o}"/>')
    return f"<defs>{''.join(defs)}</defs>{''.join(corps)}"


def svg(nom, vue="18 18 72 72"):
    t = TOUS[nom]
    return f'<svg xmlns="http://www.w3.org/2000/svg" viewBox="{vue}">{svg_calques(t["fond"] + t["avant"], nom)}</svg>'


def vecteur(calques, rond_seul=False):
    """rond_seul : la pastille ronde de 72 au centre, pour montrer le logo dans l'appli."""
    o, t = (18, 72) if rond_seul else (0, 108)
    s = ['<!-- Dessin généré par tools/icone/generer.py : modifier tools/icone/dessins.py. -->', '<vector xmlns:android="http://schemas.android.com/apk/res/android"',
         '    xmlns:aapt="http://schemas.android.com/aapt"',
         '    android:width="108dp"', '    android:height="108dp"',
         f'    android:viewportWidth="{t}"', f'    android:viewportHeight="{t}"', '    >']
    if o:
        s.append(f'    <group android:translateX="{-o}" android:translateY="{-o}">')
        s.append(f'        <clip-path android:pathData="{rond(54, 54, 36)}" />')
    for d, f, a in calques:
        s += ['    <path', f'        android:pathData="{d}"']
        if a != 1:
            s.append(f'        android:fillAlpha="{a}"')
        if isinstance(f, str):
            s += [f'        android:fillColor="{f}"', '        />']
            continue
        x1, y1, x2, y2, arrets = f[1:]
        s += ['        >', '        <aapt:attr name="android:fillColor">', '            <gradient',
              '                android:type="linear"',
              f'                android:startX="{x1}"', f'                android:startY="{y1}"',
              f'                android:endX="{x2}"', f'                android:endY="{y2}"', '                >']
        s += [f'                <item android:offset="{p}" android:color="{c}" />' for p, c in arrets]
        s += ['            </gradient>', '        </aapt:attr>', '    </path>']
    if o:
        s.append('    </group>')
    return "\n".join(s + ['</vector>', ''])


if __name__ == "__main__":
    if sys.argv[1] == "apercu":
        for n in TOUS:
            pathlib.Path(sys.argv[2], n + ".svg").write_text(svg(n))
    else:
        t = TOUS[sys.argv[2]]
        calques = t["fond"] + t["avant"]
        for v in ("main", "debug"):
            d = RACINE / "app-thunderbird/src" / v / "res/drawable"
            (d / "ic_app_logo.xml").write_text(vecteur(calques, rond_seul=True))
            (d / "ic_app_logo_monochrome.xml").write_text(vecteur(t["mono"]))
        (RACINE / "app-thunderbird/src/main/res/drawable/ic_launcher_dessin.xml").write_text(vecteur(calques))
        (RACINE / "components/ui/bolt/src/commonMain/composeResources/drawable/bolt_thunderbird_logo.xml").write_text(
            vecteur(calques, rond_seul=True))
        (RACINE / "site/icone.svg").write_text(svg(sys.argv[2]).replace("<defs>", '<defs><clipPath id="r"><rect x="18" y="18" width="72" height="72" rx="16"/></clipPath>', 1).replace("</defs>", '</defs><g clip-path="url(#r)">', 1).replace("</svg>", "</g></svg>"))
