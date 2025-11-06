package org.simonfe.fileindexor

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import org.junit.jupiter.api.Test
import kotlin.test.*

class IndexTest {

    @Test
    fun `empty index returns no results`() = runBlocking {
        val index = Index()
        try {
            val results = index.filesWithWord("nonexistent")
            assertEquals(0, results.size)
        } finally {
            index.closeAsync()
        }
    }

    @Test
    fun `indexes single file with single word`() = runBlocking {
        val index = Index()
        try {
            val testPath = "/path/to/file.txt"
            val monitor = createMockMonitor(testPath)
            val tokens = flowOf("hello")

            index.ReceiveUpdatedTokens(monitor, tokens)

            // Wait for processing
            index.processedChangesFlow.first { it.path == testPath && !it.isDeletion }

            val results = index.filesWithWord("hello")
            assertEquals(1, results.size)
            assertTrue(results.contains(testPath))
        } finally {
            index.closeAsync()
        }
    }

    @Test
    fun `search is case insensitive`() = runBlocking {
        val index = Index()
        try {
            val testPath = "/file.txt"
            val monitor = createMockMonitor(testPath)

            index.ReceiveUpdatedTokens(monitor, flowOf("Hello"))

            // Wait for processing
            index.processedChangesFlow.first { it.path == testPath && !it.isDeletion }

            // All variations should work
            assertEquals(1, index.filesWithWord("hello").size)
            assertEquals(1, index.filesWithWord("HELLO").size)
            assertEquals(1, index.filesWithWord("Hello").size)
        } finally {
            index.closeAsync()
        }
    }

    @Test
    fun `indexes multiple files with same word`() = runBlocking {
        val index = Index()
        try {
            val monitor1 = createMockMonitor("/file1.txt")
            val monitor2 = createMockMonitor("/file2.txt")

            index.ReceiveUpdatedTokens(monitor1, flowOf("common", "word1"))
            index.processedChangesFlow.first { it.path == "/file1.txt" }

            index.ReceiveUpdatedTokens(monitor2, flowOf("common", "word2"))
            index.processedChangesFlow.first { it.path == "/file2.txt" }

            val results = index.filesWithWord("common")
            assertEquals(2, results.size)
            assertEquals(1, index.filesWithWord("word1").size)
            assertEquals(1, index.filesWithWord("word2").size)
        } finally {
            index.closeAsync()
        }
    }

    @Test
    fun `updating file removes old words and adds new words`() = runBlocking {
        val index = Index()
        try {
            val testPath = "/file.txt"
            val monitor = createMockMonitor(testPath)

            // Initial indexing
            index.ReceiveUpdatedTokens(monitor, flowOf("old", "word"))
            index.processedChangesFlow.first { it.path == testPath && it.words?.contains("old") == true }

            assertEquals(1, index.filesWithWord("old").size)
            assertEquals(1, index.filesWithWord("word").size)

            // Update file
            index.ReceiveUpdatedTokens(monitor, flowOf("new", "content"))
            index.processedChangesFlow.first { it.path == testPath && it.words?.contains("new") == true }

            // Old words should be removed
            assertEquals(0, index.filesWithWord("old").size)
            assertEquals(0, index.filesWithWord("word").size)

            // New words should be added
            assertEquals(1, index.filesWithWord("new").size)
            assertEquals(1, index.filesWithWord("content").size)
        } finally {
            index.closeAsync()
        }
    }

    @Test
    fun `deleting file removes all its words from index`() = runBlocking {
        val index = Index()
        try {
            val testPath = "/file.txt"
            val monitor = createMockMonitor(testPath)

            // Index file
            index.ReceiveUpdatedTokens(monitor, flowOf("delete", "me", "please"))
            index.processedChangesFlow.first { it.path == testPath && !it.isDeletion }

            assertEquals(1, index.filesWithWord("delete").size)
            assertEquals(1, index.filesWithWord("me").size)
            assertEquals(1, index.filesWithWord("please").size)

            // Delete file
            index.ReceiveDeletedFile(monitor)
            index.processedChangesFlow.first { it.path == testPath && it.isDeletion }

            // All words should be removed
            assertEquals(0, index.filesWithWord("delete").size)
            assertEquals(0, index.filesWithWord("me").size)
            assertEquals(0, index.filesWithWord("please").size)
        } finally {
            index.closeAsync()
        }
    }

