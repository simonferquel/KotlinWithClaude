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
    fun `indexes all files in directory`() {
        runTest(timeout = 500.milliseconds) {
            // Create test files
            val file1 = File(tempDir, "file1.txt")
            file1.writeText("content 1")
            val file2 = File(tempDir, "file2.txt")
            file2.writeText("content 2")

            val entry = FileSystemEntry(tempDir.canonicalPath, true)
            val monitor = DirectoryMonitor(entry, tokenizer, indexationSink)

            try {
                indexationSink.updateCount.first({it == 2})
                assertEquals(0, indexationSink.deleteCount.value)
            } finally {
                monitor.closeAsync()
            }
        }
    }

    @Test
    fun `indexes files recursively`() = runTest(timeout = 500.milliseconds) {
        // Create nested directory structure
        val subDir1 = File(tempDir, "subdir1")
        val subDir2 = File(subDir1, "subdir2")
        subDir2.mkdirs()

        val file1 = File(tempDir, "root.txt")
        file1.writeText("root content")
        val file2 = File(subDir1, "sub1.txt")
        file2.writeText("sub1 content")
        val file3 = File(subDir2, "sub2.txt")
        file3.writeText("sub2 content")

        val entry = FileSystemEntry(tempDir.absolutePath, true)
        val monitor = DirectoryMonitor(entry, tokenizer, indexationSink)

        try {
            indexationSink.updateCount.first({it==3})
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
            indexationSink.updateCount.first { it >= 1 }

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

            // Create a new subdirectory with a file
            val newDir = File(tempDir, "newdir")
            newDir.mkdir()
            File(newDir, "newfile.txt").writeText("new file content")

            // Wait for the new file to be indexed
            indexationSink.updateCount.first { it == 1 }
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
            indexationSink.updateCount.first { it == 1 }

            // Delete the file
            file.delete()

            // Wait for deletion to be detected
            indexationSink.deleteCount.first { it == 1 }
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

        val observer = TestObserver()
        val entry = FileSystemEntry(tempDir.absolutePath, true)
        val monitor = DirectoryMonitor(entry, tokenizer, indexationSink, observer = observer)

        try {
            // todo: add file ignored in observer
            // Only 2 text files should be indexed
            observer.awaitFileCreated(File(tempDir, "text.txt").canonicalPath)
            observer.awaitFileCreated(File(tempDir, "code.kt").canonicalPath)
            observer.awaitFileCreated(File(tempDir, "image.png").canonicalPath)
            observer.awaitFileCreated(File(tempDir, "binary.exe").canonicalPath)
            observer.awaitFileIgnored(File(tempDir, "image.png").canonicalPath)
            observer.awaitFileIgnored(File(tempDir, "binary.exe").canonicalPath)
            indexationSink.updateCount.first({it == 2})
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
    fun `close releases resources properly`() = runTest(timeout = 500.milliseconds) {
        val file = File(tempDir, "file.txt")
        file.writeText("content")

        val entry = FileSystemEntry(tempDir.absolutePath, true)
        val monitor = DirectoryMonitor(entry, tokenizer, indexationSink)

        indexationSink.updateCount.first({it == 1})

        monitor.closeAsync()

        // Create new file after close - should not trigger indexing
        File(tempDir, "newfile.txt").writeText("should not be indexed")

        // Verify the file was not created (from observer's perspective) and count didn't change
        assertEquals(1, indexationSink.updateCount.value)
    }

    // Test helper classes
    class TestTokenizer : Tokenizer {
        var failFirstNAttempts = 0
        var attemptCount = 0

        override fun tokenize(input: InputStream, path: String): Flow<String> {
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

        override suspend fun receiveUpdatedTokens(source: FileSystemMonitor, tokens: Flow<String>) {
            val tokenList = mutableListOf<String>()
            tokens.collect { tokenList.add(it) }
            receivedTokens.add(tokenList)
            updateCount.value++
        }

        override suspend fun receiveDeletedFile(source: FileSystemMonitor) {
            deleteCount.value++
        }

        fun reset() {
            updateCount.value = 0
            deleteCount.value = 0
            receivedTokens.clear()
        }
    }
}
