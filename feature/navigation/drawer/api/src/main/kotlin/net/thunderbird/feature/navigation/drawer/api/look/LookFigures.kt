package net.thunderbird.feature.navigation.drawer.api.look

/** The folded figures of L'origami, in a square of 100. Written by tools/apparences/generer.py. */
@Suppress("MagicNumber")
enum class LookFigure(internal val faces: List<FigureFace>) {
    CRANE(
        listOf(
            FigureFace(0xFFDDE4EE, listOf(6f, 26f, 30f, 46f, 40f, 40f)),
            FigureFace(0xFFB4C0D3, listOf(6f, 26f, 2f, 32f, 14f, 33f)),
            FigureFace(0xFFFFFFFF, listOf(30f, 46f, 58f, 4f, 62f, 52f)),
            FigureFace(0xFFDDE4EE, listOf(62f, 52f, 58f, 4f, 78f, 38f)),
            FigureFace(0xFFB4C0D3, listOf(30f, 46f, 62f, 52f, 50f, 74f)),
            FigureFace(0xFFFFFFFF, listOf(62f, 52f, 98f, 22f, 70f, 60f)),
            FigureFace(0xFFDDE4EE, listOf(50f, 74f, 62f, 52f, 70f, 60f)),
        ),
    ),
    BOAT(
        listOf(
            FigureFace(0xFFFFFFFF, listOf(4f, 56f, 96f, 56f, 78f, 80f, 22f, 80f)),
            FigureFace(0xFFB4C0D3, listOf(22f, 80f, 50f, 56f, 78f, 80f)),
            FigureFace(0xFFDDE4EE, listOf(50f, 10f, 50f, 54f, 20f, 54f)),
            FigureFace(0xFFFFFFFF, listOf(50f, 10f, 50f, 54f, 80f, 54f)),
        ),
    ),
    PLANE(
        listOf(
            FigureFace(0xFFFFFFFF, listOf(2f, 46f, 98f, 10f, 40f, 58f)),
            FigureFace(0xFFB4C0D3, listOf(98f, 10f, 40f, 58f, 46f, 84f)),
            FigureFace(0xFFDDE4EE, listOf(98f, 10f, 46f, 84f, 58f, 62f)),
            FigureFace(0xFFFFFFFF, listOf(98f, 10f, 58f, 62f, 80f, 72f)),
        ),
    ),
    BOX(
        listOf(
            FigureFace(0xFFDDE4EE, listOf(50f, 16f, 92f, 34f, 50f, 52f, 8f, 34f)),
            FigureFace(0xFFFFFFFF, listOf(8f, 34f, 50f, 52f, 50f, 92f, 8f, 72f)),
            FigureFace(0xFFB4C0D3, listOf(92f, 34f, 50f, 52f, 50f, 92f, 92f, 72f)),
            FigureFace(0xFFFFFFFF, listOf(30f, 25f, 40f, 21f, 82f, 39f, 72f, 43f)),
        ),
    ),
    FOX(
        listOf(
            FigureFace(0xFFDDE4EE, listOf(8f, 8f, 42f, 36f, 12f, 50f)),
            FigureFace(0xFFB4C0D3, listOf(92f, 8f, 58f, 36f, 88f, 50f)),
            FigureFace(0xFFFFFFFF, listOf(42f, 36f, 58f, 36f, 50f, 86f)),
            FigureFace(0xFFFFFFFF, listOf(12f, 50f, 42f, 36f, 50f, 86f)),
            FigureFace(0xFFDDE4EE, listOf(88f, 50f, 58f, 36f, 50f, 86f)),
            FigureFace(0xFF14243A, listOf(42f, 76f, 58f, 76f, 50f, 90f)),
            FigureFace(0xFF14243A, listOf(27f, 50f, 38f, 52f, 33f, 57f)),
            FigureFace(0xFF14243A, listOf(73f, 50f, 62f, 52f, 67f, 57f)),
        ),
    ),
    FISH(
        listOf(
            FigureFace(0xFFFFFFFF, listOf(4f, 50f, 40f, 22f, 40f, 78f)),
            FigureFace(0xFFDDE4EE, listOf(40f, 22f, 72f, 50f, 40f, 50f)),
            FigureFace(0xFFB4C0D3, listOf(40f, 78f, 72f, 50f, 40f, 50f)),
            FigureFace(0xFFFFFFFF, listOf(72f, 50f, 96f, 28f, 88f, 50f)),
            FigureFace(0xFFDDE4EE, listOf(72f, 50f, 96f, 72f, 88f, 50f)),
        ),
    ),
    BUTTERFLY(
        listOf(
            FigureFace(0xFFFFFFFF, listOf(47f, 44f, 4f, 12f, 10f, 52f)),
            FigureFace(0xFFB4C0D3, listOf(47f, 44f, 10f, 52f, 34f, 58f)),
            FigureFace(0xFFDDE4EE, listOf(47f, 48f, 34f, 58f, 18f, 60f)),
            FigureFace(0xFFFFFFFF, listOf(47f, 48f, 18f, 62f, 30f, 88f)),
            FigureFace(0xFFDDE4EE, listOf(53f, 44f, 96f, 12f, 90f, 52f)),
            FigureFace(0xFFB4C0D3, listOf(53f, 44f, 90f, 52f, 66f, 58f)),
            FigureFace(0xFFFFFFFF, listOf(53f, 48f, 66f, 58f, 82f, 60f)),
            FigureFace(0xFFDDE4EE, listOf(53f, 48f, 82f, 62f, 70f, 88f)),
            FigureFace(0xFF14243A, listOf(50f, 28f, 54f, 48f, 50f, 78f, 46f, 48f)),
        ),
    ),
    BOLT(
        listOf(
            FigureFace(0xFFFFFFFF, listOf(58f, 4f, 22f, 54f, 48f, 54f)),
            FigureFace(0xFFDDE4EE, listOf(48f, 54f, 78f, 44f, 40f, 96f)),
            FigureFace(0xFFB4C0D3, listOf(58f, 4f, 48f, 54f, 78f, 44f)),
        ),
    ),
}
