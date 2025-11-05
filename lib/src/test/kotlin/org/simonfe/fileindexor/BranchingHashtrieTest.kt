package org.simonfe.fileindexor

import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Test
import kotlin.test.*
import kotlin.time.Duration.Companion.milliseconds

class BranchingHashtrieTest {

    // ========== Basic Operations Tests ==========

    @Test
    fun `empty trie operations`() = runTest(timeout = 500.milliseconds) {
        val trie = BranchingHashtrie<String, Int>()

        assertEquals(0, trie.size)
        assertTrue(trie.isEmpty())
        assertNull(trie["nonexistent"])
        assertFalse(trie.containsKey("nonexistent"))
        assertFalse(trie.containsValue(42))
        assertTrue(trie.keys.isEmpty())
        assertTrue(trie.values.isEmpty())
        assertTrue(trie.entries.isEmpty())
    }

    @Test
    fun `single entry operations`() = runTest(timeout = 500.milliseconds) {
        val trie = BranchingHashtrie<String, Int>()

        trie.set("key1", 100)

        assertEquals(1, trie.size)
        assertFalse(trie.isEmpty())
        assertEquals(100, trie["key1"])
        assertTrue(trie.containsKey("key1"))
        assertTrue(trie.containsValue(100))
        assertEquals(setOf("key1"), trie.keys)
        assertEquals(listOf(100), trie.values.toList())

        trie.remove("key1")

        assertEquals(0, trie.size)
        assertTrue(trie.isEmpty())
        assertNull(trie["key1"])
    }

    @Test
    fun `multiple entries operations`() = runTest(timeout = 500.milliseconds) {
        val trie = BranchingHashtrie<String, String>()

        trie.set("a", "apple")
        trie.set("b", "banana")
        trie.set("c", "cherry")

        assertEquals(3, trie.size)
        assertEquals("apple", trie["a"])
        assertEquals("banana", trie["b"])
        assertEquals("cherry", trie["c"])
        assertTrue(trie.containsKey("a"))
        assertTrue(trie.containsKey("b"))
        assertTrue(trie.containsKey("c"))
        assertFalse(trie.containsKey("d"))
    }

    @Test
    fun `key replacement updates value`() = runTest(timeout = 500.milliseconds) {
        val trie = BranchingHashtrie<String, Int>()

        trie.set("key", 100)
        assertEquals(1, trie.size)
        assertEquals(100, trie["key"])

        trie.set("key", 200)
        assertEquals(1, trie.size) // Size should not increase
        assertEquals(200, trie["key"]) // Value should be updated
    }

    @Test
    fun `remove non-existent key`() = runTest(timeout = 500.milliseconds) {
        val trie = BranchingHashtrie<String, Int>()

        trie.set("key1", 100)

        trie.remove("nonexistent")

        assertEquals(1, trie.size)
        assertEquals(100, trie["key1"])
    }

    @Test
    fun `containsKey and containsValue work correctly`() = runTest(timeout = 500.milliseconds) {
        val trie = BranchingHashtrie<Int, String>()

        trie.set(1, "one")
        trie.set(2, "two")
        trie.set(3, "three")

        assertTrue(trie.containsKey(1))
        assertTrue(trie.containsKey(2))
        assertTrue(trie.containsKey(3))
        assertFalse(trie.containsKey(4))

        assertTrue(trie.containsValue("one"))
        assertTrue(trie.containsValue("two"))
        assertTrue(trie.containsValue("three"))
        assertFalse(trie.containsValue("four"))
    }

    @Test
    fun `map interface properties return correct collections`() = runTest(timeout = 500.milliseconds) {
        val trie = BranchingHashtrie<String, Int>()

        trie.set("a", 1)
        trie.set("b", 2)
        trie.set("c", 3)

        assertEquals(setOf("a", "b", "c"), trie.keys)
        assertEquals(setOf(1, 2, 3), trie.values.toSet())
        assertEquals(3, trie.entries.size)

        val entriesMap = trie.entries.associate { it.key to it.value }
        assertEquals(mapOf("a" to 1, "b" to 2, "c" to 3), entriesMap)
    }

    // ========== Hash Collision Tests ==========

