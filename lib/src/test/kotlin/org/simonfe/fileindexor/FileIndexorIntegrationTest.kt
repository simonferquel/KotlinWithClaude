package org.simonfe.fileindexor

import kotlinx.coroutines.runBlocking
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File
import kotlin.test.*

class FileIndexorIntegrationTest {

    @TempDir
    lateinit var tempDir: File

    // ========== Single File Tests ==========

    @Test
    fun `indexes single file and finds words`() = runBlocking {
        val file = File(tempDir, "test.txt")
        file.writeText("hello world from kotlin")

        val observer = TestObserver()
        val indexor = FileIndexor(observer = observer)
        try {
            val monitor = indexor.monitorFile(file.canonicalPath)

            // Wait for indexing to complete via observer
            observer.awaitChangePublished(file.canonicalPath)

            // Search for words
            val helloFiles = indexor.findFileWithWord("hello")
            assertEquals(1, helloFiles.size)
            assertTrue(helloFiles.contains(file.canonicalPath))

            val worldFiles = indexor.findFileWithWord("world")
            assertEquals(1, worldFiles.size)

            val kotlinFiles = indexor.findFileWithWord("kotlin")
            assertEquals(1, kotlinFiles.size)

            // Word not in file
            val missingFiles = indexor.findFileWithWord("java")
            assertEquals(0, missingFiles.size)
        } finally {
            indexor.close()
        }
    }

    @Test
    fun `monitors file modifications`() = runBlocking {
        val file = File(tempDir, "dynamic.txt")
        file.writeText("initial content")

        val observer = TestObserver()
        val indexor = FileIndexor(observer = observer)
        try {
            val monitor = indexor.monitorFile(file.canonicalPath)

            // Wait for initial indexing
            observer.awaitChangePublished(file.canonicalPath)
            observer.clear()

            // Initial state
            assertEquals(1, indexor.findFileWithWord("initial").size)
            assertEquals(1, indexor.findFileWithWord("content").size)

            // Modify file and wait for modification event
            file.writeText("updated text")
            observer.awaitChangePublished(file.canonicalPath)

            // Old words removed, new words added
            assertEquals(0, indexor.findFileWithWord("initial").size)
            assertEquals(0, indexor.findFileWithWord("content").size)
            assertEquals(1, indexor.findFileWithWord("updated").size)
            assertEquals(1, indexor.findFileWithWord("text").size)
        } finally {
            indexor.close()
        }
    }

    @Test
    fun `detects file deletion`() = runBlocking {
        val file = File(tempDir, "todelete.txt")
        file.writeText("temporary content")

        val observer = TestObserver()
        val indexor = FileIndexor(observer = observer)
        try {
            val monitor = indexor.monitorFile(file.canonicalPath)

            // Wait for initial indexing
            observer.awaitChangePublished(file.canonicalPath)
            observer.clear()

            assertEquals(1, indexor.findFileWithWord("temporary").size)

            // Delete file and wait for deletion events
            file.delete()
            observer.awaitChangePublished(file.canonicalPath)

            assertEquals(0, indexor.findFileWithWord("temporary").size)
        } finally {
            indexor.close()
        }
    }

    @Test
    fun `monitors multiple separate files`() = runBlocking {
        val file1 = File(tempDir, "file1.txt")
        val file2 = File(tempDir, "file2.txt")
        file1.writeText("first file content")
        file2.writeText("second file content")

        val observer = TestObserver()
        val indexor = FileIndexor(observer = observer)
        try {
            val monitor1 = indexor.monitorFile(file1.canonicalPath)
            observer.awaitChangePublished(file1.canonicalPath)

            val monitor2 = indexor.monitorFile(file2.canonicalPath)
            observer.awaitChangePublished(file2.canonicalPath)

            // Common word appears in both files
            val contentFiles = indexor.findFileWithWord("content")
            assertEquals(2, contentFiles.size)
            assertTrue(contentFiles.contains(file1.canonicalPath))
            assertTrue(contentFiles.contains(file2.canonicalPath))

            // Unique words
            assertEquals(1, indexor.findFileWithWord("first").size)
            assertTrue(indexor.findFileWithWord("first").contains(file1.canonicalPath))

            assertEquals(1, indexor.findFileWithWord("second").size)
            assertTrue(indexor.findFileWithWord("second").contains(file2.canonicalPath))
        } finally {
            indexor.close()
        }
    }

