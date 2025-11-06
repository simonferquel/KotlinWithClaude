package org.simonfe.fileindexor

import kotlinx.coroutines.flow.Flow
import java.io.InputStream

interface Tokenizer {
    fun tokenize(input: InputStream, path: String) : Flow<String>
}