    @Test
    fun `handles keys with same partial hash`() = runTest(timeout = 500.milliseconds) {
        val trie = BranchingHashtrie<TestKey, String>()

        // Create keys with same hash code
        val key1 = TestKey("key1", hashCode = 0x12345678)
        val key2 = TestKey("key2", hashCode = 0x12345678)
        val key3 = TestKey("key3", hashCode = 0x12345678)

        trie.set(key1, "value1")
        trie.set(key2, "value2")
        trie.set(key3, "value3")

        assertEquals(3, trie.size)
        assertEquals("value1", trie[key1])
        assertEquals("value2", trie[key2])
        assertEquals("value3", trie[key3])
    }

    @Test
    fun `handles collisions at different generation levels`() = runTest(timeout = 500.milliseconds) {
        val trie = BranchingHashtrie<TestKey, Int>()

        // Keys that collide at generation 0 (same lower 4 bits)
        val key1 = TestKey("a", hashCode = 0b0000)
        val key2 = TestKey("b", hashCode = 0b10000) // Same lower 4 bits
        val key3 = TestKey("c", hashCode = 0b100000) // Same lower 4 bits

        trie.set(key1, 1)
        trie.set(key2, 2)
        trie.set(key3, 3)

        assertEquals(1, trie[key1])
        assertEquals(2, trie[key2])
        assertEquals(3, trie[key3])
    }

    @Test
    fun `stress test with many hash collisions`() = runTest(timeout = 500.milliseconds) {
        val trie = BranchingHashtrie<TestKey, Int>()

        // Create 20 keys with identical hash codes
        val keys = (1..20).map { TestKey("key$it", hashCode = 42) }

        keys.forEachIndexed { index, key ->
            trie.set(key, index)
        }

        assertEquals(20, trie.size)

        keys.forEachIndexed { index, key ->
            assertEquals(index, trie[key], "Key ${key.name} should have value $index")
        }
    }

    // ========== Node Splitting Tests ==========

    @Test
    fun `no split with exactly 4 entries`() = runTest(timeout = 500.milliseconds) {
        val trie = BranchingHashtrie<String, Int>()

        trie.set("a", 1)
        trie.set("b", 2)
        trie.set("c", 3)
        trie.set("d", 4)

        assertEquals(4, trie.size)
        assertEquals(1, trie["a"])
        assertEquals(2, trie["b"])
        assertEquals(3, trie["c"])
        assertEquals(4, trie["d"])
    }

    @Test
    fun `split triggered with 5th entry`() = runTest(timeout = 500.milliseconds) {
        val trie = BranchingHashtrie<String, Int>()

        // Add 5 entries to trigger split
        trie.set("a", 1)
        trie.set("b", 2)
        trie.set("c", 3)
        trie.set("d", 4)
        trie.set("e", 5)

        assertEquals(5, trie.size)

        // Verify all entries are still accessible after split
        assertEquals(1, trie["a"])
        assertEquals(2, trie["b"])
        assertEquals(3, trie["c"])
        assertEquals(4, trie["d"])
        assertEquals(5, trie["e"])
    }

    @Test
    fun `entries distributed correctly after split`() = runTest(timeout = 500.milliseconds) {
        val trie = BranchingHashtrie<Int, String>()

        // Add entries that will distribute across subnodes
        for (i in 0..10) {
            trie.set(i, "value$i")
        }

        assertEquals(11, trie.size)

        // Verify all entries are accessible
        for (i in 0..10) {
            assertEquals("value$i", trie[i])
        }
    }

    @Test
    fun `multiple splits across generations`() = runTest(timeout = 500.milliseconds) {
        val trie = BranchingHashtrie<Int, Int>()

        // Add many entries to force splits at multiple levels
        for (i in 0..50) {
            trie.set(i, i * 2)
        }

        assertEquals(51, trie.size)

        // Verify all entries
        for (i in 0..50) {
            assertEquals(i * 2, trie[i])
        }
    }

    // ========== Branching/Copy-on-Write Tests ==========

    @Test
    fun `branch creates independent copy`() = runTest(timeout = 500.milliseconds) {
        val original = BranchingHashtrie<String, Int>()

        original.set("a", 1)
        original.set("b", 2)

        val branch = original.branch()

        // Branch should have same initial data
        assertEquals(2, branch.size)
        assertEquals(1, branch["a"])
        assertEquals(2, branch["b"])

        // Modify branch
        branch.set("c", 3)

        // Original is now read-only, should still have 2 entries
        assertEquals(2, original.size)
        assertNull(original["c"])

        // Branch should have new entry
        assertEquals(3, branch.size)
        assertEquals(3, branch["c"])
    }

