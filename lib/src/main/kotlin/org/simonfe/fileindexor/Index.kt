package org.simonfe.fileindexor

import kotlinx.coroutines.*
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.toSet
import java.util.Locale.getDefault

/**
 * An inverted index that maps words to the files containing them.
 *
 * The Index maintains two bidirectional mappings:
 * 1. Word → Files: For each word, which files contain it
 * 2. File → Words: For each file, which words it contains
 *
 * These mappings are maintained using persistent data structures ([BranchingHashtrie])
 * to enable efficient concurrent access and updates. Changes are processed sequentially
 * through a channel to ensure consistency.
 *
 * Architecture:
 * - File monitors submit change requests to a bounded channel
 * - A dedicated coroutine processes changes sequentially
 * - Each change creates a new version of the index via copy-on-write
 * - Case normalization: all words are stored in lowercase
 *
 * This is an internal implementation class. External users interact via [FileIndexor].
 *
 * @param scope Optional coroutine scope for processing changes. If null, creates its own scope.
 * @param observer Optional observer to receive notifications about index changes.
 */
internal class Index(scope: CoroutineScope? = null, private val observer: FileIndexorObserver? = null) : IndexationSink, AutoCloseable {
    private val indexingScope = scope ?: CoroutineScope(Dispatchers.Default)
    private val ownsScope = scope == null
    private var indexingJob: Job? = null

    /**
     * Represents a change request to the index.
     *
     * @property path The file path affected by this change.
     * @property isDeletion True if this is a deletion, false if it's an addition/update.
     * @property words The set of words in the file (null for deletions).
     */
    internal class ChangeQuery(val path: String, val isDeletion: Boolean, val words: Set<String>?)

    /**
     * Channel for queueing index change requests.
     * Bounded to 20 to apply backpressure if the index falls behind.
     */
    internal val changeQueue = Channel<ChangeQuery>(20)
    init{
        indexingJob = indexingScope.launch { consumeChanges() }
    }
    override suspend fun receiveUpdatedTokens(
        source: FileSystemMonitor,
        tokens: Flow<String>
    ) {
        val words = tokens.map { v-> v.lowercase(getDefault()) }.toSet()
        val change = ChangeQuery(source.entry.path, false, words)
        observer?.onChangeEnqueued(change.path, change.isDeletion, change.words)
        changeQueue.send(change)
    }

    override suspend fun receiveDeletedFile(source: FileSystemMonitor) {
        val change = ChangeQuery(source.entry.path, true, null)
        observer?.onChangeEnqueued(change.path, change.isDeletion, change.words)
        changeQueue.send(change)
    }

    /**
     * Inverted index: maps each word to the array of file paths containing it.
     */
    private var wordsLookup: BranchingHashtrie<String, Array<String>> = BranchingHashtrie()

    /**
     * Reverse index: maps each file path to the set of words it contains.
     */
    private var reverseLookup: BranchingHashtrie<String, Set<String>> = BranchingHashtrie()

    /**
     * Continuously processes change requests from the queue and updates the index.
     * This runs in a dedicated coroutine and processes changes sequentially.
     */
    private suspend fun consumeChanges() {
        for(change in changeQueue) {
            val path = change.path
            val newWords = change.words ?: emptySet()

            val newWordsLookup = wordsLookup.branch()
            val newReverseLookup = reverseLookup.branch()

            val originalWords = newReverseLookup[path] ?: emptySet()

            val addedWords = newWords - originalWords
            val removedWords = originalWords - newWords
            for(added in addedWords)
            {
                val paths = (newWordsLookup[added] ?: emptyArray()) + path
                newWordsLookup.set(added, paths)
            }
            for(removed in removedWords)
            {
                val paths = (newWordsLookup[removed] ?: emptyArray()).toSet() - path
                newWordsLookup.set(removed, paths.toTypedArray())
            }

            if (change.isDeletion)
            {
                newReverseLookup.remove(path)
            }
            else{
                newReverseLookup.set(path, newWords)
            }
            wordsLookup = newWordsLookup
            reverseLookup = newReverseLookup
            observer?.onChangePublished(change.path, change.isDeletion, change.words)
        }
    }

    /**
     * Finds all files that contain the specified word.
     *
     * The search is case-insensitive. The word will be normalized to lowercase
     * before lookup.
     *
     * @param word The word to search for.
     * @return An array of file paths containing the word, or an empty array if not found.
     */
    fun filesWithWord(word: String) : Array<String>{
        return wordsLookup[word.lowercase(getDefault())]?:emptyArray()
    }

    /**
     * Asynchronously closes the index and waits for all pending changes to be processed.
     *
     * This method:
     * 1. Closes the change queue (no new changes accepted)
     * 2. Waits for all queued changes to be processed
     * 3. Cancels the coroutine scope if owned by this index
     *
     * Use this method when you need to ensure all changes have been processed before shutdown.
     */
    suspend fun closeAsync() {
        // Close the channel to stop accepting new changes
        changeQueue.close()
        // Wait for the job to complete processing
        indexingJob?.join()
        // Cancel scope if we own it
        if (ownsScope) {
            indexingScope.cancel()
        }
    }

    /**
     * Synchronously closes the index, cancelling any pending changes.
     *
     * This method:
     * 1. Closes the change queue (no new changes accepted)
     * 2. Immediately cancels the processing job (pending changes may be lost)
     * 3. Cancels the coroutine scope if owned by this index
     *
     * Prefer [closeAsync] if you need to ensure all changes are processed.
     */
    override fun close() {
        changeQueue.close()
        indexingJob?.cancel()
        // Cancel scope if we own it
        if (ownsScope) {
            indexingScope.cancel()
        }
    }
}