package org.simonfe.fileindexor

import java.util.LinkedList

/**
 * A persistent hash trie data structure that supports efficient branching (copy-on-write).
 *
 * This data structure provides:
 * - O(log n) lookup, insert, and delete operations
 * - Efficient structural sharing between branches
 * - Thread-safe reads from different branches
 * - Copy-on-write semantics for modifications
 *
 * The trie uses a hash-based structure with up to 8 levels, where each level uses 4 bits
 * of the key's hash code to determine the path through the trie.
 *
 * This is an internal implementation detail used by [Index] to maintain concurrent versions
 * of the index state.
 *
 * @param K The type of keys maintained by this trie.
 * @param V The type of mapped values.
 * @param branchId An internal identifier for tracking which branch this trie belongs to.
 */
internal class BranchingHashtrie<K, V>(private val branchId: Int = 0) : Map<K, V> {

    private var hasBeenBranchedFrom = false

    private companion object{
        // each generation in the trie has corresponds to a 4bit partial hash
        const val PARTIAL_HASH_SIZE = 4
        // which corresponds to 8 maximum generations in the trie
        const val MAX_GENERATIONS = 8
        // if we are not on the leafest generation, we are going to split once we reach MaxSizeBeforeSplit entries
        const val MAX_SIZE_BEFORE_SPLIT = 4

        const val PARTIAL_HASH_MASK = 0xF // 4 least significant bits
        const val SUBNODES_COUNT = PARTIAL_HASH_MASK+1

        fun partialHash(fullHash: Int, generation: Int) : Int {
            val unMasked = (fullHash ushr (generation * PARTIAL_HASH_SIZE))
            return unMasked and PARTIAL_HASH_MASK
        }
    }

    private class Entry<K,V>(override val key: K, override val value:V) : Map.Entry<K,V>

    private class Node<K,V>(val generation: Int, val branchId: Int){
        fun containsKey(key: K, completeHashCode: Int): Boolean {
            // first find entry in local entries
            if(directValues.any { e -> e.key == key }){
                return true
            }
            val currentGenerationHash = partialHash(completeHashCode, generation)
            val subnode = subnodes[currentGenerationHash]
            return subnode?.containsKey(key, completeHashCode) ?: false
        }
        fun containsValue(value: V): Boolean {
            // first find entry in local entries
            if(directValues.any { e -> e.value == value }){
                return true
            }
            return subnodes.any { n -> n?.containsValue(value) == true }
        }


        fun get(key: K, completeHashCode: Int): V? {
            // first find entry in local entries
            val directFound = directValues.firstOrNull { e -> e.key == key }?.value
            if(directFound != null){
                return directFound
            }
            val currentGenerationHash = partialHash(completeHashCode, generation)
            val subnode = subnodes[currentGenerationHash]
            return subnode?.get(key, completeHashCode)
        }

        private fun setInPlace(key: K, value: V){
            if(subnodes.all { n->n == null }) {
                setDirectValueInPlace(key, value)
                if(directValues.size>MAX_SIZE_BEFORE_SPLIT){
                    split()
                }
                return
            }

            val partialHashCode = partialHash(key.hashCode(), generation)
            val subnode = ensureSubnode(partialHashCode)
            subnodes[partialHashCode] = subnode.set(key, value, branchId)
        }

        private fun removeInPlace(key: K){
            if(subnodes.all { n->n == null }) {
                directValues.removeIf { entry -> entry.key == key }
                return
            }

            val partialHashCode = partialHash(key.hashCode(), generation)
            val subnode = ensureSubnode(partialHashCode)
            subnodes[partialHashCode] = subnode.remove(key, branchId)
        }

        private fun split() {
            if(generation>=MAX_GENERATIONS-1){
                return
            }
            directValues.forEach { entry->
                val partialHashCode = partialHash(entry.key.hashCode(), generation)
                val subNode = ensureSubnode(partialHashCode)
                subNode.setInPlace(entry.key, entry.value)
            }
            directValues.clear()
        }