    @Test
    fun `original becomes read-only after branching`() = runTest(timeout = 500.milliseconds) {
        val original = BranchingHashtrie<String, String>()

        original.set("x", "original")

        val branch = original.branch()

        // Attempt to modify original (should throw exception)
        assertFailsWith<IllegalStateException> {
            original.set("y", "should not appear")
        }

        // Original should still have only one entry (read-only)
        assertEquals(1, original.size)
        assertNull(original["y"])

        // Branch is writable and independent
        branch.set("z", "in branch")
        assertEquals(2, branch.size)
        assertEquals("original", branch["x"])
        assertEquals("in branch", branch["z"])
    }

    @Test
    fun `only branch is writable after branching`() = runTest(timeout = 500.milliseconds) {
        val original = BranchingHashtrie<Int, String>()

        original.set(1, "one")

        val branch = original.branch()

        // Try to modify original (should throw exception)
        assertFailsWith<IllegalStateException> {
            original.set(2, "should not appear")
        }

        // Modify branch (should work)
        branch.set(3, "three in branch")

        // Original should still have only 1 entry
        assertEquals(1, original.size)
        assertEquals("one", original[1])
        assertNull(original[2])
        assertNull(original[3])

        // Branch should have original data plus new entry
        assertEquals(2, branch.size)
        assertEquals("one", branch[1])
        assertNull(branch[2])
        assertEquals("three in branch", branch[3])
    }

    @Test
    fun `multiple branches from same root`() = runTest(timeout = 500.milliseconds) {
        val original = BranchingHashtrie<String, Int>()

        original.set("shared", 100)

        val branch1 = original.branch()
        val branch2 = original.branch()

        branch1.set("b1", 1)
        branch2.set("b2", 2)

        // Each branch is independent
        assertEquals(2, branch1.size)
        assertEquals(100, branch1["shared"])
        assertEquals(1, branch1["b1"])
        assertNull(branch1["b2"])

        assertEquals(2, branch2.size)
        assertEquals(100, branch2["shared"])
        assertNull(branch2["b1"])
        assertEquals(2, branch2["b2"])
    }

    @Test
    fun `branch of a branch`() = runTest(timeout = 500.milliseconds) {
        val original = BranchingHashtrie<String, String>()

        original.set("level0", "original")

        val branch1 = original.branch()
        branch1.set("level1", "branch1")

        val branch2 = branch1.branch()
        branch2.set("level2", "branch2")

        // Original has only level0 (read-only after first branch)
        assertEquals(1, original.size)
        assertTrue(original.containsKey("level0"))

        // Branch1 has level0 and level1 (read-only after creating branch2)
        assertEquals(2, branch1.size)
        assertTrue(branch1.containsKey("level0"))
        assertTrue(branch1.containsKey("level1"))

        // Branch2 has all three
        assertEquals(3, branch2.size)
        assertTrue(branch2.containsKey("level0"))
        assertTrue(branch2.containsKey("level1"))
        assertTrue(branch2.containsKey("level2"))
    }

    // ========== Deep Tree and Edge Case Tests ==========

    @Test
    fun `entries spanning multiple generations`() = runTest(timeout = 500.milliseconds) {
        val trie = BranchingHashtrie<Int, String>()

        // Add entries with diverse hash distributions
        val entries = (0..100).map { it to "value$it" }

        entries.forEach { (key, value) ->
            trie.set(key, value)
        }

        assertEquals(101, trie.size)

        // Verify all entries are accessible
        entries.forEach { (key, value) ->
            assertEquals(value, trie[key])
        }
    }

    @Test
    fun `handles keys with hash code zero`() = runTest(timeout = 500.milliseconds) {
        val trie = BranchingHashtrie<TestKey, String>()

        val key1 = TestKey("zero1", hashCode = 0)
        val key2 = TestKey("zero2", hashCode = 0)

        trie.set(key1, "first")
        trie.set(key2, "second")

        assertEquals(2, trie.size)
        assertEquals("first", trie[key1])
        assertEquals("second", trie[key2])
    }

