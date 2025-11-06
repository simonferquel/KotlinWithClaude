package org.simonfe.fileindexor

import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import java.io.File
import java.io.FileInputStream
import java.io.FileNotFoundException
import java.io.IOException
import java.nio.file.*

internal class FileMonitor(
    override val entry: FileSystemEntry,
    private val tokenizer: Tokenizer,
    private val indexationSink: IndexationSink,
    isStandalone: Boolean = false,
    scope: CoroutineScope? = null,
    private val observer: FileIndexorObserver? = null
) : FileSystemMonitor, AutoCloseable {
    private val monitoringScope = scope ?: CoroutineScope(Dispatchers.IO + SupervisorJob())
    private val ownsScope = scope == null
    private var monitoringJob: Job? = null


    private val _statusFlow = MutableStateFlow(IndexingStatus.Initializing)
    private var watchService: WatchService? = null

    // Normalize the file path once during initialization
    private val normalizedFile = File(entry.path).let { file ->
        if (file.exists()) file.canonicalFile else file.absoluteFile
    }
    private val fileName = normalizedFile.name

    init {
        if (entry.isDirectory) {
            throw IllegalArgumentException("entry must be a file")
        }

        if (isStandalone) {
            // Standalone mode: start continuous monitoring
            monitoringJob = monitoringScope.launch {
                startMonitoring()
            }
        }
    }

    private suspend fun <T> openFileWithRetry(maxAttempts: Int = 5, block: suspend (FileInputStream) -> T): T {
        var attempt = 0
        var lastException: Exception? = null

        while (attempt < maxAttempts) {
            try {
                return withContext(Dispatchers.IO) {
                    FileInputStream(normalizedFile).use { inputStream ->
                        block(inputStream)
                    }
                }
            } catch (e: IOException) {
                lastException = e
                attempt++

                if (attempt < maxAttempts) {
                    // Exponential backoff: 50ms, 100ms, 200ms, 400ms
                    val delayMs = 50L * (1 shl (attempt - 1))
                    delay(delayMs)
                }
            } catch (e: FileSystemException) {
                lastException = e
                attempt++

                if (attempt < maxAttempts) {
                    // Exponential backoff: 50ms, 100ms, 200ms, 400ms
                    val delayMs = 50L * (1 shl (attempt - 1))
                    delay(delayMs)
                }
            }
        }

        throw lastException ?: IOException("Failed to open file after $maxAttempts attempts")
    }

    suspend fun startIndexing() : IndexingStatus{
        if (_statusFlow.value != IndexingStatus.IDLE && _statusFlow.value != IndexingStatus.Initializing && _statusFlow.value != IndexingStatus.Deleted) {
            waitForIndexationFinishedAsync()
            return startIndexing()
        }

        _statusFlow.value = IndexingStatus.Indexing

        try {
            if (!normalizedFile.exists()) {
                _statusFlow.value = IndexingStatus.Deleted
                indexationSink.receiveDeletedFile(this)
                return IndexingStatus.Deleted
            }

            // Skip non-text files
            if (!FileTypeDetector.isTextFile(normalizedFile)) {
                observer?.onFileIgnored(normalizedFile.absolutePath, "non-text file")
                _statusFlow.value = IndexingStatus.IDLE
                return IndexingStatus.IDLE
            }

            openFileWithRetry { inputStream ->
                val tokens = tokenizer.tokenize(inputStream, entry.path)
                indexationSink.receiveUpdatedTokens(this, tokens)
            }

            _statusFlow.value = IndexingStatus.IDLE
            return IndexingStatus.IDLE
        } catch (_: FileNotFoundException) {
            _statusFlow.value = IndexingStatus.Deleted
            indexationSink.receiveDeletedFile(this)
            return IndexingStatus.Deleted
        } catch (e: Exception) {
            _statusFlow.value = IndexingStatus.Failed
            throw e
        }
    }

    private suspend fun waitForIndexationFinishedAsync(): IndexingStatus {
        return _statusFlow.first { status ->
            status == IndexingStatus.IDLE ||
            status == IndexingStatus.Failed ||
            status == IndexingStatus.Deleted
        }
    }

    private suspend fun startMonitoring() {
        val parentDir = normalizedFile.parentFile?.toPath() ?: return

        watchService = withContext(Dispatchers.IO) {
            FileSystems.getDefault().newWatchService()
        }
        withContext(Dispatchers.IO) {
            watchService?.let {
                parentDir.register(
                    it,
                    StandardWatchEventKinds.ENTRY_CREATE,
                    StandardWatchEventKinds.ENTRY_MODIFY,
                    StandardWatchEventKinds.ENTRY_DELETE
                )
            }
        }

        try {
            // Initial indexing
            if (startIndexing() == IndexingStatus.Deleted){
                return
            }

            while (currentCoroutineContext().isActive) {
                val key = withContext(Dispatchers.IO) {
                    watchService?.poll(100, java.util.concurrent.TimeUnit.MILLISECONDS)
                } ?: continue

                for (event in key.pollEvents()) {
                    val kind = event.kind()

                    if (kind == StandardWatchEventKinds.OVERFLOW) {
                        continue
                    }

                    @Suppress("UNCHECKED_CAST")
                    val ev = event as WatchEvent<Path>
                    // WatchService returns relative path within the watched directory
                    val changedFileName = ev.context().fileName.toString()

                    if (changedFileName == fileName) {
                        when (kind) {
                            StandardWatchEventKinds.ENTRY_CREATE -> {
                                observer?.onFileCreated(normalizedFile.absolutePath)
                                if (startIndexing() == IndexingStatus.Deleted){
                                    return
                                }
                            }
                            StandardWatchEventKinds.ENTRY_MODIFY -> {
                                observer?.onFileModified(normalizedFile.absolutePath)
                                if (startIndexing() == IndexingStatus.Deleted){
                                    return
                                }
                            }

                            StandardWatchEventKinds.ENTRY_DELETE -> {
                                observer?.onFileDeleted(normalizedFile.absolutePath)
                                _statusFlow.value = IndexingStatus.Deleted
                                indexationSink.receiveDeletedFile(this@FileMonitor)
                            }
                        }
                    }
                }

                if (!key.reset()) {
                    break
                }
            }
        } catch (e: ClosedWatchServiceException) {
            throw CancellationException("Watch service has been closed", e)
        } catch (e: CancellationException) {
            // Expected when cancelled
            throw e
        } finally {
            watchService?.close()
            watchService = null
        }
    }

    suspend fun closeAsync() {
        // Cancel the job and wait for completion
        monitoringJob?.cancelAndJoin()
        // Only cancel the scope if we own it
        if (ownsScope) {
            monitoringScope.cancel()
        }
        watchService?.close()
        watchService = null
    }

    override fun close() {
        // Cancel the job without waiting
        monitoringJob?.cancel()
        // Only cancel the scope if we own it
        if (ownsScope) {
            monitoringScope.cancel()
        }
        watchService?.close()
        watchService = null
    }
}