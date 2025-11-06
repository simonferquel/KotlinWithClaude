package org.simonfe.fileindexor

internal enum class IndexingStatus {
    Initializing,
    IDLE,
    Indexing,
    Failed,
    Deleted
}