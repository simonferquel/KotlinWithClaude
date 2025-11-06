package org.simonfe.fileindexor
import kotlinx.coroutines.flow.Flow

interface IndexationSink {
    suspend fun receiveUpdatedTokens(source: FileSystemMonitor, tokens: Flow<String>)
    suspend fun receiveDeletedFile(source: FileSystemMonitor)
}