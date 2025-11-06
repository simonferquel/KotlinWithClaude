package org.simonfe.fileindexor

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.asFlow
import java.io.InputStream
import kotlinx.coroutines.runBlocking
import java.util.Scanner

class BasicSeparatorTokenizer : Tokenizer{
    override fun Tokenize(input: InputStream): Flow<String> {
        val scanner = Scanner(input)
        // Split on whitespace and punctuation
        scanner.useDelimiter("[\\s\\p{Punct}]+")
        return scanner.asSequence().asFlow()
    }

}
