package org.simonfe.fileindexor

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import java.util.concurrent.ConcurrentHashMap

/**
 * Test observer that provides synchronization primitives for test assertions.
 * Allows tests to wait for specific events without using flaky delays.
 */
class TestObserver : FileIndexorObserver {
    private val fileCreatedEvents = ConcurrentHashMap<String, CompletableDeferred<Unit>>()
    private val fileModifiedEvents = ConcurrentHashMap<String, CompletableDeferred<Unit>>()
    private val fileDeletedEvents = ConcurrentHashMap<String, CompletableDeferred<Unit>>()
    private val fileIgnoredEvents = ConcurrentHashMap<String, CompletableDeferred<Unit>>()
    private val directoryCreatedEvents = ConcurrentHashMap<String, CompletableDeferred<Unit>>()
    private val directoryDeletedEvents = ConcurrentHashMap<String, CompletableDeferred<Unit>>()
    private val changeEnqueuedEvents = ConcurrentHashMap<String, CompletableDeferred<Unit>>()
    private val changePublishedEvents = ConcurrentHashMap<String, CompletableDeferred<Set<String>?>>()

    // Track all events for verification
    private val allFileCreatedEvents = ConcurrentHashMap.newKeySet<String>()
    private val allFileModifiedEvents = ConcurrentHashMap.newKeySet<String>()
    private val allFileDeletedEvents = ConcurrentHashMap.newKeySet<String>()
    private val allFileIgnoredEvents = ConcurrentHashMap<String, String>()  // path -> reason
    private val allDirectoryCreatedEvents = ConcurrentHashMap.newKeySet<String>()
    private val allDirectoryDeletedEvents = ConcurrentHashMap.newKeySet<String>()
    private val allChangeEnqueuedEvents = ConcurrentHashMap.newKeySet<String>()
    private val allChangePublishedEvents = ConcurrentHashMap<String, Set<String>>()

    override fun onFileCreated(path: String) {
        allFileCreatedEvents.add(path)
        fileCreatedEvents[path]?.complete(Unit)
    }

    override fun onFileModified(path: String) {
        allFileModifiedEvents.add(path)
        fileModifiedEvents[path]?.complete(Unit)
    }

    override fun onFileDeleted(path: String) {
        allFileDeletedEvents.add(path)
        fileDeletedEvents[path]?.complete(Unit)
    }

    override fun onFileIgnored(path: String, reason: String) {
        allFileIgnoredEvents[path] = reason
        fileIgnoredEvents[path]?.complete(Unit)
    }

    override fun onDirectoryCreated(path: String) {
        allDirectoryCreatedEvents.add(path)
        directoryCreatedEvents[path]?.complete(Unit)
    }

    override fun onDirectoryDeleted(path: String) {
        allDirectoryDeletedEvents.add(path)
        directoryDeletedEvents[path]?.complete(Unit)
    }

    override fun onChangeEnqueued(path: String, isDeletion: Boolean, words: Set<String>?) {
        allChangeEnqueuedEvents.add(path)
        changeEnqueuedEvents[path]?.complete(Unit)
    }

    override fun onChangePublished(path: String, isDeletion: Boolean, words: Set<String>?) {
        allChangePublishedEvents[path] = words ?: emptySet()
        changePublishedEvents[path]?.complete(words)
    }

    suspend fun awaitFileCreated(path: String, timeoutMs: Long = 5000) {
        // Check if event already occurred
        if (allFileCreatedEvents.contains(path)) {
            allFileCreatedEvents.remove(path)
            return
        }

        val deferred = CompletableDeferred<Unit>()
        fileCreatedEvents[path] = deferred

        // Double-check after registration to avoid race
        if (allFileCreatedEvents.contains(path)) {
            allFileCreatedEvents.remove(path)
            fileCreatedEvents.remove(path)
            return
        }

        withContext(Dispatchers.Default.limitedParallelism(1))
        {
            withTimeout(timeoutMs) { deferred.await() }
        }
        fileCreatedEvents.remove(path)
    }

