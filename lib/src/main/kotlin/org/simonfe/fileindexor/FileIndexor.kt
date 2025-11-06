package org.simonfe.fileindexor

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancel
import java.lang.AutoCloseable
import java.util.concurrent.ConcurrentLinkedDeque

class FileIndexor(
    private val tokenizer: Tokenizer = BasicSeparatorTokenizer(),
    private val observer: FileIndexorObserver? = null,
    scope: CoroutineScope? = null
): AutoCloseable {
    private val indexingScope = scope ?: CoroutineScope(Dispatchers.Default)
    private val ownsScope = scope == null
    private val index = Index(indexingScope, observer)

    val monitors = ConcurrentLinkedDeque<FileSystemMonitor>()
    fun monitorFile(path: String): FileSystemMonitor{
        val entry = FileSystemEntry(path, false)
        val mon = FileMonitor(entry, tokenizer, index, true, indexingScope, observer)
        monitors.add(mon)
        return mon
    }

    fun monitorDirectory(path: String): FileSystemMonitor{
        val entry = FileSystemEntry(path, true)
        val mon = DirectoryMonitor(entry, tokenizer, index, indexingScope, observer)
        monitors.add(mon)
        return mon
    }

    fun findFileWithWord(word: String) : Array<String>{
        return index.filesWithWord(word)
    }

    override fun close() {
        for(mon in monitors){
            mon.close()
        }
        if(ownsScope){
            indexingScope.cancel()
        }
    }
}