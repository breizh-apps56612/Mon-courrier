package com.fsck.k9.ui.messagelist

import androidx.work.WorkerParameters
import com.fsck.k9.ui.messagelist.debug.AuthDebugActions
import net.thunderbird.feature.navigation.drawer.dropdown.featureNavigationDrawerDropdownDiModule
import org.koin.android.ext.koin.androidContext
import org.koin.core.module.dsl.viewModel
import org.koin.dsl.module

internal val messageListUiDiModule = module {
    includes(featureNavigationDrawerDropdownDiModule)

    viewModel { MessageListViewModel(messageListLiveDataFactory = get(), logger = get()) }
    factory {
        DefaultFolderProvider(
            accountManager = get(),
            outboxFolderManager = get(),
        )
    }
    factory {
        MessageListLoader(
            accountManager = get(),
            localStoreProvider = get(),
            messageListRepository = get(),
            messageHelper = get(),
            messageListPreferencesManager = get(),
            outboxFolderManager = get(),
            featureFlagProvider = get(),
            contactLetterBitmapCreator = get(),
            logger = get(),
        )
    }
    factory {
        val context = androidContext()
        MessageListLiveDataFactory(
            messageListLoader = get(),
            accountManager = get(),
            messageListRepository = get(),
            prepare = { items -> MailSorter.warmUp(items, MailRulesStore(context).rules()) },
        )
    }
    factory {
        AuthDebugActions(
            accountManager = get(),
            oAuth2TokenProviderFactory = get(),
        )
    }
    single { SortTypeToastProvider() }
    factory { (parameters: WorkerParameters) -> NightSortWorker(androidContext(), parameters) }
    factory { (parameters: WorkerParameters) -> AutoDeleteWorker(androidContext(), parameters) }
}