    @Test
    fun `deleting file does not affect other files with same words`() = runBlocking {
        val index = Index()
        try {
            val monitor1 = createMockMonitor("/file1.txt")
            val monitor2 = createMockMonitor("/file2.txt")

            // Index two files with same words
            index.ReceiveUpdatedTokens(monitor1, flowOf("shared", "word"))
            index.processedChangesFlow.first { it.path == "/file1.txt" }

            index.ReceiveUpdatedTokens(monitor2, flowOf("shared", "word"))
            index.processedChangesFlow.first { it.path == "/file2.txt" }

            assertEquals(2, index.filesWithWord("shared").size)

            // Delete first file
            index.ReceiveDeletedFile(monitor1)
            index.processedChangesFlow.first { it.path == "/file1.txt" && it.isDeletion }

            // Words should still be found in second file
            assertEquals(1, index.filesWithWord("shared").size)
        } finally {
            index.closeAsync()
        }
    }

    @Test
    fun `indexes multiple files with different words`() = runBlocking {
        val index = Index()
        try {
            val monitor1 = createMockMonitor("/file1.txt")
            val monitor2 = createMockMonitor("/file2.txt")
            val monitor3 = createMockMonitor("/file3.txt")

            index.ReceiveUpdatedTokens(monitor1, flowOf("apple", "banana"))
            index.processedChangesFlow.first { it.path == "/file1.txt" }

            index.ReceiveUpdatedTokens(monitor2, flowOf("cherry", "date"))
            index.processedChangesFlow.first { it.path == "/file2.txt" }

            index.ReceiveUpdatedTokens(monitor3, flowOf("elderberry"))
            index.processedChangesFlow.first { it.path == "/file3.txt" }

            assertEquals(1, index.filesWithWord("apple").size)
            assertEquals(1, index.filesWithWord("cherry").size)
            assertEquals(1, index.filesWithWord("elderberry").size)
            assertEquals(0, index.filesWithWord("nonexistent").size)
        } finally {
            index.closeAsync()
        }
    }

    @Test
    fun `tokens are normalized to lowercase`() = runBlocking {
        val index = Index()
        try {
            val testPath = "/file.txt"
            val monitor = createMockMonitor(testPath)

            index.ReceiveUpdatedTokens(monitor, flowOf("CamelCase", "UPPERCASE", "lowercase"))
            index.processedChangesFlow.first { it.path == testPath }

            // Lowercase search should find all
            assertTrue(index.filesWithWord("camelcase").isNotEmpty())
            assertTrue(index.filesWithWord("uppercase").isNotEmpty())
            assertTrue(index.filesWithWord("lowercase").isNotEmpty())
        } finally {
            index.closeAsync()
        }
    }

    @Test
    fun `updating file keeps common words`() = runBlocking {
        val index = Index()
        try {
            val testPath = "/file.txt"
            val monitor = createMockMonitor(testPath)

            // Initial indexing
            index.ReceiveUpdatedTokens(monitor, flowOf("common", "old"))
            index.processedChangesFlow.first { it.path == testPath && it.words?.contains("old") == true }

            // Update file with some common words
            index.ReceiveUpdatedTokens(monitor, flowOf("common", "new"))
            index.processedChangesFlow.first { it.path == testPath && it.words?.contains("new") == true }

            // Common word should still be indexed
            assertEquals(1, index.filesWithWord("common").size)

            // Old word should be removed
            assertEquals(0, index.filesWithWord("old").size)

            // New word should be added
            assertEquals(1, index.filesWithWord("new").size)
        } finally {
            index.closeAsync()
        }
    }

