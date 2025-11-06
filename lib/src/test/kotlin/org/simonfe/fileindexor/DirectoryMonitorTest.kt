package org.simonfe.fileindexor

import kotlinx.coroutines.*
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File
import java.io.InputStream
import kotlin.test.*
import kotlin.time.Duration.Companion.milliseconds

class DirectoryMonitorTest {

    @TempDir
    lateinit var tempDir: File

    private lateinit var tokenizer: TestTokenizer
    private lateinit var indexationSink: TestIndexationSink

    @BeforeEach
    fun setup() {
        tokenizer = TestTokenizer()
        indexationSink = TestIndexationSink()
    }

    @AfterEach
    fun cleanup() {
        tokenizer.reset()
        indexationSink.reset()
    }

    @Test
    fun `indexes all files in directory`() = runTest(timeout = 500.milliseconds) {
        // Create test files
        File(tempDir, "file1.txt").writeText("content 1")
        File(tempDir, "file2.txt").writeText("content 2")

        val entry = FileSystemEntry(tempDir.absolutePath, true)
        val monitor = DirectoryMonitor(entry, tokenizer, indexationSink)

        try {
            monitor.waitForIndexationFinishedAsync()

            assertEquals(IndexingStatus.IDLE, monitor.status)
            assertEquals(2, indexationSink.updateCount.value)
            assertEquals(0, indexationSink.deleteCount.value)
        } finally {
            monitor.closeAsync()
        }
    }

    @Test
    fun `indexes files recursively`() = runTest() {
        // Create nested directory structure
        val subDir1 = File(tempDir, "subdir1")
        val subDir2 = File(subDir1, "subdir2")
        subDir2.mkdirs()

        File(tempDir, "root.txt").writeText("root content")
        File(subDir1, "sub1.txt").writeText("sub1 content")
        File(subDir2, "sub2.txt").writeText("sub2 content")

        val entry = FileSystemEntry(tempDir.absolutePath, true)
        val monitor = DirectoryMonitor(entry, tokenizer, indexationSink)

        try {
            monitor.waitForIndexationFinishedAsync()

            assertEquals(IndexingStatus.IDLE, monitor.status)
            assertEquals(3, indexationSink.updateCount.value)
        } finally {
            monitor.closeAsync()
        }
    }

    @Test
    fun `monitors new files`() = runTest(timeout = 500.milliseconds) {
        // Start with one file
        File(tempDir, "initial.txt").writeText("initial content")

        val entry = FileSystemEntry(tempDir.absolutePath, true)
        val monitor = DirectoryMonitor(entry, tokenizer, indexationSink)

        try {
            // Wait for initial indexing
            monitor.waitForIndexationFinishedAsync()
            assertEquals(1, indexationSink.updateCount.value)

            // Create a new file
            File(tempDir, "new.txt").writeText("new content")

            // Wait for the new file to be indexed
            indexationSink.updateCount.first { it >= 2 }

            assertTrue(indexationSink.updateCount.value >= 2, "Expected at least 2 updates")
        } finally {
            monitor.closeAsync()
        }
    }

    @Test
    fun `monitors new files in new subdirectories`() = runTest(timeout = 500.milliseconds) {
        val entry = FileSystemEntry(tempDir.absolutePath, true)
        val monitor = DirectoryMonitor(entry, tokenizer, indexationSink)

        try {
            // Wait for initial state
            monitor.waitForIndexationFinishedAsync()
            val initialCount = indexationSink.updateCount.value

            // Create a new subdirectory with a file
            val newDir = File(tempDir, "newdir")
            newDir.mkdir()
            File(newDir, "newfile.txt").writeText("new file content")

            // Wait for the new file to be indexed
            indexationSink.updateCount.first { it > initialCount }

            assertTrue(indexationSink.updateCount.value > initialCount)
        } finally {
            monitor.closeAsync()
        }
    }

    @Test
    fun `detects file deletion`() = runTest(timeout = 500.milliseconds) {
        // Create a file
        val file = File(tempDir, "todelete.txt")
        file.writeText("will be deleted")

        val entry = FileSystemEntry(tempDir.absolutePath, true)
        val monitor = DirectoryMonitor(entry, tokenizer, indexationSink)

        try {
            // Wait for initial indexing
            monitor.waitForIndexationFinishedAsync()
            assertEquals(1, indexationSink.updateCount.value)

            // Delete the file
            file.delete()

            // Wait for deletion to be detected
            indexationSink.deleteCount.first { it >= 1 }

            assertTrue(indexationSink.deleteCount.value >= 1)
        } finally {
            monitor.closeAsync()
        }
    }

    @Test
    fun `skips non-text files in directory`() = runTest(timeout = 500.milliseconds) {
        // Create mix of text and binary files
        File(tempDir, "text.txt").writeText("text content")
        File(tempDir, "code.kt").writeText("fun main() {}")
        File(tempDir, "image.png").writeBytes(byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47))
        File(tempDir, "binary.exe").writeBytes(byteArrayOf(0x4D, 0x5A)) // EXE header

