package org.simonfe.fileindexor

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancel
import java.lang.AutoCloseable
import java.util.concurrent.ConcurrentLinkedDeque

/**
 * A file indexer that monitors files and directories for changes and maintains a word-based inverted index.
 *
 * FileIndexor provides real-time indexing of text files, allowing you to efficiently search for files
 * containing specific words. It monitors file system changes and automatically updates the index as files
 * are created, modified, or deleted.
 *
 * Features:
 * - Real-time file system monitoring
 * - Automatic index updates on file changes
 * - Case-insensitive word search
 * - Recursive directory monitoring
 * - Non-text file filtering
 * - Observable events for monitoring indexing progress
 *
 * Example usage:
 * ```kotlin
 * val indexor = FileIndexor()
 * try {
 *     // Monitor a single file
 *     indexor.monitorFile("/path/to/file.txt")
 *
 *     // Monitor a directory recursively
 *     indexor.monitorDirectory("/path/to/directory")
 *
 *     // Search for files containing a word
 *     val files = indexor.findFileWithWord("kotlin")
 *     println("Found in ${files.size} files: ${files.joinToString()}")
 * } finally {
 *     indexor.close()
 * }
 * ```
 *
 * @property tokenizer The tokenizer used to extract words from files. Defaults to [BasicSeparatorTokenizer].
 * @property observer Optional observer to receive notifications about file system and indexing events.
 * @property scope Optional coroutine scope for async operations. If null, creates its own scope.
 *
 * @constructor Creates a new FileIndexor instance.
 */
class FileIndexor(
    private val tokenizer: Tokenizer = BasicSeparatorTokenizer(),
    private val observer: FileIndexorObserver? = null,
    scope: CoroutineScope? = null
): AutoCloseable {
    private val indexingScope = scope ?: CoroutineScope(Dispatchers.Default)
    private val ownsScope = scope == null
    private val index = Index(indexingScope, observer)

    /**
     * A thread-safe collection of all active file system monitors created by this indexor.
     */
    val monitors = ConcurrentLinkedDeque<FileSystemMonitor>()

    /**
     * Creates a monitor for a single file and begins indexing it.
     *
     * The file will be monitored for changes, and the index will be automatically updated
     * when the file is modified or deleted. Only text files are indexed; binary files are ignored.
     *
     * @param path The absolute or relative path to the file to monitor.
     * @return A [FileSystemMonitor] that can be used to stop monitoring this specific file.
     * @throws java.io.FileNotFoundException if the file does not exist.
     */
    fun monitorFile(path: String): FileSystemMonitor{
        val entry = FileSystemEntry(path, false)
        val mon = FileMonitor(entry, tokenizer, index, true, indexingScope, observer)
        monitors.add(mon)
        return mon
    }

    /**
     * Creates a monitor for a directory and begins indexing all text files within it recursively.
     *
     * The directory will be monitored for changes, including:
     * - New files and subdirectories
     * - File modifications
     * - File and directory deletions
     *
     * All text files in the directory and its subdirectories will be indexed. Binary files are
     * automatically skipped.
     *
     * @param path The absolute or relative path to the directory to monitor.
     * @return A [FileSystemMonitor] that can be used to stop monitoring this directory.
     * @throws java.io.FileNotFoundException if the directory does not exist.
     * @throws IllegalArgumentException if the path points to a file instead of a directory.
     */
    fun monitorDirectory(path: String): FileSystemMonitor{
        val entry = FileSystemEntry(path, true)
        val mon = DirectoryMonitor(entry, tokenizer, index, indexingScope, observer)
        monitors.add(mon)
        return mon
    }

    /**
     * Searches for all files in the index that contain the specified word.
     *
     * The search is case-insensitive. For example, searching for "kotlin" will match files
     * containing "Kotlin", "KOTLIN", or "kotlin".
     *
     * @param word The word to search for. Will be converted to lowercase for matching.
     * @return An array of file paths that contain the word. Returns an empty array if no matches are found.
     */
    fun findFileWithWord(word: String) : Array<String>{
        return index.filesWithWord(word)
    }

    /**
     * Closes the indexor and releases all resources.
     *
     * This method:
     * - Stops all file system monitors
     * - Cancels all indexing operations
     * - Releases the coroutine scope (if owned by this indexor)
     *
     * After calling close(), this indexor instance should not be used.
     */
    override fun close() {
        for(mon in monitors){
            mon.close()
        }
        if(ownsScope){
            indexingScope.cancel()
        }
    }
}