    @Test
    fun `updating file with duplicate words indexes correctly`() = runBlocking {
        val index = Index()
        try {
            val testPath = "/file.txt"
            val monitor = createMockMonitor(testPath)

            // File with duplicate words
            index.ReceiveUpdatedTokens(monitor, flowOf("word", "word", "word", "other"))
            index.processedChangesFlow.first { it.path == testPath }

            // Should still find the file only once
            assertEquals(1, index.filesWithWord("word").size)
            assertEquals(1, index.filesWithWord("other").size)
        } finally {
            index.closeAsync()
        }
    }

    @Test
    fun `deleting non-indexed file does not cause errors`() = runBlocking {
        val index = Index()
        try {
            val testPath = "/nonexistent.txt"
            val monitor = createMockMonitor(testPath)

            // Delete file that was never indexed
            index.ReceiveDeletedFile(monitor)
            index.processedChangesFlow.first { it.path == testPath && it.isDeletion }

            // Should not throw exception
            assertEquals(0, index.filesWithWord("anything").size)
        } finally {
            index.closeAsync()
        }
    }

    @Test
    fun `empty file is handled correctly`() = runBlocking {
        val index = Index()
        try {
            val testPath = "/empty.txt"
            val monitor = createMockMonitor(testPath)

            index.ReceiveUpdatedTokens(monitor, flowOf())
            index.processedChangesFlow.first { it.path == testPath }

            // Empty file should not appear in any word searches
            assertEquals(0, index.filesWithWord("anything").size)
        } finally {
            index.closeAsync()
        }
    }

    @Test
    fun `file with single character words`() = runBlocking {
        val index = Index()
        try {
            val testPath = "/file.txt"
            val monitor = createMockMonitor(testPath)

            index.ReceiveUpdatedTokens(monitor, flowOf("a", "b", "c"))
            index.processedChangesFlow.first { it.path == testPath }

            assertEquals(1, index.filesWithWord("a").size)
            assertEquals(1, index.filesWithWord("b").size)
            assertEquals(1, index.filesWithWord("c").size)
        } finally {
            index.closeAsync()
        }
    }

    @Test
    fun `handles special characters in words`() = runBlocking {
        val index = Index()
        try {
            val testPath = "/file.txt"
            val monitor = createMockMonitor(testPath)

            index.ReceiveUpdatedTokens(monitor, flowOf("hello@world", "test#123", "foo-bar"))
            index.processedChangesFlow.first { it.path == testPath }

            assertEquals(1, index.filesWithWord("hello@world").size)
            assertEquals(1, index.filesWithWord("test#123").size)
            assertEquals(1, index.filesWithWord("foo-bar").size)
        } finally {
            index.closeAsync()
        }
    }

    @Test
    fun `handles unicode characters in words`() = runBlocking {
        val index = Index()
        try {
            val testPath = "/file.txt"
            val monitor = createMockMonitor(testPath)

            index.ReceiveUpdatedTokens(monitor, flowOf("café", "naïve", "日本語"))
            index.processedChangesFlow.first { it.path == testPath }

            assertEquals(1, index.filesWithWord("café").size)
            assertEquals(1, index.filesWithWord("naïve").size)
            assertEquals(1, index.filesWithWord("日本語").size)
        } finally {
            index.closeAsync()
        }
    }

    @Test
    fun `handles rapid sequential updates`() = runBlocking {
        val index = Index()
        try {
            val testPath = "/file.txt"
            val monitor = createMockMonitor(testPath)

            // Send multiple updates rapidly
            index.ReceiveUpdatedTokens(monitor, flowOf("version1"))
            index.ReceiveUpdatedTokens(monitor, flowOf("version2"))
            index.ReceiveUpdatedTokens(monitor, flowOf("version3"))

            // Wait for final version
            index.processedChangesFlow.first { it.path == testPath && it.words?.contains("version3") == true }

            // Should have only the latest version
            assertEquals(0, index.filesWithWord("version1").size)
            assertEquals(0, index.filesWithWord("version2").size)
            assertEquals(1, index.filesWithWord("version3").size)
        } finally {
            index.closeAsync()
        }
    }

