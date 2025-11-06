package org.simonfe.fileindexor.sample

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.desktop.ui.tooling.preview.Preview
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.VerticalScrollbar
import androidx.compose.foundation.rememberScrollbarAdapter
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.application
import androidx.compose.ui.window.rememberWindowState
import kotlinx.coroutines.*
import kotlinx.coroutines.swing.Swing
import org.simonfe.fileindexor.FileIndexor
import org.simonfe.fileindexor.FileIndexorObserver
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import javax.swing.JFileChooser
import javax.swing.filechooser.FileSystemView

// Event types for the log viewer
sealed class LogEvent {
    abstract val id: Long
    abstract val timestamp: Long
    abstract val message: String
    abstract val type: EventType

    data class FileSystemEvent(
        override val id: Long,
        override val timestamp: Long,
        override val message: String,
        val path: String,
        override val type: EventType
    ) : LogEvent()

    data class IndexEvent(
        override val id: Long,
        override val timestamp: Long,
        override val message: String,
        val path: String,
        val wordCount: Int?,
        override val type: EventType
    ) : LogEvent()

    enum class EventType {
        FILE_CREATED, FILE_MODIFIED, FILE_DELETED, FILE_IGNORED,
        DIR_CREATED, DIR_DELETED,
        CHANGE_ENQUEUED, CHANGE_PUBLISHED
    }
}

// Application state
class AppState : FileIndexorObserver {
    private val indexor = FileIndexor(observer = this)
    private val _events = mutableStateListOf<LogEvent>()
    private val _monitoredPaths = mutableStateListOf<String>()
    private val _searchResults = mutableStateListOf<String>()
    private var eventIdCounter = 0L
    private val scope = CoroutineScope(Dispatchers.Main + SupervisorJob())

    val events: List<LogEvent> = _events
    val monitoredPaths: List<String> = _monitoredPaths
    val searchResults: List<String> = _searchResults

    private val dateFormat = SimpleDateFormat("HH:mm:ss.SSS")

    @Synchronized
    private fun nextEventId(): Long = eventIdCounter++

    fun addFileMonitor(path: String) {
        try {
            indexor.monitorFile(path)
            _monitoredPaths.add(path)
            addEvent(
                LogEvent.FileSystemEvent(
                    id = nextEventId(),
                    timestamp = System.currentTimeMillis(),
                    message = "Started monitoring file: $path",
                    path = path,
                    type = LogEvent.EventType.FILE_CREATED
                )
            )
        } catch (e: Exception) {
            addEvent(
                LogEvent.FileSystemEvent(
                    id = nextEventId(),
                    timestamp = System.currentTimeMillis(),
                    message = "Error monitoring file: ${e.message}",
                    path = path,
                    type = LogEvent.EventType.FILE_DELETED
                )
            )
        }
    }

    fun addDirectoryMonitor(path: String) {
        try {
            indexor.monitorDirectory(path)
            _monitoredPaths.add(path)
            addEvent(
                LogEvent.FileSystemEvent(
                    id = nextEventId(),
                    timestamp = System.currentTimeMillis(),
                    message = "Started monitoring directory: $path",
                    path = path,
                    type = LogEvent.EventType.DIR_CREATED
                )
            )
        } catch (e: Exception) {
            addEvent(
                LogEvent.FileSystemEvent(
                    id = nextEventId(),
                    timestamp = System.currentTimeMillis(),
                    message = "Error monitoring directory: ${e.message}",
                    path = path,
                    type = LogEvent.EventType.DIR_DELETED
                )
            )
        }
    }

    fun search(word: String) {
        _searchResults.clear()
        if (word.isNotBlank()) {
            val results = indexor.findFileWithWord(word)
            _searchResults.addAll(results)
        }
    }

    fun clearEvents() {
        _events.clear()
    }

    fun close() {
        indexor.close()
        scope.cancel()
    }

    private fun addEvent(event: LogEvent) {
        // Observer callbacks come from background threads, so we must dispatch to main thread
        scope.launch {
            _events.add(0, event) // Add to top
            // Keep only last 1000 events to prevent memory issues
            if (_events.size > 1000) {
                _events.removeAt(_events.size - 1)
            }
        }
    }