    @Test
    fun `handles negative hash codes`() = runTest(timeout = 500.milliseconds) {
        val trie = BranchingHashtrie<TestKey, Int>()

        val key1 = TestKey("neg1", hashCode = -1)
        val key2 = TestKey("neg2", hashCode = -12345)
        val key3 = TestKey("neg3", hashCode = Int.MIN_VALUE)

        trie.set(key1, 1)
        trie.set(key2, 2)
        trie.set(key3, 3)

        assertEquals(3, trie.size)
        assertEquals(1, trie[key1])
        assertEquals(2, trie[key2])
        assertEquals(3, trie[key3])
    }

    @Test
    fun `handles large number of entries`() = runTest(timeout = 500.milliseconds) {
        val trie = BranchingHashtrie<Int, Int>()

        // Insert 500 entries
        for (i in 0 until 500) {
            trie.set(i, i * 3)
        }

        assertEquals(500, trie.size)

        // Verify random samples
        assertEquals(0, trie[0])
        assertEquals(30, trie[10])
        assertEquals(300, trie[100])
        assertEquals(1497, trie[499])

        // Remove some entries
        trie.remove(0)
        trie.remove(100)
        trie.remove(499)

        assertEquals(497, trie.size)
        assertNull(trie[0])
        assertNull(trie[100])
        assertNull(trie[499])
    }

    @Test
    fun `iteration over large trie`() = runTest(timeout = 500.milliseconds) {
        val trie = BranchingHashtrie<String, Int>()

        // Add 100 entries
        for (i in 0 until 100) {
            trie.set("key$i", i)
        }

        // Iterate over keys
        val keys = trie.keys.toSet()
        assertEquals(100, keys.size)

        // Iterate over values
        val values = trie.values.toList()
        assertEquals(100, values.size)

        // Iterate over entries
        val entries = trie.entries.toList()
        assertEquals(100, entries.size)
    }

    @Test
    fun `remove from different levels`() = runTest(timeout = 500.milliseconds) {
        val trie = BranchingHashtrie<Int, String>()

        // Add entries to create multi-level tree
        for (i in 0..20) {
            trie.set(i, "value$i")
        }

        val initialSize = trie.size

        // Remove entries
        trie.remove(0)
        trie.remove(10)
        trie.remove(20)

        assertEquals(initialSize - 3, trie.size)
        assertNull(trie[0])
        assertNull(trie[10])
        assertNull(trie[20])

        // Other entries should still exist
        assertEquals("value1", trie[1])
        assertEquals("value15", trie[15])
    }

    // ========== Performance/Integration Tests ==========

    @Test
    fun `sequential insertions and lookups`() = runTest(timeout = 500.milliseconds) {
        val trie = BranchingHashtrie<Int, String>()

        // Sequential insertions
        for (i in 0 until 200) {
            trie.set(i, "seq$i")
        }

        // Sequential lookups
        for (i in 0 until 200) {
            assertEquals("seq$i", trie[i])
        }

        assertEquals(200, trie.size)
    }

    @Test
    fun `mixed operations with branching`() = runTest(timeout = 500.milliseconds) {
        val original = BranchingHashtrie<Int, Int>()

        // Add entries to original
        for (i in 0 until 50) {
            original.set(i, i)
        }

        // Create branch (original becomes read-only)
        val branch = original.branch()

        // Try to modify original (should throw exception on first attempt)
        assertFailsWith<IllegalStateException> {
            for (i in 50 until 75) {
                original.set(i, i)
            }
        }

        // Modify branch (should work)
        for (i in 75 until 100) {
            branch.set(i, i)
        }

        // Remove some from branch
        for (i in 0 until 10) {
            branch.remove(i)
        }

        // Verify final states
        assertEquals(50, original.size) // Original is read-only, still has 50 entries
        assertEquals(65, branch.size) // 50 initial - 10 removed + 25 added

        // Verify specific entries
        assertEquals(5, original[5]) // Original unchanged
        assertNull(original[80]) // Original doesn't have new entries
        assertNull(branch[5]) // Removed from branch
        assertEquals(80, branch[80]) // Added to branch
    }

    // ========== Helper Classes ==========

    /**
     * Test key class with controllable hash code for testing collision scenarios
     */
    data class TestKey(val name: String, private val hashCode: Int) {
        override fun hashCode(): Int = hashCode
        override fun equals(other: Any?): Boolean {
            if (this === other) return true
            if (other !is TestKey) return false
            return name == other.name
        }
    }
}
