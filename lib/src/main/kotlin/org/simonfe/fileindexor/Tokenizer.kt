package org.simonfe.fileindexor

import kotlinx.coroutines.flow.Flow
import java.io.InputStream

interface Tokenizer {
    fun Tokenize(input: InputStream) : Flow<String>
}