"""Dessins de l'icône (toile Android de 108, zone visible : 72 au centre).

Un calque = (tracé, remplissage, opacité). Remplissage : couleur, ("lin", x1, y1, x2, y2, [(pos, couleur)...])
ou ("rad", cx, cy, r, [...]). Couleur : #RRGGBB ou #AARRGGBB.
"""


def rond(cx, cy, r):
    return f"M{cx - r},{cy}a{r},{r} 0 1 0 {2 * r},0a{r},{r} 0 1 0 {-2 * r},0Z"


PLEIN = "M0,0H108V108H0Z"

# L'aube : un soleil se lève d'une enveloppe ouverte.
AUBE = dict(
    fond=[(PLEIN, ("lin", 54, 14, 54, 92, [(0, "#0A3A46"), (0.5, "#0F766E"), (1, "#4FC3A8")]), 1)],
    avant=[
        (rond(54, 48, 31), "#9FF0DC", 0.10),
        (rond(54, 48, 23.5), "#C9F7E6", 0.16),
        ("M31,52L54,69L77,52V74H31Z", "#0A4A4A", 1),
        (rond(54, 48, 16), ("lin", 54, 32, 54, 64, [(0, "#FFE3A0"), (0.5, "#FFB547"), (1, "#F47B3C")]), 1),
        # poche : côtés puis rabat du bas
        ("M31,50.5L56,70L37,79H35A4,4 0 0 1 31,75Z", ("lin", 31, 52, 50, 74, [(0, "#FFFFFF"), (1, "#D5EEE7")]), 1),
        ("M77,50.5L52,70L71,79H73A4,4 0 0 0 77,75Z", ("lin", 77, 52, 58, 74, [(0, "#F3FBF8"), (1, "#BFE3DA")]), 1),
        ("M32.2,77.9L51.2,63.6Q54,61.5 56.8,63.6L75.8,77.9Q74.7,79 73,79H35Q33.3,79 32.2,77.9Z",
         ("lin", 54, 62, 54, 79, [(0, "#FFFFFF"), (1, "#EAF7F3")]), 1),
    ],
    mono=[
        ("M54,32A16,16 0 0 1 69.6,51.6L54,63.5L38.4,51.6A16,16 0 0 1 54,32Z", "#000000", 1),
        ("M31,50.5L54,68L77,50.5V75A4,4 0 0 1 73,79H35A4,4 0 0 1 31,75Z", "#000000", 1),
    ],
)

# Le sceau : l'icône entière est une enveloppe fermée, tenue par un cachet de cire.
SCEAU = dict(
    fond=[
        (PLEIN, "#0E6F68", 1),
        ("M0,8L54,60L0,108Z", ("lin", 14, 54, 54, 58, [(0, "#14877C"), (1, "#0B5A56")]), 1),
        ("M108,8L54,60L108,108Z", ("lin", 94, 54, 54, 58, [(0, "#0F766E"), (1, "#084743")]), 1),
        ("M0,108L50,57Q54,53.5 58,57L108,108Z", ("lin", 54, 55, 54, 92, [(0, "#1FA594"), (1, "#0D6B64")]), 1),
    ],
    avant=[
        ("M0,0H108V13L59,63.5Q54,68 49,63.5L0,13Z", "#04302F", 0.28),
        ("M0,0H108V9L59,59.5Q54,64 49,59.5L0,9Z", ("lin", 54, 16, 54, 62, [(0, "#7FE0CC"), (1, "#23A493")]), 1),
        (rond(54, 60.5, 13), "#04302F", 0.28),
        (rond(54, 58.5, 13), ("lin", 46, 46, 62, 71, [(0, "#FFD27A"), (0.55, "#F59E0B"), (1, "#D9730A")]), 1),
        (rond(54, 58.5, 9.6), ("lin", 46, 49, 62, 68, [(0, "#E08A0A"), (1, "#FFC45A")]), 1),
        ("M48.6,63.4V53.8H50.8L54,58.2L57.2,53.8H59.4V63.4H57V57.7L54,61.7L51,57.7V63.4Z", "#FFF6E0", 1),
    ],
    # version une couleur (icônes à thème d'Android) : rabat plein, bas plus léger, cachet avec le M en creux
    mono=[
        ("M0,0H108V9L67.8,50.4A16,16 0 0 0 40.2,50.4L0,9Z", "#000000", 1),
        ("M0,108L40.4,66.8A16,16 0 0 0 67.6,66.8L108,108Z", "#000000", 0.5),
        (rond(54, 58.5, 13) + "M48.6,63.4V53.8H50.8L54,58.2L57.2,53.8H59.4V63.4H57V57.7L54,61.7L51,57.7V63.4Z", "#000000", 1),
    ],
)

# Le bateau : une lettre pliée qui prend la mer.
BATEAU = dict(
    fond=[(PLEIN, ("lin", 54, 16, 54, 72, [(0, "#FFC46B"), (0.55, "#F58F5B"), (1, "#C9566B")]), 1)],
    avant=[
        (rond(67, 41, 9), "#FFF1CF", 1),
        ("M54,32L70,62H38Z", "#FFFFFF", 1),
        ("M54,32L70,62H54Z", "#DCE9EC", 1),
        ("M27,55L44,62H64L81,55L70,76H38Z", "#F4FAFA", 1),
        ("M81,55L64,62L54,76H70Z", "#BFD6DC", 1),
        ("M27,55L44,62L54,76H38Z", "#FFFFFF", 1),
        ("M44,62H64L54,76Z", "#DDEBED", 1),
        ("M0,71Q13.5,66 27,71T54,71T81,71T108,71V108H0Z", ("lin", 54, 70, 54, 92, [(0, "#12807A"), (1, "#083B45")]), 1),
        ("M0,79Q13.5,74 27,79T54,79T81,79T108,79V108H0Z", "#052E38", 0.35),
    ],
    mono=[],
)
TOUS = dict(aube=AUBE, sceau=SCEAU, bateau=BATEAU)
