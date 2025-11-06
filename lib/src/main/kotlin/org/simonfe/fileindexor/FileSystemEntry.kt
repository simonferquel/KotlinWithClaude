package org.simonfe.fileindexor

/**
 * Represents a file system entry (file or directory) to be monitored.
 *
 * This is a simple data class that encapsulates the essential information about
 * a file system location that will be monitored for changes.
 *
 * @property path The absolute or relative path to the file or directory.
 * @property isDirectory True if this entry represents a directory, false if it's a file.
 */
data class FileSystemEntry(val path: String, val isDirectory: Boolean)