    suspend fun awaitFileModified(path: String, timeoutMs: Long = 5000) {
        // Check if event already occurred
        if (allFileModifiedEvents.contains(path)) {
            allFileModifiedEvents.remove(path)
            return
        }

        val deferred = CompletableDeferred<Unit>()
        fileModifiedEvents[path] = deferred

        // Double-check after registration to avoid race
        if (allFileModifiedEvents.contains(path)) {
            allFileModifiedEvents.remove(path)
            fileModifiedEvents.remove(path)
            return
        }

        
        withContext(Dispatchers.Default.limitedParallelism(1))
        {
            withTimeout(timeoutMs) { deferred.await() }
        }
        fileModifiedEvents.remove(path)
    }

    suspend fun awaitFileDeleted(path: String, timeoutMs: Long = 5000) {
        // Check if event already occurred
        if (allFileDeletedEvents.contains(path)) {
            allFileDeletedEvents.remove(path)
            return
        }

        val deferred = CompletableDeferred<Unit>()
        fileDeletedEvents[path] = deferred

        // Double-check after registration to avoid race
        if (allFileDeletedEvents.contains(path)) {
            allFileDeletedEvents.remove(path)
            fileDeletedEvents.remove(path)
            return
        }

        
        withContext(Dispatchers.Default.limitedParallelism(1))
        {
            withTimeout(timeoutMs) { deferred.await() }
        }
        fileDeletedEvents.remove(path)
    }

    suspend fun awaitFileIgnored(path: String, timeoutMs: Long = 5000): String? {
        // Check if event already occurred
        if (allFileIgnoredEvents.containsKey(path)) {
            val reason = allFileIgnoredEvents[path]
            allFileIgnoredEvents.remove(path)
            return reason
        }

        val deferred = CompletableDeferred<Unit>()
        fileIgnoredEvents[path] = deferred

        // Double-check after registration to avoid race
        if (allFileIgnoredEvents.containsKey(path)) {
            val reason = allFileIgnoredEvents[path]
            allFileIgnoredEvents.remove(path)
            fileIgnoredEvents.remove(path)
            return reason
        }

        
        withContext(Dispatchers.Default.limitedParallelism(1))
        {
            withTimeout(timeoutMs) { deferred.await() }
        }
        fileIgnoredEvents.remove(path)
        return allFileIgnoredEvents.remove(path)
    }

    suspend fun awaitDirectoryCreated(path: String, timeoutMs: Long = 5000) {
        // Check if event already occurred
        if (allDirectoryCreatedEvents.contains(path)) {
            allDirectoryCreatedEvents.remove(path)
            return
        }

        val deferred = CompletableDeferred<Unit>()
        directoryCreatedEvents[path] = deferred

        // Double-check after registration to avoid race
        if (allDirectoryCreatedEvents.contains(path)) {
            allDirectoryCreatedEvents.remove(path)
            directoryCreatedEvents.remove(path)
            return
        }

        
        withContext(Dispatchers.Default.limitedParallelism(1))
        {
            withTimeout(timeoutMs) { deferred.await() }
        }
        directoryCreatedEvents.remove(path)
    }

    suspend fun awaitDirectoryDeleted(path: String, timeoutMs: Long = 5000) {
        // Check if event already occurred
        if (allDirectoryDeletedEvents.contains(path)) {
            allDirectoryDeletedEvents.remove(path)
            return
        }

        val deferred = CompletableDeferred<Unit>()
        directoryDeletedEvents[path] = deferred

        // Double-check after registration to avoid race
        if (allDirectoryDeletedEvents.contains(path)) {
            allDirectoryDeletedEvents.remove(path)
            directoryDeletedEvents.remove(path)
            return
        }

        
        withContext(Dispatchers.Default.limitedParallelism(1))
        {
            withTimeout(timeoutMs) { deferred.await() }
        }
        directoryDeletedEvents.remove(path)
    }