    @Test
    fun `handles multiple files being indexed concurrently`() = runBlocking {
        val index = Index()
        try {
            val monitors = (1..10).map { createMockMonitor("/file$it.txt") }

            // Index all files
            monitors.forEachIndexed { i, monitor ->
                index.ReceiveUpdatedTokens(monitor, flowOf("word$i", "common"))
            }

            // Wait for all to be processed
            index.processedChangesFlow.first { it.path == "/file10.txt" }

            // Common word should appear in all files
            val commonResults = index.filesWithWord("common")
            assertTrue(commonResults.size >= 10, "Expected at least 10 files with 'common', got ${commonResults.size}")

            // Each unique word should appear in one file
            for (i in 0..9) {
                val results = index.filesWithWord("word$i")
                assertTrue(results.size >= 1, "word$i should be found in at least one file")
            }
        } finally {
            index.closeAsync()
        }
    }

    @Test
    fun `complex scenario with adds updates and deletes`() = runBlocking {
        val index = Index()
        try {
            val monitor1 = createMockMonitor("/file1.txt")
            val monitor2 = createMockMonitor("/file2.txt")
            val monitor3 = createMockMonitor("/file3.txt")

            // Initial indexing
            index.ReceiveUpdatedTokens(monitor1, flowOf("foo", "bar"))
            index.processedChangesFlow.first { it.path == "/file1.txt" }

            index.ReceiveUpdatedTokens(monitor2, flowOf("bar", "baz"))
            index.processedChangesFlow.first { it.path == "/file2.txt" }

            index.ReceiveUpdatedTokens(monitor3, flowOf("baz", "qux"))
            index.processedChangesFlow.first { it.path == "/file3.txt" }

            // Verify initial state
            assertEquals(1, index.filesWithWord("foo").size)
            assertEquals(2, index.filesWithWord("bar").size)
            assertEquals(2, index.filesWithWord("baz").size)
            assertEquals(1, index.filesWithWord("qux").size)

            // Update file1
            index.ReceiveUpdatedTokens(monitor1, flowOf("foo", "updated"))
            index.processedChangesFlow.first { it.path == "/file1.txt" && it.words?.contains("updated") == true }

            assertEquals(1, index.filesWithWord("bar").size) // Removed from file1
            assertEquals(1, index.filesWithWord("updated").size)

            // Delete file2
            index.ReceiveDeletedFile(monitor2)
            index.processedChangesFlow.first { it.path == "/file2.txt" && it.isDeletion }

            assertEquals(0, index.filesWithWord("bar").size) // Removed from file2
            assertEquals(1, index.filesWithWord("baz").size) // Still in file3

            // Verify final state
            assertTrue(index.filesWithWord("foo").contains("/file1.txt"))
            assertTrue(index.filesWithWord("updated").contains("/file1.txt"))
            assertTrue(index.filesWithWord("baz").contains("/file3.txt"))
            assertTrue(index.filesWithWord("qux").contains("/file3.txt"))
        } finally {
            index.closeAsync()
        }
    }

    @Test
    fun `large number of files and words`() = runBlocking {
        val index = Index()
        try {
            // Index 50 files with various words
            for (i in 0 until 50) {
                val monitor = createMockMonitor("/file$i.txt")
                val words = (0..10).map { "word${i}_$it" } + listOf("common")
                index.ReceiveUpdatedTokens(monitor, flowOf(*words.toTypedArray()))
            }

            // Wait for last file
            index.processedChangesFlow.first { it.path == "/file49.txt" }

            // Common word should appear in many files
            val commonResults = index.filesWithWord("common")
            assertTrue(commonResults.size >= 50, "Expected at least 50 files with 'common', got ${commonResults.size}")

            // Specific words should be found
            assertEquals(1, index.filesWithWord("word0_0").size)
            assertEquals(1, index.filesWithWord("word25_5").size)
            assertEquals(1, index.filesWithWord("word49_10").size)
        } finally {
            index.closeAsync()
        }
    }

    private fun createMockMonitor(path: String): FileSystemMonitor {
        return object : FileSystemMonitor {
            override val entry: FileSystemEntry = FileSystemEntry(path, false)
            override val status: IndexingStatus = IndexingStatus.IDLE
            override suspend fun waitForIndexationFinishedAsync(): IndexingStatus = IndexingStatus.IDLE
            override fun close() {}
        }
    }
}
