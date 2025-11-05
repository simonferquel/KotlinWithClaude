package org.simonfe.fileindexor
import kotlinx.coroutines.*

interface FileSystemMonitor {
    val status: IndexingStatus
    val entry: FileSystemEntry
    suspend fun waitForIndexationFinishedAsync(): IndexingStatus
}