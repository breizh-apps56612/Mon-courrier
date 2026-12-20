package net.thunderbird.feature.widget.message.list

import org.koin.android.ext.koin.androidContext
import org.koin.dsl.module

val featureWidgetMessageListGlanceDiModule = module {
    single {
        MessageListGlanceUpdater(
            context = androidContext(),
            messageListRepository = get(),
        )
    }

    factory {
        MessageListLoader(
            context = androidContext(),
            accountManager = get(),
            messageListRepository = get(),
            messageHelper = get(),
            messageListPreferencesManager = get(),
            outboxFolderManager = get(),
            logger = get(),
        )
    }
}
