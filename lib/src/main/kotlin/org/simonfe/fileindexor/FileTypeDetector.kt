package org.simonfe.fileindexor

import java.io.File
import java.nio.file.Files

/**
 * Utility for detecting if a file is a text file that should be indexed.
 */
internal object FileTypeDetector {

    // Common text file extensions
    private val textExtensions = setOf(
        // Source code
        "kt", "kts", "java", "py", "js", "ts", "jsx", "tsx", "c", "cpp", "h", "hpp",
        "cs", "go", "rs", "rb", "php", "swift", "scala", "clj", "groovy", "r",

        // Markup and config
        "html", "htm", "xml", "json", "yaml", "yml", "toml", "ini", "properties",
        "conf", "config", "gradle", "maven",

        // Documentation
        "md", "txt", "rst", "adoc", "tex",

        // Shell and scripts
        "sh", "bash", "zsh", "fish", "bat", "ps1", "cmd",

        // Web
        "css", "scss", "sass", "less", "sql",

        // Other
        "log", "csv", "tsv", "gitignore", "dockerignore", "editorconfig"
    )

    /**
     * Determines if a file should be indexed based on its content type and extension.
     *
     * @param file The file to check
     * @return true if the file is likely a text file, false otherwise
     */
    fun isTextFile(file: File): Boolean {
        if (!file.exists() || !file.isFile) {
            return false
        }

        // Check by extension first (fast)
        val extension = file.extension.lowercase()
        if (extension in textExtensions) {
            return true
        }

        // Special case for files without extensions (common in Unix: README, LICENSE, Makefile, etc.)
        if (extension.isEmpty()) {
            val name = file.name.lowercase()
            if (name in setOf("readme", "license", "makefile", "dockerfile", "gemfile", "rakefile")) {
                return true
            }
        }

        // Try to detect MIME type
        try {
            val contentType = Files.probeContentType(file.toPath())
            if (contentType != null && contentType.startsWith("text/")) {
                return true
            }
        } catch (_: Exception) {
            // If we can't probe content type, fall back to extension check
        }

        // Default to false for unknown types (conservative approach)
        return false
    }
}
