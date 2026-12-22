package app.k9mail.feature.onboarding.welcome.ui

import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import net.thunderbird.components.ui.bolt.template.Scaffold
import net.thunderbird.core.common.provider.AppNameProvider
import net.thunderbird.feature.navigation.drawer.api.look.currentLookColors

@Composable
fun WelcomeScreen(
    onStartClick: () -> Unit,
    onImportClick: () -> Unit,
    appNameProvider: AppNameProvider,
    modifier: Modifier = Modifier,
) {
    // Mon Courrier : l'accueil suit le thème choisi juste avant.
    currentLookColors()?.let { return LookWelcome(it, onStartClick, onImportClick) }
    Scaffold(
        modifier = modifier,
    ) { innerPadding ->
        WelcomeContent(
            onStartClick = onStartClick,
            onImportClick = onImportClick,
            appName = appNameProvider.appName,
            modifier = Modifier.padding(innerPadding),
        )
    }
}