    suspend fun awaitChangeEnqueued(path: String, timeoutMs: Long = 5000) {
        // Check if event already occurred
        if (allChangeEnqueuedEvents.contains(path)) {
            allChangeEnqueuedEvents.remove(path)
            return
        }

        val deferred = CompletableDeferred<Unit>()
        changeEnqueuedEvents[path] = deferred

        // Double-check after registration to avoid race
        if (allChangeEnqueuedEvents.contains(path)) {
            allChangeEnqueuedEvents.remove(path)
            changeEnqueuedEvents.remove(path)
            return
        }

        
        withContext(Dispatchers.Default.limitedParallelism(1))
        {
            withTimeout(timeoutMs) { deferred.await() }
        }
        changeEnqueuedEvents.remove(path)
    }

    suspend fun awaitChangePublished(path: String, timeoutMs: Long = 5000): Set<String>? {
        // Check if event already occurred
        if (allChangePublishedEvents.containsKey(path)) {
            val result = allChangePublishedEvents[path]
            allChangePublishedEvents.remove(path)
            return result
        }

        val deferred = CompletableDeferred<Set<String>?>()
        changePublishedEvents[path] = deferred

        // Double-check after registration to avoid race
        if (allChangePublishedEvents.containsKey(path)) {
            val result = allChangePublishedEvents[path]
            allChangePublishedEvents.remove(path)
            changePublishedEvents.remove(path)
            return result
        }

        val result = 
        withContext(Dispatchers.Default.limitedParallelism(1))
        {
            withTimeout(timeoutMs) { deferred.await() }
        }
        changePublishedEvents.remove(path)
        return result
    }

    // Helper methods for verification
    fun wasFileCreated(path: String): Boolean = allFileCreatedEvents.contains(path)
    fun wasFileModified(path: String): Boolean = allFileModifiedEvents.contains(path)
    fun wasFileDeleted(path: String): Boolean = allFileDeletedEvents.contains(path)
    fun wasFileIgnored(path: String): Boolean = allFileIgnoredEvents.containsKey(path)
    fun getFileIgnoredReason(path: String): String? = allFileIgnoredEvents[path]
    fun wasDirectoryCreated(path: String): Boolean = allDirectoryCreatedEvents.contains(path)
    fun wasDirectoryDeleted(path: String): Boolean = allDirectoryDeletedEvents.contains(path)

    /**
     * Clears all tracked events and cancels any pending awaiters.
     * Use this to reset the observer state between test scenarios.
     */
    fun clear() {
        // Cancel all pending awaiters
        fileCreatedEvents.values.forEach { it.cancel() }
        fileModifiedEvents.values.forEach { it.cancel() }
        fileDeletedEvents.values.forEach { it.cancel() }
        fileIgnoredEvents.values.forEach { it.cancel() }
        directoryCreatedEvents.values.forEach { it.cancel() }
        directoryDeletedEvents.values.forEach { it.cancel() }
        changeEnqueuedEvents.values.forEach { it.cancel() }
        changePublishedEvents.values.forEach { it.cancel() }

        // Clear all maps and sets
        fileCreatedEvents.clear()
        fileModifiedEvents.clear()
        fileDeletedEvents.clear()
        fileIgnoredEvents.clear()
        directoryCreatedEvents.clear()
        directoryDeletedEvents.clear()
        changeEnqueuedEvents.clear()
        changePublishedEvents.clear()
        allFileCreatedEvents.clear()
        allFileModifiedEvents.clear()
        allFileDeletedEvents.clear()
        allFileIgnoredEvents.clear()
        allDirectoryCreatedEvents.clear()
        allDirectoryDeletedEvents.clear()
        allChangeEnqueuedEvents.clear()
        allChangePublishedEvents.clear()
    }
}