    // FileIndexorObserver implementation
    override fun onFileCreated(path: String) {
        addEvent(
            LogEvent.FileSystemEvent(
                id = nextEventId(),
                timestamp = System.currentTimeMillis(),
                message = "File created: ${File(path).name}",
                path = path,
                type = LogEvent.EventType.FILE_CREATED
            )
        )
    }

    override fun onFileModified(path: String) {
        addEvent(
            LogEvent.FileSystemEvent(
                id = nextEventId(),
                timestamp = System.currentTimeMillis(),
                message = "File modified: ${File(path).name}",
                path = path,
                type = LogEvent.EventType.FILE_MODIFIED
            )
        )
    }

    override fun onFileDeleted(path: String) {
        addEvent(
            LogEvent.FileSystemEvent(
                id = nextEventId(),
                timestamp = System.currentTimeMillis(),
                message = "File deleted: ${File(path).name}",
                path = path,
                type = LogEvent.EventType.FILE_DELETED
            )
        )
    }

    override fun onFileIgnored(path: String, reason: String) {
        addEvent(
            LogEvent.FileSystemEvent(
                id = nextEventId(),
                timestamp = System.currentTimeMillis(),
                message = "File ignored: ${File(path).name} ($reason)",
                path = path,
                type = LogEvent.EventType.FILE_IGNORED
            )
        )
    }

    override fun onDirectoryCreated(path: String) {
        addEvent(
            LogEvent.FileSystemEvent(
                id = nextEventId(),
                timestamp = System.currentTimeMillis(),
                message = "Directory created: ${File(path).name}",
                path = path,
                type = LogEvent.EventType.DIR_CREATED
            )
        )
    }

    override fun onDirectoryDeleted(path: String) {
        addEvent(
            LogEvent.FileSystemEvent(
                id = nextEventId(),
                timestamp = System.currentTimeMillis(),
                message = "Directory deleted: ${File(path).name}",
                path = path,
                type = LogEvent.EventType.DIR_DELETED
            )
        )
    }

    override fun onChangeEnqueued(path: String, isDeletion: Boolean, words: Set<String>?) {
        addEvent(
            LogEvent.IndexEvent(
                id = nextEventId(),
                timestamp = System.currentTimeMillis(),
                message = if (isDeletion) "Deletion enqueued: ${File(path).name}"
                else "Update enqueued: ${File(path).name} (${words?.size} words)",
                path = path,
                wordCount = words?.size,
                type = LogEvent.EventType.CHANGE_ENQUEUED
            )
        )
    }

    override fun onChangePublished(path: String, isDeletion: Boolean, words: Set<String>?) {
        addEvent(
            LogEvent.IndexEvent(
                id = nextEventId(),
                timestamp = System.currentTimeMillis(),
                message = if (isDeletion) "Removed from index: ${File(path).name}"
                else "Indexed: ${File(path).name} (${words?.size} words)",
                path = path,
                wordCount = words?.size,
                type = LogEvent.EventType.CHANGE_PUBLISHED
            )
        )
    }
}

