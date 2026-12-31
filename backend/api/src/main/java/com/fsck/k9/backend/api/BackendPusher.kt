package com.fsck.k9.backend.api

interface BackendPusher {
    fun start()
    fun updateFolders(folderServerIds: Collection<String>)
    fun stop()
    fun reconnect()

    /** Whether every watched folder has its live connection, none of them waiting to try again. */
    val isListening: Boolean

    /** Tries again now the folders that were waiting after an error. */
    fun retryNow()
}
