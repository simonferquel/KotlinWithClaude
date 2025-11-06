package org.simonfe.fileindexor

/**
 * Observer interface for receiving notifications about FileIndexor events.
 *
 * Implement this interface to track file system changes and indexing progress in real-time.
 * All methods have default empty implementations, so you only need to override the events
 * you're interested in.
 *
 * The observer receives two categories of events:
 * 1. **Filesystem Events**: Notifications when files/directories are created, modified, deleted, or ignored
 * 2. **Index Events**: Notifications when changes are enqueued for indexing or published to the index
 *
 * Example usage:
 * ```kotlin
 * class MyObserver : FileIndexorObserver {
 *     override fun onFileCreated(path: String) {
 *         println("New file detected: $path")
 *     }
 *
 *     override fun onChangePublished(path: String, isDeletion: Boolean, words: Set<String>?) {
 *         if (isDeletion) {
 *             println("Removed $path from index")
 *         } else {
 *             println("Indexed $path with ${words?.size} words")
 *         }
 *     }
 * }
 *
 * val indexor = FileIndexor(observer = MyObserver())
 * ```
 */
interface FileIndexorObserver {
    /**
     * Filesystem Events
     */

    /**
     * Called when a file creation is detected.
     * @param path The absolute path of the created file
     */
    fun onFileCreated(path: String) {}

    /**
     * Called when a file modification is detected.
     * @param path The absolute path of the modified file
     */
    fun onFileModified(path: String) {}

    /**
     * Called when a file deletion is detected.
     * @param path The absolute path of the deleted file
     */
    fun onFileDeleted(path: String) {}

    /**
     * Called when a directory creation is detected.
     * @param path The absolute path of the created directory
     */
    fun onDirectoryCreated(path: String) {}

    /**
     * Called when a directory deletion is detected.
     * @param path The absolute path of the deleted directory
     */
    fun onDirectoryDeleted(path: String) {}

    /**
     * Called when a file is ignored (e.g., non-text file).
     * @param path The absolute path of the ignored file
     * @param reason The reason the file was ignored (e.g., "non-text file")
     */
    fun onFileIgnored(path: String, reason: String) {}

    /**
     * Index Events
     */

    /**
     * Called when a change request has been enqueued in the index.
     * @param path The path of the file being indexed
     * @param isDeletion True if this is a deletion event, false otherwise
     * @param words The set of words extracted from the file (null for deletions)
     */
    fun onChangeEnqueued(path: String, isDeletion: Boolean, words: Set<String>?) {}

    /**
     * Called when a change request has been published/processed in the index.
     * @param path The path of the file that was indexed
     * @param isDeletion True if this was a deletion event, false otherwise
     * @param words The set of words extracted from the file (null for deletions)
     */
    fun onChangePublished(path: String, isDeletion: Boolean, words: Set<String>?) {}
}
