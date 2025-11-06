# FileIndexor

A real-time file indexing library for Kotlin that monitors files and directories for changes and maintains a word-based inverted index for fast text search.

## Features

- **Real-time Monitoring**: Automatically detects and indexes file changes using the Java WatchService API
- **Inverted Index**: Fast O(1) lookup for finding files containing specific words
- **Case-Insensitive Search**: Searches work regardless of word capitalization
- **Recursive Directory Monitoring**: Monitors entire directory trees, including new subdirectories
- **Text File Detection**: Automatically filters out binary files
- **Concurrent Processing**: Built on Kotlin coroutines for efficient async operations
- **Observable Events**: Track indexing progress and file system changes in real-time
- **Persistent Data Structures**: Uses copy-on-write tries for efficient concurrent access

## Sample Application

A full-featured desktop application demonstrating all library features is available in the `sample-app` directory. The sample app includes:

- File and directory picker for monitoring
- Real-time search interface
- Live event log showing all filesystem and indexing events
- Visual feedback with color-coded events

To run the sample application:

```bash
./gradlew :sample-app:run
```

See [sample-app/README.md](sample-app/README.md) for detailed usage instructions.

## Quick Start

### Basic Usage

```kotlin
import org.simonfe.fileindexor.FileIndexor

fun main() {
    val indexor = FileIndexor()

    try {
        // Monitor a single file
        indexor.monitorFile("/path/to/document.txt")

        // Monitor a directory recursively
        indexor.monitorDirectory("/path/to/documents")

        // Wait for initial indexing (in real applications, you'd handle this more elegantly)
        Thread.sleep(1000)

        // Search for files containing a word
        val files = indexor.findFileWithWord("kotlin")
        println("Files containing 'kotlin': ${files.joinToString()}")

        // Keep the application running to continue monitoring
        readLine()
    } finally {
        indexor.close()
    }
}
```

### With Custom Tokenizer

```kotlin
import org.simonfe.fileindexor.FileIndexor
import org.simonfe.fileindexor.Tokenizer
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import java.io.InputStream

class CustomTokenizer : Tokenizer {
    override fun tokenize(input: InputStream, path: String): Flow<String> = flow {
        input.bufferedReader().useLines { lines ->
            lines.forEach { line ->
                // Custom tokenization logic
                line.split(Regex("\\W+"))
                    .filter { it.length > 3 } // Only index words longer than 3 characters
                    .forEach { emit(it) }
            }
        }
    }
}

fun main() {
    val indexor = FileIndexor(tokenizer = CustomTokenizer())
    // ... use as normal
}
```

### With Observer for Real-time Updates

```kotlin
import org.simonfe.fileindexor.FileIndexor
import org.simonfe.fileindexor.FileIndexorObserver

class MyObserver : FileIndexorObserver {
    override fun onFileCreated(path: String) {
        println("📄 New file: $path")
    }

    override fun onFileModified(path: String) {
        println("✏️  Modified: $path")
    }

    override fun onFileDeleted(path: String) {
        println("🗑️  Deleted: $path")
    }

    override fun onChangePublished(path: String, isDeletion: Boolean, words: Set<String>?) {
        if (isDeletion) {
            println("❌ Removed from index: $path")
        } else {
            println("✅ Indexed $path with ${words?.size} unique words")
        }
    }
}

fun main() {
    val indexor = FileIndexor(observer = MyObserver())
    indexor.monitorDirectory("/path/to/documents")

    // Observer will print updates as files change
    readLine()
    indexor.close()
}
```

## Architecture

### High-Level Design

```
┌─────────────────────────────────────────────────────────────┐
│                        FileIndexor                           │
│  (Main API - coordinates monitors and index)                 │
└────┬─────────────────────────────────────────────┬──────────┘
     │                                              │
     │ creates                                      │ queries
     │                                              │
     ▼                                              ▼
┌─────────────────┐                    ┌──────────────────────┐
│ FileMonitor     │                    │       Index          │
│ DirectoryMonitor│───tokenize────────▶│  (Inverted Index)    │
└─────────────────┘                    │                      │
     │                                  │  - Word → Files      │
     │ uses                             │  - File → Words      │
     │                                  └──────────────────────┘
     ▼                                              │
┌─────────────────┐                                │ uses
│   Tokenizer     │                                │
│ (Extract words) │                                ▼
└─────────────────┘                    ┌──────────────────────┐
                                       │  BranchingHashtrie   │
                                       │ (Persistent HashMap) │
                                       └──────────────────────┘
```

### Component Overview

#### 1. **FileIndexor** (Main API)
- Entry point for the library
- Manages file and directory monitors
- Provides search functionality
- Coordinates the overall indexing system

#### 2. **Monitors** (FileMonitor & DirectoryMonitor)
- **FileMonitor**: Watches a single file for changes
- **DirectoryMonitor**: Recursively watches a directory tree
- Use Java's WatchService API for efficient OS-level notifications
- Automatically tokenize files and send to the index

#### 3. **Tokenizer**
- Extracts words from file content
- Default implementation: `BasicSeparatorTokenizer` (splits on whitespace/punctuation)
- Custom tokenizers can implement domain-specific logic

#### 4. **Index**
- Maintains an inverted index (word → files) and reverse index (file → words)
- Processes changes sequentially through a bounded channel
- Uses persistent data structures for concurrent read access
- Automatically normalizes words to lowercase

#### 5. **BranchingHashtrie**
- Persistent hash trie with copy-on-write semantics
- Enables efficient structural sharing between index versions
- Thread-safe reads from multiple versions simultaneously
- O(log n) operations for get/set/remove

#### 6. **FileIndexorObserver**
- Optional interface for tracking indexing events
- Provides hooks for filesystem events and index updates
- Useful for monitoring, logging, and UI updates

