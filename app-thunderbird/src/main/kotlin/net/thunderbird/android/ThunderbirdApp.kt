package net.thunderbird.android

import android.content.ComponentName
import android.content.pm.PackageManager
import app.k9mail.feature.telemetry.api.TelemetryManager
import com.fsck.k9.K9
import net.thunderbird.android.update.AppUpdater
import net.thunderbird.android.widget.provider.MessageListWidgetProvider
import net.thunderbird.android.widget.provider.UnreadWidgetProvider
import net.thunderbird.app.common.FeatureFlagApplication
import net.thunderbird.feature.widget.message.list.MessageListGlanceUpdater
import org.koin.android.ext.android.inject
import org.koin.core.module.Module

class ThunderbirdApp : FeatureFlagApplication() {
    private val telemetryManager: TelemetryManager by inject()
    private val glanceUpdater: MessageListGlanceUpdater by inject()

    override fun provideAppModule(): Module = thunderbirdDiModule
    override val appName: String = "thunderbird"
    override val appVersion: String = BuildConfig.VERSION_NAME
    override val buildType: String = BuildConfig.BUILD_TYPE

    override fun onCreate() {
        super.onCreate()

        initializeTelemetry()
        hideOldWidgets()
        glanceUpdater.start()
        AppUpdater.onAppStart(this)
    }

    /**
     * Mon Courrier has its own widget (MessageListWidgetReceiver, in debug and daily builds). The two old
     * Thunderbird widgets would show next to it in the widget list with the Thunderbird look, so they are
     * turned off there. Builds without the new widget keep the old ones.
     */
    @Suppress("TooGenericExceptionCaught")
    private fun hideOldWidgets() {
        try {
            val hasNewWidget = try {
                packageManager.getReceiverInfo(
                    ComponentName(this, NEW_WIDGET_RECEIVER),
                    PackageManager.MATCH_DISABLED_COMPONENTS,
                )
                true
            } catch (e: PackageManager.NameNotFoundException) {
                false
            }
            val state = if (hasNewWidget) {
                PackageManager.COMPONENT_ENABLED_STATE_DISABLED
            } else {
                PackageManager.COMPONENT_ENABLED_STATE_DEFAULT
            }
            listOf(MessageListWidgetProvider::class.java, UnreadWidgetProvider::class.java).forEach { clazz ->
                val component = ComponentName(this, clazz)
                if (packageManager.getComponentEnabledSetting(component) != state) {
                    packageManager.setComponentEnabledSetting(component, state, PackageManager.DONT_KILL_APP)
                }
            }
        } catch (e: RuntimeException) {
            // Only affects which widgets are offered in the launcher.
        }
    }

    private companion object {
        const val NEW_WIDGET_RECEIVER = "net.thunderbird.feature.widget.message.list.MessageListWidgetReceiver"
    }

    private fun initializeTelemetry() {
        telemetryManager.init(
            uploadEnabled = K9.isTelemetryEnabled,
            releaseChannel = BuildConfig.GLEAN_RELEASE_CHANNEL,
            versionCode = BuildConfig.VERSION_CODE,
            versionName = BuildConfig.VERSION_NAME,
        )
    }
}
