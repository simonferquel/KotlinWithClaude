package org.simonfe.fileindexor

import kotlinx.coroutines.*
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import kotlin.time.Duration.Companion.milliseconds
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File
import java.io.InputStream
import kotlin.test.*

class FileMonitorTest {

    @TempDir
    lateinit var tempDir: File

    private lateinit var testFile: File
    private lateinit var tokenizer: TestTokenizer
    private lateinit var indexationSink: TestIndexationSink

    @BeforeEach
    fun setup() {
        testFile = File(tempDir, "test.txt")
        testFile.writeText("initial content")
        tokenizer = TestTokenizer()
        indexationSink = TestIndexationSink()
    }

    @AfterEach
    fun cleanup() {
        tokenizer.reset()
        indexationSink.reset()
    }

    @Test
    fun `non-standalone mode performs one-shot indexing`() = runTest(timeout = 500.milliseconds) {
        val entry = FileSystemEntry(testFile.absolutePath, false)
        val monitor = FileMonitor(entry, tokenizer, indexationSink, isStandalone = false, scope = this)

        try {
            monitor.startIndexing()
            // Wait for initial indexing to complete
            monitor.waitForIndexationFinishedAsync()

            assertEquals(IndexingStatus.IDLE, monitor.status)
            assertEquals(1, indexationSink.updateCount.value)
            assertEquals(0, indexationSink.deleteCount.value)
        } finally {
            monitor.closeAsync()
        }
    }

    @Test
    fun `standalone mode starts monitoring automatically`() = runTest(timeout = 500.milliseconds) {
        val entry = FileSystemEntry(testFile.absolutePath, false)
        val monitor = FileMonitor(entry, tokenizer, indexationSink, isStandalone = true, scope = this)

        try {
            // Wait for initial indexing
            monitor.waitForIndexationFinishedAsync()
            assertEquals(1, indexationSink.updateCount.value)

            // Modify the file
            testFile.writeText("modified content")

            indexationSink.updateCount.first({value -> value >= 2})
            // Should have been indexed again
            assertTrue(indexationSink.updateCount.value >= 2, "Expected at least 2 updates, got ${indexationSink.updateCount}")
        } finally {
            monitor.closeAsync()
        }
    }

    @Test
    fun `handles file deletion in non-standalone mode`() = runTest(timeout = 500.milliseconds) {
        testFile.delete()

        val entry = FileSystemEntry(testFile.absolutePath, false)
        val monitor = FileMonitor(entry, tokenizer, indexationSink, isStandalone = false, scope = this)

        try {
            monitor.startIndexing()
            monitor.waitForIndexationFinishedAsync()

            assertEquals(IndexingStatus.Deleted, monitor.status)
            assertEquals(0, indexationSink.updateCount.value)
            assertEquals(1, indexationSink.deleteCount.value)
        } finally {
            monitor.closeAsync()
        }
    }

    @Test
    fun `handles file deletion in standalone mode`() = runTest(timeout = 500.milliseconds) {
        val entry = FileSystemEntry(testFile.absolutePath, false)
        val monitor = FileMonitor(entry, tokenizer, indexationSink, isStandalone = true, scope = this)

        try {
            // Wait for initial indexing
            monitor.waitForIndexationFinishedAsync()
            assertEquals(1, indexationSink.updateCount.value)

            // Delete the file
            testFile.delete()

            indexationSink.deleteCount.first({v-> v>=1})
            assertEquals(IndexingStatus.Deleted, monitor.status)
            assertEquals(1, indexationSink.deleteCount.value)
        } finally {
            monitor.closeAsync()
        }
    }

    @Test
    fun `throws exception for directory entry`() {
        val dir = File(tempDir, "subdir")
        dir.mkdir()

        val entry = FileSystemEntry(dir.absolutePath, true)

        assertFailsWith<IllegalArgumentException> {
            FileMonitor(entry, tokenizer, indexationSink)
        }
    }

    @Test
    fun `handles relative and absolute paths`() = runTest(timeout = 500.milliseconds) {
        val relativeFile = File("test-relative.txt")
        relativeFile.writeText("relative content")

        try {
            val entry = FileSystemEntry(relativeFile.path, false)
            val monitor = FileMonitor(entry, tokenizer, indexationSink, isStandalone = false, scope = this)

            try {
                monitor.startIndexing()
                monitor.waitForIndexationFinishedAsync()

                assertEquals(IndexingStatus.IDLE, monitor.status)
                assertEquals(1, indexationSink.updateCount.value)
            } finally {
                monitor.close()
            }
        } finally {
            relativeFile.delete()
        }
    }

    @Test
    fun `retry logic handles temporary file access issues`() = runTest(timeout = 500.milliseconds) {
        tokenizer.failFirstNAttempts = 2

        val entry = FileSystemEntry(testFile.absolutePath, false)
        val monitor = FileMonitor(entry, tokenizer, indexationSink, isStandalone = false, scope = this)

        try {
            monitor.startIndexing()
            monitor.waitForIndexationFinishedAsync()

            // Should eventually succeed after retries
            assertEquals(IndexingStatus.IDLE, monitor.status)
            assertEquals(1, indexationSink.updateCount.value)
            assertTrue(tokenizer.attemptCount >= 3, "Expected at least 3 attempts, got ${tokenizer.attemptCount}")
        } finally {
            monitor.closeAsync()
        }
    }

    @Test
    fun `close releases resources properly`() = runTest(timeout = 500.milliseconds) {
        val entry = FileSystemEntry(testFile.absolutePath, false)
        val monitor = FileMonitor(entry, tokenizer, indexationSink, isStandalone = true, scope = this)

        monitor.waitForIndexationFinishedAsync()
        monitor.close()

        // Modify file after close - should not trigger indexing
        val countBeforeModify = indexationSink.updateCount
        testFile.writeText("should not be indexed")

        assertEquals(countBeforeModify, indexationSink.updateCount)
    }

    @Test
    fun `skips non-text files`() = runTest(timeout = 500.milliseconds) {
        // Create a binary file (simulated with .png extension)
        val binaryFile = File(tempDir, "image.png")
        binaryFile.writeBytes(byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47)) // PNG header

        val entry = FileSystemEntry(binaryFile.absolutePath, false)
        val monitor = FileMonitor(entry, tokenizer, indexationSink, isStandalone = false, scope = this)

        try {
            monitor.startIndexing()
            monitor.waitForIndexationFinishedAsync()

            // Binary file should not be indexed
            assertEquals(IndexingStatus.IDLE, monitor.status)
            assertEquals(0, indexationSink.updateCount.value)
            assertEquals(0, indexationSink.deleteCount.value)
        } finally {
            monitor.closeAsync()
            binaryFile.delete()
        }
    }

    @Test
    fun `concurrent indexing requests are handled correctly`() = runTest(timeout = 500.milliseconds) {
        val entry = FileSystemEntry(testFile.absolutePath, false)
        val monitor = FileMonitor(entry, tokenizer, indexationSink, isStandalone = false, scope = this)

        try {
            monitor.startIndexing()
            // Wait for initial indexing
            monitor.waitForIndexationFinishedAsync()
            val initialCount = indexationSink.updateCount.value

            // Try to trigger multiple indexing operations concurrently
            val jobs = List(5) {
                launch {
                    monitor.startIndexing()
                }
            }

            jobs.forEach { it.join() }
            monitor.waitForIndexationFinishedAsync()

            // Should not have duplicate indexing due to status checks
            assertTrue(indexationSink.updateCount.value <= initialCount + 5)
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
            updateCount.value++ // good enough for testing purpose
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