        private fun ensureSubnode(partialHashCode: Int): Node<K, V> {
            var subNode = subnodes[partialHashCode]
            if (subNode == null) {
                subNode = Node(generation + 1, branchId)
                subnodes[partialHashCode] = subNode
            }
            return subNode
        }

        private fun setDirectValueInPlace(key: K, value: V) {
            // remove any entry with the same key
            directValues.removeIf { entry -> entry.key == key }
            directValues.add(Entry(key, value))
        }

        fun set(key: K, value: V, branchId: Int): Node<K, V> {
            if(branchId == this.branchId){
                setInPlace(key, value)
                return this
            }
            val newNode = branch(branchId)
            newNode.setInPlace(key, value)
            return newNode
        }

        private fun branch(branchId: Int): Node<K, V> {
            val newNode = Node<K, V>(generation, branchId)
            newNode.directValues.addAll(directValues)
            subnodes.copyInto(newNode.subnodes)
            return newNode
        }

        fun remove(key: K, branchId: Int): Node<K, V> {
            if(branchId == this.branchId){
                removeInPlace(key)
                return this
            }
            val newNode = branch(branchId)
            newNode.removeInPlace(key)
            return newNode
        }

        private val subnodes = arrayOfNulls<Node<K, V>>(SUBNODES_COUNT)
        private val directValues = LinkedList<Map.Entry<K, V>>()
        val size: Int
            get (){
                // if local values is not empty, we are on a non split node, so no need to look at subnodes sizes
                val valuesSize = directValues.size
                if(valuesSize != 0){
                    return valuesSize
                }
                return subnodes.sumOf { n->n?.size ?:0 }
            }
        val keys: Set<K>
            get(){
                if(directValues.isEmpty()){
                    return subnodes.mapNotNull { n -> n?.keys }.reduce { acc, value -> acc.union(value) }
                }
                return directValues.map { e -> e.key }.toSet()
            }

        val values: Collection<V>
            get(){
                if(directValues.isEmpty()){
                    return subnodes.mapNotNull { n -> n?.values }.flatten()
                }
                return directValues.map { e->e.value }
            }
        val entries: Set<Map.Entry<K, V>>
            get(){
                if(directValues.isEmpty()){
                    return subnodes.mapNotNull { n -> n?.entries }.reduce { acc, value -> acc.union(value) }
                }
                return directValues.toSet()
            }
    }

    private var root: Node<K,V>? = null

    // Map interface
    override val size: Int
        get() { return root?.size ?: 0}

    override val keys: Set<K>
        get() { return root?.keys ?: emptySet()}
    override val values: Collection<V>
        get() { return root?.values ?: emptyList()}
    override val entries: Set<Map.Entry<K, V>>
        get() { return root?.entries ?: emptySet()}

    override fun isEmpty(): Boolean {
        return size == 0
    }

    override fun containsKey(key: K): Boolean {
        val r = root ?: return false
        val hashCode = key.hashCode()
        return r.containsKey(key, hashCode)
    }

    override fun containsValue(value: V): Boolean {
        return root?.containsValue(value) ?: false
    }

    override fun get(key: K): V? {
        return root?.get(key, key.hashCode())
    }

    fun set(key:K, value: V){
        if(hasBeenBranchedFrom){
            throw IllegalStateException("Cannot modify a BranchingHashtrie after it has been branched from. The trie is now read-only.")
        }
        if(root == null){
            root = Node(0, branchId)
        }
        root = root!!.set(key, value, branchId)
    }

    fun remove(key: K){
        if(hasBeenBranchedFrom){
            throw IllegalStateException("Cannot modify a BranchingHashtrie after it has been branched from. The trie is now read-only.")
        }
        if(root == null){
            root = Node(0, branchId)
        }
        root = root!!.remove(key, branchId)
    }

    fun branch(): BranchingHashtrie<K,V>{
        hasBeenBranchedFrom = true
        val result = BranchingHashtrie<K,V>(branchId+1)
        result.root = root
        return result
    }
}