    // ========== Directory Tests ==========

    @Test
    fun `indexes entire directory`() = runBlocking {
        // Create multiple files
        val file1 = File(tempDir, "file1.txt")
        val file2 = File(tempDir, "file2.txt")
        val file3 = File(tempDir, "file3.txt")
        file1.writeText("hello from file one")
        file2.writeText("greetings from file two")
        file3.writeText("hello and greetings from file three")

        val observer = TestObserver()
        val indexor = FileIndexor(observer = observer)
        try {
            val monitor = indexor.monitorDirectory(tempDir.canonicalPath)

            // Wait for all files to be indexed
            observer.awaitChangePublished(file1.canonicalPath)
            observer.awaitChangePublished(file2.canonicalPath)
            observer.awaitChangePublished(file3.canonicalPath)

            // Word in multiple files
            val helloFiles = indexor.findFileWithWord("hello")
            assertEquals(2, helloFiles.size)

            val greetingsFiles = indexor.findFileWithWord("greetings")
            assertEquals(2, greetingsFiles.size)

            // Word in single file
            assertEquals(1, indexor.findFileWithWord("one").size)
            assertEquals(1, indexor.findFileWithWord("two").size)
            assertEquals(1, indexor.findFileWithWord("three").size)
        } finally {
            indexor.close()
        }
    }

    @Test
    fun `indexes nested directories recursively`() = runBlocking {
        // Create nested structure
        val subDir1 = File(tempDir, "subdir1")
        val subDir2 = File(subDir1, "subdir2")
        subDir2.mkdirs()

        val rootFile = File(tempDir, "root.txt")
        val sub1File = File(subDir1, "sub1.txt")
        val sub2File = File(subDir2, "sub2.txt")
        rootFile.writeText("root level file")
        sub1File.writeText("first subdirectory file")
        sub2File.writeText("second subdirectory file")

        val observer = TestObserver()
        val indexor = FileIndexor(observer = observer)
        try {
            val monitor = indexor.monitorDirectory(tempDir.canonicalPath)

            // Wait for all files to be indexed
            observer.awaitChangePublished(rootFile.canonicalPath)
            observer.awaitChangePublished(sub1File.canonicalPath)
            observer.awaitChangePublished(sub2File.canonicalPath)

            // All files should be indexed
            assertEquals(1, indexor.findFileWithWord("root").size)
            assertEquals(1, indexor.findFileWithWord("first").size)
            assertEquals(1, indexor.findFileWithWord("second").size)

            // Common word across all files
            val fileWord = indexor.findFileWithWord("file")
            assertEquals(3, fileWord.size)
        } finally {
            indexor.close()
        }
    }

    @Test
    fun `monitors new files in directory`() = runBlocking {
        val initialFile = File(tempDir, "initial.txt")
        initialFile.writeText("initial file")

        val observer = TestObserver()
        val indexor = FileIndexor(observer = observer)
        try {
            val monitor = indexor.monitorDirectory(tempDir.canonicalPath)

            // Wait for initial file to be indexed
            observer.awaitChangePublished(initialFile.canonicalPath)

            // Create new file and wait for events
            val newFile = File(tempDir, "new.txt")
            newFile.writeText("new file added")
            observer.awaitFileCreated(newFile.canonicalPath)
            observer.awaitChangePublished(newFile.canonicalPath)

            assertEquals(1, indexor.findFileWithWord("added").size)

            // Word "file" should now be in 2 files
            val fileResults = indexor.findFileWithWord("file")
            assertTrue(fileResults.size >= 2, "Expected at least 2 files with 'file', got ${fileResults.size}")
        } finally {
            indexor.close()
        }
    }

    @Test
    fun `monitors new files in new subdirectories`() = runBlocking {
        val observer = TestObserver()
        val indexor = FileIndexor(observer = observer)
        try {
            val monitor = indexor.monitorDirectory(tempDir.canonicalPath)

            // Create new subdirectory with file
            val newDir = File(tempDir, "newdir")
            newDir.mkdir()

            val newFile = File(newDir, "newfile.txt")
            newFile.writeText("content in new directory")
            observer.awaitChangePublished(newFile.canonicalPath)

            assertEquals(1, indexor.findFileWithWord("directory").size)
        } finally {
            indexor.close()
        }
    }

