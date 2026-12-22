package net.thunderbird.components.ui.bolt.atom.icon

import androidx.compose.runtime.ProvidableCompositionLocal
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.vector.ImageVector

/** Mon Courrier: lets a look replace the official icons by its own. By default every icon stays as it is. */
val LocalIconSwap: ProvidableCompositionLocal<(ImageVector) -> ImageVector> = staticCompositionLocalOf { { it } }
