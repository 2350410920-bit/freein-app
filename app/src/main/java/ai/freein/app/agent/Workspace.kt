package ai.freein.app.agent

import java.io.File
import java.io.IOException

/**
 * The only directory the agent may touch: a folder inside the app's private storage.
 * Every path is resolved to a canonical file and checked against the root, so ".." and
 * absolute paths cannot escape it.
 */
class Workspace(val root: File) {

    private val rootPath: String = root.canonicalFile.absolutePath

    init {
        root.mkdirs()
    }

    fun resolve(path: String): File {
        val trimmed = path.trim()
        if (trimmed.isEmpty()) throw IOException("path is empty")
        val candidate = File(trimmed).let { if (it.isAbsolute) it else File(root, trimmed) }
        val canonical = candidate.canonicalFile
        val resolved = canonical.absolutePath
        if (resolved != rootPath && !resolved.startsWith(rootPath + File.separator)) {
            throw IOException("refused: $path is outside the workspace")
        }
        return canonical
    }

    fun exists(path: String): Boolean = resolve(path).isFile

    fun list(path: String): List<String> {
        val dir = resolve(path.ifBlank { "." })
        if (!dir.exists()) throw IOException("no such directory: $path")
        if (!dir.isDirectory) throw IOException("not a directory: $path")
        val entries = mutableListOf<String>()
        dir.walkTopDown()
            .onEnter { it.absolutePath == rootPath || !it.name.startsWith(".git") }
            .take(400)
            .forEach { file ->
                val relative = file.absolutePath.removePrefix(rootPath).removePrefix(File.separator)
                if (relative.isEmpty()) return@forEach
                entries.add(if (file.isDirectory) "$relative/" else "$relative (${file.length()} bytes)")
            }
        return entries.sorted()
    }

    fun read(path: String): String {
        val file = resolve(path)
        if (!file.isFile) throw IOException("not a file: $path")
        val text = file.readText()
        return if (text.length > 200_000) text.take(200_000) + "\n… truncated at 200000 characters" else text
    }

    fun write(path: String, content: String): File {
        val file = resolve(path)
        file.parentFile?.mkdirs()
        file.writeText(content)
        return file
    }

    /**
     * Sign-out empties the folder. A code is a person, and the next code must not inherit the last
     * person's files - so this deletes what is there and seeds the folder again.
     */
    fun clear() {
        root.listFiles()?.forEach { it.deleteRecursively() }
        seed()
    }

    /** Seeds a couple of files so the workspace is not empty on first launch. */
    fun seed() {
        if (root.listFiles()?.isNotEmpty() == true) return
        write(
            "README.md",
            """
            # Your freein workspace

            Everything here lives inside the app's private storage. The agent can only
            read and write inside this folder, and it asks before every write or shell
            command.

            Try: "read notes.txt and add milk to the list"
            """.trimIndent(),
        )
        write("notes.txt", "Shopping list\n- coffee\n- oat milk\n")
    }
}
