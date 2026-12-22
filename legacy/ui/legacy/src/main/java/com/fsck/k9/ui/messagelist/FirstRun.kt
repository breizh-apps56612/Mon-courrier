package com.fsck.k9.ui.messagelist

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.os.Bundle
import androidx.activity.addCallback
import com.fsck.k9.ui.base.BaseActivity

/**
 * The screens of the first start, one after the other: the look (before the account is added, see StartupRouter),
 * then, once in the mailbox, the AI and the tour. A screen counts as seen
 * only when the person answered it. If the app is closed or left in the middle, it comes back at the next opening.
 */
internal object FirstRun {
    enum class Step(val key: String, val screen: Class<out Activity>) {
        LOOK("look_choix_vu_v1", LookFirstActivity::class.java),
        AI("ia_presentee_v1", AiIntroActivity::class.java),
        TOUR("tour_vu_v1", TourActivity::class.java),
    }

    const val EXTRA_FIRST_RUN = "premier_lancement"

    // Closed with the back button: not shown again before the next start of the app.
    private val closed = mutableSetOf<Step>()

    private fun prefs(context: Context) = context.getSharedPreferences("mon_courrier", Context.MODE_PRIVATE)

    fun markSeen(context: Context, step: Step) {
        prefs(context).edit().putBoolean(step.key, true).apply()
    }

    fun isSeen(context: Context, step: Step) = prefs(context).getBoolean(step.key, false)

    fun close(step: Step) {
        closed += step
    }

    /** Opens the first screen not seen yet, if there is one. */
    fun next(context: Context) {
        val step = Step.entries.firstOrNull { it !in closed && !isSeen(context, it) } ?: return
        context.startActivity(
            Intent(context, step.screen)
                .putExtra(EXTRA_FIRST_RUN, true)
                .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
        )
    }
}

/** A screen of [FirstRun]. It can also be opened alone, from the menu or the tools. */
abstract class FirstRunActivity : BaseActivity() {
    internal abstract val step: FirstRun.Step

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        onBackPressedDispatcher.addCallback(this) { finish() }
    }

    /** The person answered: this screen will not open by itself any more. */
    protected fun done() {
        FirstRun.markSeen(this, step)
        finish()
    }

    override fun finish() {
        if (!isFinishing && intent.getBooleanExtra(FirstRun.EXTRA_FIRST_RUN, false)) {
            FirstRun.close(step)
            FirstRun.next(this)
        }
        super.finish()
    }

    override fun onSupportNavigateUp(): Boolean {
        finish()
        return true
    }
}
