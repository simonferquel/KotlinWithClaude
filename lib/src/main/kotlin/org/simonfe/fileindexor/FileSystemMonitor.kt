package org.simonfe.fileindexor
import java.lang.AutoCloseable

interface FileSystemMonitor : AutoCloseable {
    val entry: FileSystemEntry
}