        val entry = FileSystemEntry(tempDir.absolutePath, true)
        val monitor = DirectoryMonitor(entry, tokenizer, indexationSink)

        try {
            monitor.waitForIndexationFinishedAsync()

            assertEquals(IndexingStatus.IDLE, monitor.status)
            // Only 2 text files should be indexed
            assertEquals(2, indexationSink.updateCount.value)
            assertEquals(0, indexationSink.deleteCount.value)
        } finally {
            monitor.closeAsync()
        }
    }

    @Test
    fun `handles empty directory`() = runTest(timeout = 500.milliseconds) {
        val entry = FileSystemEntry(tempDir.absolutePath, true)
        val monitor = DirectoryMonitor(entry, tokenizer, indexationSink)

        try {
            monitor.waitForIndexationFinishedAsync()

            assertEquals(IndexingStatus.IDLE, monitor.status)
            assertEquals(0, indexationSink.updateCount.value)
        } finally {
            monitor.closeAsync()
        }
    }

    @Test
    fun `throws exception for file entry`() {
        val file = File(tempDir, "file.txt")
        file.writeText("content")

        val entry = FileSystemEntry(file.absolutePath, false)

        assertFailsWith<IllegalArgumentException> {
            DirectoryMonitor(entry, tokenizer, indexationSink)
        }
    }

    @Test
    fun `handles non-existent directory`() = runTest(timeout = 500.milliseconds) {
        val nonExistent = File(tempDir, "nonexistent")
        val entry = FileSystemEntry(nonExistent.absolutePath, true)
        val monitor = DirectoryMonitor(entry, tokenizer, indexationSink)

        try {
            monitor.waitForIndexationFinishedAsync()

            assertEquals(IndexingStatus.Deleted, monitor.status)
            assertEquals(0, indexationSink.updateCount.value)
        } finally {
            monitor.closeAsync()
        }
    }

    @Test
    fun `close releases resources properly`() = runTest(timeout = 500.milliseconds) {
        File(tempDir, "file.txt").writeText("content")

        val observer = TestObserver()
        val entry = FileSystemEntry(tempDir.absolutePath, true)
        val monitor = DirectoryMonitor(entry, tokenizer, indexationSink, observer = observer)

        monitor.waitForIndexationFinishedAsync()
        val countBeforeClose = indexationSink.updateCount.value

        monitor.close()

        // Create new file after close - should not trigger indexing
        File(tempDir, "newfile.txt").writeText("should not be indexed")

        // Verify the file was not created (from observer's perspective) and count didn't change
        assertFalse(observer.wasFileCreated(File(tempDir, "newfile.txt").canonicalPath))
        assertEquals(countBeforeClose, indexationSink.updateCount.value)
    }

    @Test
    fun `status aggregation reflects indexing state`() = runTest(timeout = 500.milliseconds) {
        // Create multiple files
        repeat(5) { i ->
            File(tempDir, "file$i.txt").writeText("content $i")
        }

        val entry = FileSystemEntry(tempDir.absolutePath, true)
        val monitor = DirectoryMonitor(entry, tokenizer, indexationSink)

        try {
            // Initially should be Initializing or Indexing
            val initialStatus = monitor.status
            assertTrue(
                initialStatus == IndexingStatus.Initializing || initialStatus == IndexingStatus.Indexing,
                "Expected Initializing or Indexing, got $initialStatus"
            )

            // Wait for completion
            monitor.waitForIndexationFinishedAsync()

            assertEquals(IndexingStatus.IDLE, monitor.status)
        } finally {
            monitor.closeAsync()
        }
    }

    // Test helper classes
    class TestTokenizer : Tokenizer {
        var failFirstNAttempts = 0
        var attemptCount = 0

        override fun Tokenize(input: InputStream): Flow<String> {
            attemptCount++
            if (attemptCount <= failFirstNAttempts) {
                throw java.io.IOException("Simulated temporary file access issue")
            }
            val content = input.bufferedReader().readText()
            return flowOf(*content.split(" ").toTypedArray())
        }

        fun reset() {
            attemptCount = 0
            failFirstNAttempts = 0
        }
    }

    class TestIndexationSink : IndexationSink {
        val updateCount = MutableStateFlow(0)
        var deleteCount = MutableStateFlow(0)
        val receivedTokens = mutableListOf<List<String>>()

        override suspend fun ReceiveUpdatedTokens(source: FileSystemMonitor, tokens: Flow<String>) {
            val tokenList = mutableListOf<String>()
            tokens.collect { tokenList.add(it) }
            receivedTokens.add(tokenList)
            updateCount.value++
        }

        override suspend fun ReceiveDeletedFile(source: FileSystemMonitor) {
            deleteCount.value++
        }

        fun reset() {
            updateCount.value = 0
            deleteCount.value = 0
            receivedTokens.clear()
        }
    }
}