    @Test
    fun `monitors file modifications in directory`() = runBlocking {
        val file = File(tempDir, "modify.txt")
        file.writeText("original content")

        val observer = TestObserver()
        val indexor = FileIndexor(observer = observer)
        try {
            val monitor = indexor.monitorDirectory(tempDir.canonicalPath)

            // Wait for initial indexing
            observer.awaitChangePublished(file.canonicalPath)
            observer.clear()

            assertEquals(1, indexor.findFileWithWord("original").size)

            // Modify file and wait for events
            file.writeText("modified content")
            observer.awaitChangePublished(file.canonicalPath)

            assertEquals(0, indexor.findFileWithWord("original").size)
            assertEquals(1, indexor.findFileWithWord("modified").size)
        } finally {
            indexor.close()
        }
    }

    @Test
    fun `monitors file deletions in directory`() = runBlocking {
        val file1 = File(tempDir, "keep.txt")
        val file2 = File(tempDir, "delete.txt")
        file1.writeText("keep this file")
        file2.writeText("delete this file")

        val observer = TestObserver()
        val indexor = FileIndexor(observer = observer)
        try {
            val monitor = indexor.monitorDirectory(tempDir.canonicalPath)

            // Wait for initial indexing
            observer.awaitChangePublished(file1.canonicalPath)
            observer.awaitChangePublished(file2.canonicalPath)
            observer.clear()

            assertEquals(2, indexor.findFileWithWord("file").size)
            assertEquals(1, indexor.findFileWithWord("delete").size)

            // Delete one file and wait for events
            file2.delete()
            observer.awaitChangePublished(file2.canonicalPath)

            assertEquals(0, indexor.findFileWithWord("delete").size)
            assertEquals(1, indexor.findFileWithWord("file").size) // Only in file1 now
            assertEquals(1, indexor.findFileWithWord("keep").size)
        } finally {
            indexor.close()
        }
    }

    // ========== Mixed Scenarios ==========

    @Test
    fun `monitors both files and directories simultaneously`() = runBlocking {
        val singleFile = File(tempDir, "single.txt")
        singleFile.writeText("standalone file")

        val subDir = File(tempDir, "subdir")
        subDir.mkdir()
        val dir1File = File(subDir, "dir1.txt")
        val dir2File = File(subDir, "dir2.txt")
        dir1File.writeText("file in directory one")
        dir2File.writeText("file in directory two")

        val observer = TestObserver()
        val indexor = FileIndexor(observer = observer)
        try {
            val fileMonitor = indexor.monitorFile(singleFile.canonicalPath)
            val dirMonitor = indexor.monitorDirectory(subDir.canonicalPath)

            // Wait for all files to be indexed
            observer.awaitChangePublished(singleFile.canonicalPath)
            observer.awaitChangePublished(dir1File.canonicalPath)
            observer.awaitChangePublished(dir2File.canonicalPath)

            // Word in all files
            val fileResults = indexor.findFileWithWord("file")
            assertEquals(3, fileResults.size)

            // Words specific to each
            assertEquals(1, indexor.findFileWithWord("standalone").size)
            assertEquals(1, indexor.findFileWithWord("one").size)
            assertEquals(1, indexor.findFileWithWord("two").size)
        } finally {
            indexor.close()
        }
    }

