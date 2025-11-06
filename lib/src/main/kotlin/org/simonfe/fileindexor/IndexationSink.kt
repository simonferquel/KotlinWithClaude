package org.simonfe.fileindexor
import kotlinx.coroutines.flow.Flow

/**
 * Internal interface for receiving tokenized file content from monitors.
 *
 * This interface defines the contract between file system monitors and the index.
 * Monitors call these methods to notify the index about file changes.
 *
 * This is an internal implementation detail and should not be used directly by library users.
 */
internal interface IndexationSink {
    /**
     * Receives updated tokens from a file that has been created or modified.
     *
     * @param source The monitor that detected the change.
     * @param tokens A flow of tokens extracted from the file content.
     */
    suspend fun receiveUpdatedTokens(source: FileSystemMonitor, tokens: Flow<String>)

    /**
     * Receives notification that a file has been deleted.
     *
     * @param source The monitor that detected the deletion.
     */
    suspend fun receiveDeletedFile(source: FileSystemMonitor)
}