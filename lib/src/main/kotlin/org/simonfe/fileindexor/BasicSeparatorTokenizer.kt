package org.simonfe.fileindexor

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.asFlow
import java.io.InputStream
import java.util.Scanner

/**
 * A basic tokenizer that splits text on whitespace and punctuation characters.
 *
 * This tokenizer uses a simple approach to word extraction:
 * - Splits on any whitespace characters (spaces, tabs, newlines, etc.)
 * - Splits on any punctuation characters (defined by `\p{Punct}`)
 * - Returns all non-empty tokens
 *
 * For example, the text "Hello, world! How are you?" would be tokenized as:
 * ["Hello", "world", "How", "are", "you"]
 *
 * This is the default tokenizer used by [FileIndexor] when no custom tokenizer is provided.
 *
 * Example usage:
 * ```kotlin
 * val tokenizer = BasicSeparatorTokenizer()
 * val indexor = FileIndexor(tokenizer = tokenizer)
 * ```
 */
class BasicSeparatorTokenizer : Tokenizer{
    /**
     * Tokenizes the input stream by splitting on whitespace and punctuation.
     *
     * @param input The input stream to tokenize.
     * @param path The file path (not used by this implementation but required by the interface).
     * @return A flow of tokens extracted from the input.
     */
    override fun tokenize(input: InputStream, path: String): Flow<String> {
        val scanner = Scanner(input)
        // Split on whitespace and punctuation
        scanner.useDelimiter("[\\s\\p{Punct}]+")
        return scanner.asSequence().asFlow()
    }

}
