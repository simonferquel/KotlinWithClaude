package org.simonfe.fileindexor

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.toSet
import kotlinx.coroutines.launch
import java.io.File
import java.util.Locale
import java.util.Locale.getDefault
import kotlin.coroutines.CoroutineContext

class Index(scope: CoroutineScope? = null, private val observer: FileIndexorObserver? = null) : IndexationSink, AutoCloseable {
    private val indexingScope = scope ?: CoroutineScope(Dispatchers.Default)
    private val ownsScope = scope == null
    private var indexingJob: Job? = null


    class ChangeQuery(val path: String, val isDeletion: Boolean, val words: Set<String>?)
    val processedChangesFlow = MutableStateFlow<ChangeQuery>(ChangeQuery("", false, emptySet()))
    val changeQueue = Channel<ChangeQuery>(20)
    init{
        indexingJob = indexingScope.launch { ConsumeChanges() }
    }
    override suspend fun ReceiveUpdatedTokens(
        source: FileSystemMonitor,
        tokens: Flow<String>
    ) {
        val words = tokens.map { v-> v.lowercase(getDefault()) }.toSet()
        val change = ChangeQuery(source.entry.path, false, words)
        observer?.onChangeEnqueued(change.path, change.isDeletion, change.words)
        changeQueue.send(change)
    }

    override suspend fun ReceiveDeletedFile(source: FileSystemMonitor) {
        val change = ChangeQuery(source.entry.path, true, null)
        observer?.onChangeEnqueued(change.path, change.isDeletion, change.words)
        changeQueue.send(change)
    }

    // word to files
    private var wordsLookup: BranchingHashtrie<String, Array<String>> = BranchingHashtrie()

    // file to words
    private var reverseLookup: BranchingHashtrie<String, Set<String>> = BranchingHashtrie()

    private suspend fun ConsumeChanges() {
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
            processedChangesFlow.value = change
            observer?.onChangePublished(change.path, change.isDeletion, change.words)
        }
    }

    fun filesWithWord(word: String) : Array<String>{
        return wordsLookup[word.lowercase(getDefault())]?:emptyArray()
    }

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

    override fun close() {
        changeQueue.close()
        indexingJob?.cancel()
        // Cancel scope if we own it
        if (ownsScope) {
            indexingScope.cancel()
        }
    }
}