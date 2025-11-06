package org.simonfe.fileindexor

import kotlinx.coroutines.flow.Flow
import java.io.InputStream

/**
 * Interface for extracting words (tokens) from file content.
 *
 * A tokenizer reads an input stream and produces a flow of string tokens that represent
 * individual words or terms to be indexed. Implementations can define custom logic for
 * word boundaries, filtering, and normalization.
 *
 * Example implementation:
 * ```kotlin
 * class CustomTokenizer : Tokenizer {
 *     override fun tokenize(input: InputStream, path: String): Flow<String> {
 *         return flow {
 *             input.bufferedReader().useLines { lines ->
 *                 lines.forEach { line ->
 *                     line.split(" ").forEach { word ->
 *                         if (word.isNotBlank()) {
 *                             emit(word)
 *                         }
 *                     }
 *                 }
 *             }
 *         }
 *     }
 * }
 * ```
 */
interface Tokenizer {
    /**
     * Extracts tokens from the provided input stream.
     *
     * This method should read the input stream and produce a flow of tokens (words) that
     * will be indexed. The implementation is responsible for:
     * - Defining word boundaries
     * - Filtering unwanted characters or tokens
     * - Any normalization (note: case normalization is handled by the index)
     *
     * @param input The input stream containing the file content to tokenize.
     * @param path The path of the file being tokenized (can be used for context or logging).
     * @return A flow of string tokens extracted from the input.
     */
    fun tokenize(input: InputStream, path: String) : Flow<String>
}