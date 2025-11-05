package org.simonfe.fileindexor
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.Flow

interface IndexationSink {
    suspend fun ReceiveUpdatedTokens(source: FileSystemMonitor, tokens: Flow<String>)
    suspend fun ReceiveDeletedFile(source: FileSystemMonitor)
}