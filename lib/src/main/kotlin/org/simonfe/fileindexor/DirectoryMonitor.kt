package org.simonfe.fileindexor

import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import java.io.File
import java.nio.file.*
import java.util.concurrent.ConcurrentHashMap

internal class DirectoryMonitor(
    override val entry: FileSystemEntry,
    private val tokenizer: Tokenizer,
    private val indexationSink: IndexationSink,
    scope: CoroutineScope? = null,
    private val observer: FileIndexorObserver? = null
) : FileSystemMonitor, AutoCloseable {
    private val monitoringScope = scope ?: CoroutineScope(Dispatchers.IO + SupervisorJob())
    private val ownsScope = scope == null
    private var monitoringJob: Job? = null

    // Track all file monitors by their absolute path
    private val fileMonitors = ConcurrentHashMap<String, FileMonitor>()

    // Track watch keys for each directory being watched
    private val watchKeys = ConcurrentHashMap<WatchKey, Path>()

    private val _initialized = MutableStateFlow(false)
    private var watchService: WatchService? = null

    // Normalize the directory path once during initialization
    private val normalizedDir = File(entry.path).let { file ->
        if (file.exists()) file.canonicalFile else file.absoluteFile
    }

    init {
        if (!entry.isDirectory) {
            throw IllegalArgumentException("entry must be a directory")
        }

        // Always start continuous monitoring
        monitoringJob = monitoringScope.launch {
            startMonitoring()
        }
    }

    override val status: IndexingStatus
        get() {
            if (!_initialized.value){
                return IndexingStatus.Initializing
            }
            if (!normalizedDir.exists()) {
                return IndexingStatus.Deleted
            }
            // Aggregate status from all file monitors
            val statuses = fileMonitors.values.map { it.status }

            return when {
                statuses.isEmpty() -> IndexingStatus.IDLE
                statuses.any { it == IndexingStatus.Indexing } -> IndexingStatus.Indexing
                statuses.any { it == IndexingStatus.Initializing } -> IndexingStatus.Initializing
                statuses.all { it == IndexingStatus.IDLE || it == IndexingStatus.Deleted || it == IndexingStatus.Failed } -> IndexingStatus.IDLE
                else -> IndexingStatus.Indexing
            }
        }

    override suspend fun waitForIndexationFinishedAsync(): IndexingStatus {
        _initialized.first({v->v})
        fileMonitors.values.map { monitor ->
             monitor.waitForIndexationFinishedAsync()
        }
        return IndexingStatus.IDLE
    }

    private suspend fun startMonitoring() {
        try {

            if (!normalizedDir.exists()) {
                _initialized.value = true
                return
            }

            // Initialize watch service
            watchService = withContext(Dispatchers.IO) {
                FileSystems.getDefault().newWatchService()
            }

            // Recursively register all directories and create file monitors
            registerDirectoryRecursively(normalizedDir.toPath())

            _initialized.value = true
            // Wait for initial indexing to complete
            waitForIndexationFinishedAsync()

            // Start watching for changes
            while (currentCoroutineContext().isActive) {
                val key = withContext(Dispatchers.IO) {
                    watchService?.poll(100, java.util.concurrent.TimeUnit.MILLISECONDS)
                } ?: continue

                val dir = watchKeys[key] ?: continue

                for (event in key.pollEvents()) {
                    val kind = event.kind()

                    if (kind == StandardWatchEventKinds.OVERFLOW) {
                        continue
                    }

                    @Suppress("UNCHECKED_CAST")
                    val ev = event as WatchEvent<Path>
                    val name = ev.context()
                    val child = dir.resolve(name)

                    when (kind) {
                        StandardWatchEventKinds.ENTRY_CREATE -> {
                            handleCreate(child)
                        }
                        StandardWatchEventKinds.ENTRY_DELETE -> {
                            handleDelete(child)
                        }
                        StandardWatchEventKinds.ENTRY_MODIFY -> {
                            handleModify(child)
                        }
                    }
                }

                if (!key.reset()) {
                    watchKeys.remove(key)
                }
            }

        } catch (e: ClosedWatchServiceException) {
            throw CancellationException("Watch service has been closed", e)
        } catch (e: CancellationException) {
            throw e
        } finally {
            watchService?.close()
            watchService = null
        }
    }

    private suspend fun registerDirectoryRecursively(dir: Path) {
        withContext(Dispatchers.IO) {
            // Register this directory
            watchService?.let { ws ->
                val key = dir.register(
                    ws,
                    StandardWatchEventKinds.ENTRY_CREATE,
                    StandardWatchEventKinds.ENTRY_DELETE,
                    StandardWatchEventKinds.ENTRY_MODIFY
                )
                watchKeys[key] = dir
            }

            // Find all files in this directory and index them
            dir.toFile().listFiles()?.forEach { file ->
                when {
                    file.isFile -> {
                        // Create a non-standalone FileMonitor for one-shot indexing
                        indexFile(file)
                    }
                    file.isDirectory -> {
                        // Recursively register subdirectories
                        registerDirectoryRecursively(file.toPath())
                    }
                }
            }
        }
    }

    private suspend fun indexFile(file: File) {
        // Skip non-text files entirely
        if (!FileTypeDetector.isTextFile(file)) {
            return
        }

        val absolutePath = file.absolutePath

        // Reuse existing monitor if available, otherwise create new one
        val monitor = fileMonitors.getOrPut(absolutePath) {
            val fileEntry = FileSystemEntry(absolutePath, false)
            FileMonitor(
                fileEntry,
                tokenizer,
                indexationSink,
                isStandalone = false,
                scope = monitoringScope,
                observer = observer
            )
        }

        // Trigger indexing (will be a no-op if already indexing)
        monitor.startIndexing()
    }

    private suspend fun reindexFile(file: File) {
        // Reuse the existing monitor
        indexFile(file)
    }

    private suspend fun handleCreate(path: Path) {
        val file = path.toFile()

        when {
            file.isFile -> {
                // Notify observer about file creation
                observer?.onFileCreated(file.absolutePath)
                // Index the new file
                indexFile(file)
            }
            file.isDirectory -> {
                // Notify observer about directory creation
                observer?.onDirectoryCreated(file.absolutePath)
                // Register the new directory and its contents
                registerDirectoryRecursively(path)
            }
        }
    }

    private suspend fun handleModify(path: Path) {
        val file = path.toFile()

        if (file.isFile) {
            // Notify observer about file modification
            observer?.onFileModified(file.absolutePath)
            // Re-index the modified file
            reindexFile(file)
        }
    }

    private suspend fun handleDelete(path: Path) {
        val absolutePath = path.toFile().absolutePath

        // Check if this was a directory by looking for child paths
        val hasChildren = fileMonitors.keys.any { it.startsWith("$absolutePath${File.separator}") }

        // Remove the file monitor if it exists
        val wasFile = fileMonitors.remove(absolutePath)?.let { monitor ->
            // reindex once so that deletion is propagated
            monitor.startIndexing()
            monitor.closeAsync()
            true
        } ?: false

        // If it's a directory, remove all monitors for files within it
        val childKeys = fileMonitors.keys.filter { it.startsWith("$absolutePath${File.separator}") }
        childKeys.forEach { key ->
            fileMonitors.remove(key)?.closeAsync()
        }

        // Notify observer
        if (hasChildren || childKeys.isNotEmpty()) {
            observer?.onDirectoryDeleted(absolutePath)
        } else if (wasFile) {
            observer?.onFileDeleted(absolutePath)
        }
    }

    suspend fun closeAsync() {
        // Cancel the monitoring job
        monitoringJob?.cancelAndJoin()

        // Close all file monitors
        fileMonitors.values.forEach { monitor ->
            monitor.closeAsync()
        }
        fileMonitors.clear()

        // Close watch service
        watchService?.close()
        watchService = null
        watchKeys.clear()

        // Cancel scope if we own it
        if (ownsScope) {
            monitoringScope.cancel()
        }
    }

    override fun close() {
        // Cancel the monitoring job without waiting
        monitoringJob?.cancel()

        // Close all file monitors
        fileMonitors.values.forEach { monitor ->
            monitor.close()
        }
        fileMonitors.clear()

        // Close watch service
        watchService?.close()
        watchService = null
        watchKeys.clear()

        // Cancel scope if we own it
        if (ownsScope) {
            monitoringScope.cancel()
        }
    }
}
