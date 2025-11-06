package org.simonfe.fileindexor
import kotlinx.coroutines.*
import java.lang.AutoCloseable

interface FileSystemMonitor : AutoCloseable {
    val status: IndexingStatus
    val entry: FileSystemEntry
    suspend fun waitForIndexationFinishedAsync(): IndexingStatus
}