package org.simonfe.fileindexor
import java.lang.AutoCloseable

/**
 * Represents an active monitor for a file or directory in the file system.
 *
 * A FileSystemMonitor watches for changes to its associated file system entry and
 * automatically updates the index when changes are detected. Monitors should be
 * closed when they are no longer needed to release system resources.
 *
 * Monitors are created by [FileIndexor.monitorFile] and [FileIndexor.monitorDirectory]
 * and should not be instantiated directly.
 *
 * Example usage:
 * ```kotlin
 * val indexor = FileIndexor()
 * val monitor = indexor.monitorFile("/path/to/file.txt")
 * try {
 *     // Monitor is active and tracking changes
 *     // ...
 * } finally {
 *     monitor.close()  // Stop monitoring
 * }
 * ```
 */
interface FileSystemMonitor : AutoCloseable {
    /**
     * The file system entry (file or directory) being monitored.
     */
    val entry: FileSystemEntry
}