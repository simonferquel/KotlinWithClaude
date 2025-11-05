package org.simonfe.fileindexor

enum class IndexingStatus {
    Initializing,
    IDLE,
    Indexing,
    Failed,
    Deleted
}