@Composable
@Preview
fun App(appState: AppState) {
    var searchText by remember { mutableStateOf("") }
    var stickyScrollToTop by remember { mutableStateOf(true) }

    MaterialTheme(
        colorScheme = darkColorScheme()
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.background)
                .padding(16.dp)
        ) {
            // Header
            Text(
                "FileIndexor Sample Application",
                style = MaterialTheme.typography.headlineMedium,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.padding(bottom = 16.dp)
            )

            // Controls Row
            Row(
                modifier = Modifier.fillMaxWidth().padding(bottom = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                val scope = rememberCoroutineScope()

                Button(
                    onClick = {
                        scope.launch(Dispatchers.Swing) {
                            val chooser = JFileChooser(FileSystemView.getFileSystemView().homeDirectory)
                            chooser.dialogTitle = "Select File to Monitor"
                            chooser.fileSelectionMode = JFileChooser.FILES_ONLY
                            if (chooser.showOpenDialog(null) == JFileChooser.APPROVE_OPTION) {
                                appState.addFileMonitor(chooser.selectedFile.absolutePath)
                            }
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary)
                ) {
                    Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Add File")
                }

                Button(
                    onClick = {
                        scope.launch(Dispatchers.Swing) {
                            val chooser = JFileChooser(FileSystemView.getFileSystemView().homeDirectory)
                            chooser.dialogTitle = "Select Directory to Monitor"
                            chooser.fileSelectionMode = JFileChooser.DIRECTORIES_ONLY
                            if (chooser.showOpenDialog(null) == JFileChooser.APPROVE_OPTION) {
                                appState.addDirectoryMonitor(chooser.selectedFile.absolutePath)
                            }
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.secondary)
                ) {
                    Icon(Icons.Default.Folder, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Add Directory")
                }

                Spacer(Modifier.weight(1f))

                Button(
                    onClick = { appState.clearEvents() },
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error)
                ) {
                    Icon(Icons.Default.Delete, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Clear Events")
                }
            }

            // Main content area
            Row(
                modifier = Modifier.fillMaxSize(),
                horizontalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                // Left panel: Monitored paths and search
                Column(
                    modifier = Modifier.weight(1f).fillMaxHeight()
                ) {
                    // Monitored paths
                    Card(
                        modifier = Modifier.fillMaxWidth().weight(0.4f),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)
                    ) {
                        Column(modifier = Modifier.padding(12.dp)) {
                            Text(
                                "Monitored Paths (${appState.monitoredPaths.size})",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.padding(bottom = 8.dp)
                            )
                            LazyColumn {
                                items(appState.monitoredPaths) { path ->
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(vertical = 4.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Icon(
                                            if (File(path).isDirectory) Icons.Default.Folder else Icons.Default.Description,
                                            contentDescription = null,
                                            modifier = Modifier.size(16.dp),
                                            tint = MaterialTheme.colorScheme.primary
                                        )
                                        Spacer(Modifier.width(8.dp))
                                        Text(
                                            path,
                                            fontSize = 12.sp,
                                            fontFamily = FontFamily.Monospace,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                            }
                        }
                    }

                    Spacer(Modifier.height(16.dp))

                    // Search section
                    Card(
                        modifier = Modifier.fillMaxWidth().weight(0.6f),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)
                    ) {
                        Column(modifier = Modifier.padding(12.dp)) {
                            Text(
                                "Search Index",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.padding(bottom = 8.dp)
                            )

                            OutlinedTextField(
                                value = searchText,
                                onValueChange = {
                                    searchText = it
                                    appState.search(it)
                                },
                                modifier = Modifier.fillMaxWidth(),
                                placeholder = { Text("Enter word to search...") },
                                singleLine = true,
                                leadingIcon = {
                                    Icon(Icons.Default.Search, contentDescription = null)
                                },
                                trailingIcon = {
                                    if (searchText.isNotEmpty()) {
                                        IconButton(onClick = {
                                            searchText = ""
                                            appState.search("")
                                        }) {
                                            Icon(Icons.Default.Clear, contentDescription = "Clear")
                                        }
                                    }
                                }
                            )

                            Spacer(Modifier.height(8.dp))

                            Text(
                                "Results (${appState.searchResults.size})",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(vertical = 4.dp)
                            )

                            LazyColumn(
                                modifier = Modifier.fillMaxSize()
                            ) {
                                items(appState.searchResults) { filePath ->
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(vertical = 4.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Icon(
                                            Icons.Default.Description,
                                            contentDescription = null,
                                            modifier = Modifier.size(16.dp),
                                            tint = MaterialTheme.colorScheme.tertiary
                                        )
                                        Spacer(Modifier.width(8.dp))
                                        Text(
                                            filePath,
                                            fontSize = 11.sp,
                                            fontFamily = FontFamily.Monospace,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                // Right panel: Event log
                Card(
                    modifier = Modifier.weight(1.5f).fillMaxHeight(),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
                ) {
                    Column(modifier = Modifier.padding(12.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                Icons.Default.List,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary
                            )
                            Spacer(Modifier.width(8.dp))
                            Text(
                                "Event Log (${appState.events.size})",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold
                            )
                            Spacer(Modifier.weight(1f))

                            // Sticky scroll toggle
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.clickable { stickyScrollToTop = !stickyScrollToTop }
                                    .padding(horizontal = 8.dp, vertical = 4.dp)
                            ) {
                                Icon(
                                    if (stickyScrollToTop) Icons.Default.PushPin else Icons.Default.Lock,
                                    contentDescription = if (stickyScrollToTop) "Auto-scroll enabled" else "Auto-scroll disabled",
                                    modifier = Modifier.size(16.dp),
                                    tint = if (stickyScrollToTop) MaterialTheme.colorScheme.primary
                                           else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.5f)
                                )
                                Spacer(Modifier.width(4.dp))
                                Text(
                                    "Sticky",
                                    fontSize = 12.sp,
                                    color = if (stickyScrollToTop) MaterialTheme.colorScheme.primary
                                            else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.5f)
                                )
                            }
                        }

                        val listState = rememberLazyListState()

                        // Auto-scroll to top when new events arrive if sticky is enabled
                        LaunchedEffect(appState.events.size, stickyScrollToTop) {
                            if (stickyScrollToTop && appState.events.isNotEmpty()) {
                                listState.scrollToItem(0)
                            }
                        }

                        Box(modifier = Modifier.fillMaxSize()) {
                            LazyColumn(
                                state = listState,
                                modifier = Modifier.fillMaxSize().padding(end = 12.dp)
                            ) {
                                items(appState.events, key = { it.id }) { event ->
                                    EventLogItem(event)
                                }
                            }

                            VerticalScrollbar(
                                modifier = Modifier
                                    .align(Alignment.CenterEnd)
                                    .fillMaxHeight()
                                    .width(12.dp),
                                adapter = rememberScrollbarAdapter(scrollState = listState),
                                style = androidx.compose.foundation.defaultScrollbarStyle().copy(
                                    unhoverColor = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.3f),
                                    hoverColor = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f)
                                )
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun EventLogItem(event: LogEvent) {
    val dateFormat = remember { SimpleDateFormat("HH:mm:ss.SSS") }
    val color = when (event.type) {
        LogEvent.EventType.FILE_CREATED -> Color(0xFF4CAF50)
        LogEvent.EventType.FILE_MODIFIED -> Color(0xFF2196F3)
        LogEvent.EventType.FILE_DELETED -> Color(0xFFF44336)
        LogEvent.EventType.FILE_IGNORED -> Color(0xFF9E9E9E)
        LogEvent.EventType.DIR_CREATED -> Color(0xFF8BC34A)
        LogEvent.EventType.DIR_DELETED -> Color(0xFFFF5722)
        LogEvent.EventType.CHANGE_ENQUEUED -> Color(0xFFFF9800)
        LogEvent.EventType.CHANGE_PUBLISHED -> Color(0xFF00BCD4)
    }

    val icon = when (event.type) {
        LogEvent.EventType.FILE_CREATED -> Icons.Default.Add
        LogEvent.EventType.FILE_MODIFIED -> Icons.Default.Edit
        LogEvent.EventType.FILE_DELETED -> Icons.Default.Delete
        LogEvent.EventType.FILE_IGNORED -> Icons.Default.Block
        LogEvent.EventType.DIR_CREATED -> Icons.Default.CreateNewFolder
        LogEvent.EventType.DIR_DELETED -> Icons.Default.FolderDelete
        LogEvent.EventType.CHANGE_ENQUEUED -> Icons.Default.Queue
        LogEvent.EventType.CHANGE_PUBLISHED -> Icons.Default.CheckCircle
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 2.dp)
            .background(color.copy(alpha = 0.1f))
            .padding(8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            icon,
            contentDescription = null,
            modifier = Modifier.size(16.dp),
            tint = color
        )
        Spacer(Modifier.width(8.dp))
        Text(
            dateFormat.format(Date(event.timestamp)),
            fontSize = 10.sp,
            fontFamily = FontFamily.Monospace,
            color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f),
            modifier = Modifier.width(80.dp)
        )
        Spacer(Modifier.width(8.dp))
        Text(
            event.message,
            fontSize = 11.sp,
            fontFamily = FontFamily.Monospace,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.weight(1f)
        )
    }
}

fun main() = application {
    val appState = remember { AppState() }

    DisposableEffect(Unit) {
        onDispose {
            appState.close()
        }
    }

    Window(
        onCloseRequest = {
            appState.close()
            exitApplication()
        },
        title = "FileIndexor Sample",
        state = rememberWindowState(width = 1400.dp, height = 900.dp)
    ) {
        App(appState)
    }
}