    @Test
    fun `handles complex real-world scenario`() = runBlocking {
        // Create a realistic project structure
        val srcDir = File(tempDir, "src")
        val testDir = File(tempDir, "test")
        srcDir.mkdir()
        testDir.mkdir()

        val mainFile = File(srcDir, "Main.kt")
        val utilsFile = File(srcDir, "Utils.kt")
        mainFile.writeText("fun main() { println(\"Hello World\") }")
        utilsFile.writeText("fun util() { println(\"Utility function\") }")
        val mainTestFile = File(testDir, "MainTest.kt")
        mainTestFile.writeText("fun testMain() { assert(true) }")

        val observer = TestObserver()
        val indexor = FileIndexor(observer = observer)
        try {
            val monitor = indexor.monitorDirectory(tempDir.canonicalPath)

            // Wait for all initial files to be indexed
            observer.awaitChangePublished(mainFile.canonicalPath)
            observer.awaitChangePublished(utilsFile.canonicalPath)
            observer.awaitChangePublished(mainTestFile.canonicalPath)
            observer.clear()

            // Search for common programming terms
            assertEquals(3, indexor.findFileWithWord("fun").size)
            assertEquals(2, indexor.findFileWithWord("println").size)
            assertEquals(1, indexor.findFileWithWord("assert").size)
            assertEquals(1, indexor.findFileWithWord("Utility").size)

            // Modify a file
            utilsFile.writeText("fun util() { println(\"Updated utility\") }")
            observer.awaitChangePublished(utilsFile.canonicalPath)
            observer.clear()
            assertEquals(1, indexor.findFileWithWord("Updated").size)

            // Add new file
            val testFile = File(testDir, "UtilsTest.kt")
            testFile.writeText("fun testUtils() { assert(false) }")
            observer.awaitChangePublished(testFile.canonicalPath)
            observer.clear()

            val assertFiles = indexor.findFileWithWord("assert")
            assertTrue(assertFiles.size >= 2, "Expected at least 2 files with 'assert'")
        } finally {
            indexor.close()
        }
    }

    // ========== Edge Cases ==========

    @Test
    fun `skips binary files in directory`() = runBlocking {
        val textFile = File(tempDir, "text.txt")
        textFile.writeText("text file content")
        File(tempDir, "image.png").writeBytes(byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47))
        File(tempDir, "binary.exe").writeBytes(byteArrayOf(0x4D, 0x5A))

        val observer = TestObserver()
        val indexor = FileIndexor(observer = observer)
        try {
            val monitor = indexor.monitorDirectory(tempDir.canonicalPath)

            // Wait for text file to be indexed (binary files won't trigger events)
            observer.awaitChangePublished(textFile.canonicalPath)

            // Only text file should be indexed
            assertEquals(1, indexor.findFileWithWord("text").size)
            assertEquals(1, indexor.findFileWithWord("content").size)
        } finally {
            indexor.close()
        }
    }

    @Test
    fun `handles large directory with many files`() = runBlocking {
        // Create 20 files
        val files = (1..20).map { i ->
            val file = File(tempDir, "file$i.txt")
            file.writeText("content for file number $i")
            file
        }

        val observer = TestObserver()
        val indexor = FileIndexor(observer = observer)
        try {
            val monitor = indexor.monitorDirectory(tempDir.canonicalPath)

            // Wait for all files to be indexed
            files.forEach { file ->
                observer.awaitChangePublished(file.canonicalPath)
            }

            // Common words
            assertEquals(20, indexor.findFileWithWord("content").size)
            assertEquals(20, indexor.findFileWithWord("file").size)
            assertEquals(20, indexor.findFileWithWord("number").size)

            // Unique words
            for (i in 1..20) {
                assertEquals(1, indexor.findFileWithWord(i.toString()).size,
                    "File with number $i should be indexed exactly once")
            }
        } finally {
            indexor.close()
        }
    }

    @Test
    fun `case insensitive search works with real files`() = runBlocking {
        val file = File(tempDir, "case.txt")
        file.writeText("Hello WORLD from Kotlin")

        val observer = TestObserver()
        val indexor = FileIndexor(observer = observer)
        try {
            val monitor = indexor.monitorFile(file.canonicalPath)

            // Wait for file to be indexed
            observer.awaitChangePublished(file.canonicalPath)

            // All case variations should work
            assertEquals(1, indexor.findFileWithWord("hello").size)
            assertEquals(1, indexor.findFileWithWord("HELLO").size)
            assertEquals(1, indexor.findFileWithWord("Hello").size)

            assertEquals(1, indexor.findFileWithWord("world").size)
            assertEquals(1, indexor.findFileWithWord("WORLD").size)

            assertEquals(1, indexor.findFileWithWord("kotlin").size)
            assertEquals(1, indexor.findFileWithWord("Kotlin").size)
        } finally {
            indexor.close()
        }
    }
}
