package net.thunderbird.app.common.startup

import android.app.Activity
import app.k9mail.feature.launcher.FeatureLauncherActivity
import app.k9mail.feature.launcher.FeatureLauncherTarget
import com.fsck.k9.activity.MessageHomeActivity
import com.fsck.k9.ui.messagelist.LookFirstActivity
import net.thunderbird.core.android.account.LegacyAccount
import net.thunderbird.core.android.account.LegacyAccountManager
import net.thunderbird.feature.account.settings.api.BackgroundAccountRemover

interface StartupRouter {
    fun routeToNextScreen(activity: Activity)
}

class DefaultStartupRouter(
    private val accountManager: LegacyAccountManager,
    private val accountRemover: BackgroundAccountRemover,
) : StartupRouter {
    override fun routeToNextScreen(activity: Activity) {
        val accounts = accountManager.findAll()
        deleteIncompleteAccounts(accounts)

        val hasAccountSetup = accounts.any { it.isFinishedSetup }
        if (!hasAccountSetup) {
            // Mon Courrier : le choix du thème passe avant tout le reste.
            if (LookFirstActivity.openBeforeSetup(activity)) return
            FeatureLauncherActivity.launch(activity, FeatureLauncherTarget.Onboarding)
        } else {
            MessageHomeActivity.launch(activity)
        }
    }

    private fun deleteIncompleteAccounts(accounts: List<LegacyAccount>) {
        accounts.filter { !it.isFinishedSetup }.forEach {
            accountRemover.removeAccountAsync(it.id)
        }
    }
}
