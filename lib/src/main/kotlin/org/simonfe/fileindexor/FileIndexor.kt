package org.simonfe.fileindexor

interface FileIndexor {
    fun MonitorFile(path: String): FileSystemMonitor
    fun MonitorDirectory(path: String): FileSystemMonitor
}