### Concurrency Model

The library uses Kotlin coroutines for concurrent operations:

1. **File System Monitoring**: Each monitor runs in its own coroutine, polling the WatchService
2. **Tokenization**: Happens asynchronously when files change
3. **Index Updates**: Processed sequentially in a dedicated coroutine to ensure consistency
4. **Backpressure**: Bounded channel (capacity: 20) prevents memory issues if indexing falls behind

```
FileMonitor 1 ──┐
FileMonitor 2 ──┤
FileMonitor 3 ──┼──▶ [Bounded Channel] ──▶ Index Consumer Coroutine
FileMonitor N ──┘         (20 items)              (Sequential)
```

### Data Flow

1. **File Change Detected**
   - Monitor detects change via WatchService
   - Observer notified: `onFileCreated` / `onFileModified` / `onFileDeleted`

2. **Tokenization**
   - File content read and passed to tokenizer
   - Tokenizer emits flow of words

3. **Index Update Request**
   - Words collected into a set
   - Change request sent to index channel
   - Observer notified: `onChangeEnqueued`

4. **Index Processing**
   - Change processed sequentially
   - Index updated via copy-on-write
   - Old words removed, new words added
   - Observer notified: `onChangePublished`

5. **Query**
   - User calls `findFileWithWord()`
   - Index performs O(1) lookup
   - Returns array of matching file paths

## Design Decisions

### Why Persistent Data Structures?

The library uses `BranchingHashtrie`, a persistent hash trie, for the index. This provides:

- **Concurrent Reads**: Multiple threads can safely read from the index while it's being updated
- **Atomic Updates**: Each update creates a new version atomically
- **No Locking**: Readers never block writers or other readers
- **Memory Efficiency**: Structural sharing between versions minimizes memory overhead

### Why Sequential Index Processing?

Index updates are processed sequentially (not in parallel) because:

- **Consistency**: Ensures a well-defined order for conflicting updates
- **Simplicity**: No need for complex synchronization or conflict resolution
- **Performance**: Index operations are fast (O(log n)); sequential processing is not a bottleneck
- **Backpressure**: Bounded channel naturally applies backpressure if monitors produce faster than index can consume

### Why Channel-Based Architecture?

The bounded channel between monitors and index provides:

- **Decoupling**: Monitors and index can operate at different rates
- **Backpressure**: Prevents memory exhaustion if many files change rapidly
- **Observability**: Easy to instrument and monitor queue depth
- **Graceful Degradation**: System remains responsive even under heavy load

### File Type Detection

The library automatically filters out binary files using heuristics:

- Checks file extension against known binary types
- Reads first 8KB and checks for null bytes
- Prevents indexing of images, executables, archives, etc.
- Improves performance and avoids garbage in the index

## API Reference

### FileIndexor

Main entry point for the library.

```kotlin
class FileIndexor(
    tokenizer: Tokenizer = BasicSeparatorTokenizer(),
    observer: FileIndexorObserver? = null,
    scope: CoroutineScope? = null
)
```

**Methods:**
- `monitorFile(path: String): FileSystemMonitor` - Start monitoring a file
- `monitorDirectory(path: String): FileSystemMonitor` - Start monitoring a directory
- `findFileWithWord(word: String): Array<String>` - Search for files containing a word
- `close()` - Stop all monitors and release resources

### Tokenizer

Interface for extracting words from files.

```kotlin
interface Tokenizer {
    fun tokenize(input: InputStream, path: String): Flow<String>
}
```

**Implementations:**
- `BasicSeparatorTokenizer` - Splits on whitespace and punctuation (default)

### FileIndexorObserver

Interface for receiving notifications about indexing events.

```kotlin
interface FileIndexorObserver {
    // Filesystem events
    fun onFileCreated(path: String)
    fun onFileModified(path: String)
    fun onFileDeleted(path: String)
    fun onDirectoryCreated(path: String)
    fun onDirectoryDeleted(path: String)
    fun onFileIgnored(path: String, reason: String)

    // Index events
    fun onChangeEnqueued(path: String, isDeletion: Boolean, words: Set<String>?)
    fun onChangePublished(path: String, isDeletion: Boolean, words: Set<String>?)
}
```

All methods have default empty implementations.

### FileSystemMonitor

Represents an active file or directory monitor.

```kotlin
interface FileSystemMonitor : AutoCloseable {
    val entry: FileSystemEntry
}
```

## Performance Characteristics

### Time Complexity

- **Search (findFileWithWord)**: O(1) average case, O(log n) worst case
- **Index Update**: O(k × log n) where k = number of changed words, n = total words
- **File Detection**: O(1) - OS-level notifications via WatchService

### Space Complexity

- **Index Storage**: O(w × f) where w = unique words, f = average files per word
- **Per-Version Overhead**: O(log n) due to path copying in the trie
- **Memory for Updates**: Bounded by channel capacity (20 pending changes max)

### Scalability

The library is designed to handle:
- **Files**: Thousands of files per directory
- **Words**: Millions of unique words in the index
- **Updates**: Hundreds of file changes per second
- **Concurrent Queries**: Unlimited (lock-free reads)

## Testing

The library includes comprehensive tests:

- **Unit Tests**: Test individual components in isolation
- **Integration Tests**: Test end-to-end workflows
- **Concurrency Tests**: Verify thread-safety under load

Run tests:
```bash
./gradlew test
```

## Requirements

- Kotlin 1.9+
- Coroutines 1.7+
- JVM 17+

## License

[Your License Here]

## Contributing

[Your Contributing Guidelines Here]

## Acknowledgments

- Uses Java's WatchService for efficient file system monitoring
- Inspired by Clojure's persistent data structures
- Built with Kotlin coroutines for structured concurrency
