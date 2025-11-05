package org.simonfe.fileindexor

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.asFlow
import java.io.InputStream
import kotlinx.coroutines.runBlocking
import java.util.Scanner

class BasicSeparatorTokenizer : Tokenizer{
    override fun Tokenize(input: InputStream): Flow<String> {
        val scanner = Scanner(input)
        return scanner.asSequence().asFlow();
    }

}
