# FileIndexor Sample Desktop Application

A full-featured desktop application demonstrating the FileIndexor library capabilities using Compose for Desktop.

## Features

This sample application showcases all the features of the FileIndexor library:

### 1. **File and Directory Monitoring**
- Add individual files to monitor using the file picker
- Add entire directories (monitored recursively) using the directory picker
- View all monitored paths in the left panel

### 2. **Real-time Search**
- Search the index for any word
- Results update instantly as you type
- Case-insensitive search
- Shows all files containing the searched word

### 3. **Event Logging**
- Real-time event viewer showing all activity
- Color-coded events for easy identification:
  - 🟢 Green: File/Directory created
  - 🔵 Blue: File modified
  - 🔴 Red: File/Directory deleted
  - ⚫ Gray: File ignored (binary files)
  - 🟠 Orange: Change enqueued to index
  - 🔵 Cyan: Change published to index

### 4. **Observer Integration**
- Demonstrates the `FileIndexorObserver` interface
- Shows both filesystem events and index events
- Displays timestamps with millisecond precision
- Event log auto-scrolls to show latest events

## Running the Application

### Using Gradle

From the project root directory:

```bash
./gradlew :sample-app:run
```

### Building a Native Distribution

Create a platform-specific installer:

```bash
# For Windows (.msi)
./gradlew :sample-app:packageMsi

# For macOS (.dmg)
./gradlew :sample-app:packageDmg

# For Linux (.deb)
./gradlew :sample-app:packageDeb
```

The installer will be created in `sample-app/build/compose/binaries/main/`

## Using the Application

### Step 1: Add Files or Directories to Monitor

Click one of the buttons at the top:
- **"Add File"**: Opens a file picker to select a single file
- **"Add Directory"**: Opens a directory picker to select a folder (monitored recursively)

The selected paths will appear in the "Monitored Paths" panel.

### Step 2: Observe Events

As files are indexed, you'll see events in the right panel:
- File creation/modification/deletion detected by the filesystem monitor
- Files being enqueued for indexing
- Files being published to the index with word counts

### Step 3: Search the Index

Type any word in the search box to find files containing that word:
- Results appear instantly as you type
- Search is case-insensitive
- Shows full file paths of matching files

### Step 4: Test Real-time Updates

Try these experiments:
1. **Modify a monitored file**: Edit a text file in an external editor and save it
   - You'll see "File modified" event
   - Then "Update enqueued" event
   - Finally "Indexed" event with the new word count

2. **Create a new file in a monitored directory**: Create a new `.txt` file
   - You'll see "File created" event
   - Automatic indexing will start

3. **Delete a file**: Delete a monitored file
   - You'll see "File deleted" event
   - The file will be removed from the index

4. **Search for words**: Search for words you know are in the files
   - Results update instantly

### Step 5: Clear Event Log

Click "Clear Events" to remove all events from the log (doesn't affect the index or monitoring).

## UI Layout

```
┌────────────────────────────────────────────────────────────────┐
│  FileIndexor Sample Application                                │
├────────────────────────────────────────────────────────────────┤
│  [Add File]  [Add Directory]              [Clear Events]       │
├──────────────────────────────┬─────────────────────────────────┤
│ Monitored Paths (2)          │  Event Log (47)                 │
│ ┌──────────────────────────┐ │ ┌─────────────────────────────┐ │
│ │ 📁 /home/user/docs       │ │ │ 🟢 11:23:45.123 File created │ │
│ │ 📄 /home/user/test.txt   │ │ │ 🟠 11:23:45.156 Update...   │ │
│ └──────────────────────────┘ │ │ 🔵 11:23:45.234 Indexed...  │ │
│                              │ │ 🔵 11:23:46.012 File modified│ │
│ Search Index                 │ │ ...                         │ │
│ ┌──────────────────────────┐ │ └─────────────────────────────┘ │
│ │ 🔍 kotlin                │ │                                 │
│ └──────────────────────────┘ │                                 │
│ Results (3)                  │                                 │
│ ┌──────────────────────────┐ │                                 │
│ │ 📄 /home/user/code.kt    │ │                                 │
│ │ 📄 /home/user/docs/a.txt │ │                                 │
│ │ 📄 /home/user/test.txt   │ │                                 │
│ └──────────────────────────┘ │                                 │
└──────────────────────────────┴─────────────────────────────────┘
```

## Technology Stack

- **Kotlin**: Application language
- **Compose for Desktop**: Modern declarative UI framework
- **Material 3 Design**: Modern, accessible UI components
- **Kotlin Coroutines**: Asynchronous event handling
- **FileIndexor Library**: Core indexing functionality

## Code Structure

The sample application consists of a single file with:

### `AppState` Class
- Manages application state using Compose's `mutableStateListOf`
- Implements `FileIndexorObserver` to receive events
- Wraps the `FileIndexor` API
- Maintains event log, monitored paths, and search results

### UI Components
- **App**: Main composable with layout
- **EventLogItem**: Individual event display with color coding
- **Main**: Entry point with window configuration

### Key Features Demonstrated

1. **State Management**: Using Compose state to automatically update UI when data changes
2. **Observer Pattern**: Implementing the observer interface to track events
3. **Coroutines**: Using `Dispatchers.Swing` for file picker dialogs
4. **Resource Management**: Proper cleanup in `DisposableEffect`

## Requirements

- JVM 21 or later
- Gradle 9.0 or later
- Platform-specific:
  - Windows: Windows 10 or later
  - macOS: macOS 10.14 or later
  - Linux: Any modern distribution with GTK 3

## Performance Notes

- The event log is capped at 1,000 events to prevent memory issues
- Events are added to the top of the log (most recent first)
- The index can handle thousands of files efficiently
- UI updates are batched automatically by Compose

## Extending the Sample

You can extend this sample to add:
- Event filtering (show only certain event types)
- Event export (save log to file)
- Statistics dashboard (total files indexed, word count, etc.)
- Custom tokenizer selection
- Index persistence (save/load index to disk)
- Advanced search (multiple words, boolean operators)

## Troubleshooting

### Application won't start
- Ensure JVM 21 is installed: `java -version`
- Try: `./gradlew :sample-app:clean :sample-app:run`

### No events appearing
- Make sure you've added files or directories to monitor
- Check that the files are text files (binary files are ignored)
- Try modifying a monitored file externally

### Search returns no results
- Wait a few seconds after adding files for indexing to complete
- Check the event log to see if files were successfully indexed
- Ensure you're searching for words that actually exist in the files

## License

Same as the FileIndexor library.
