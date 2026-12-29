package ai.freein.app.agent

import ai.freein.app.net.FunctionDef
import ai.freein.app.net.ToolDef
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject
import java.io.File
import java.io.IOException
import java.util.concurrent.TimeUnit

data class ToolResult(val ok: Boolean, val output: String)

object Tools {
    const val LIST_FILES = "list_files"
    const val READ_FILE = "read_file"
    const val WRITE_FILE = "write_file"
    const val RUN_SHELL = "run_shell"

    fun needsApproval(name: String): Boolean = name == WRITE_FILE || name == RUN_SHELL

    val defs: List<ToolDef> = listOf(
        ToolDef(
            function = FunctionDef(
                name = LIST_FILES,
                description = "List files and folders in the workspace.",
                parameters = buildJsonObject {
                    put("type", "object")
                    putJsonObject("properties") {
                        putJsonObject("path") {
                            put("type", "string")
                            put("description", "Folder relative to the workspace root. Defaults to the root.")
                        }
                    }
                },
            ),
        ),
        ToolDef(
            function = FunctionDef(
                name = READ_FILE,
                description = "Read a text file from the workspace.",
                parameters = buildJsonObject {
                    put("type", "object")
                    putJsonObject("properties") {
                        putJsonObject("path") {
                            put("type", "string")
                            put("description", "File path relative to the workspace root.")
                        }
                    }
                    putJsonArray("required") { add(JsonPrimitive("path")) }
                },
            ),
        ),
        ToolDef(
            function = FunctionDef(
                name = WRITE_FILE,
                description = "Create or replace a text file in the workspace. The user sees the diff and must approve.",
                parameters = buildJsonObject {
                    put("type", "object")
                    putJsonObject("properties") {
                        putJsonObject("path") {
                            put("type", "string")
                            put("description", "File path relative to the workspace root.")
                        }
                        putJsonObject("content") {
                            put("type", "string")
                            put("description", "Full new contents of the file.")
                        }
                    }
                    putJsonArray("required") { add(JsonPrimitive("path")); add(JsonPrimitive("content")) }
                },
            ),
        ),
        ToolDef(
            function = FunctionDef(
                name = RUN_SHELL,
                description = "Run a shell command with the workspace as the working directory. The user sees the command and must approve.",
                parameters = buildJsonObject {
                    put("type", "object")
                    putJsonObject("properties") {
                        putJsonObject("command") {
                            put("type", "string")
                            put("description", "Command to run with /system/bin/sh -c.")
                        }
                    }
                    putJsonArray("required") { add(JsonPrimitive("command")) }
                },
            ),
        ),
    )

    suspend fun execute(name: String, args: JsonObject, workspace: Workspace): ToolResult =
        withContext(Dispatchers.IO) {
            try {
                when (name) {
                    LIST_FILES -> {
                        val path = args.string("path") ?: "."
                        val entries = workspace.list(path)
                        ToolResult(true, if (entries.isEmpty()) "(empty)" else entries.joinToString("\n"))
                    }
                    READ_FILE -> {
                        val path = args.string("path") ?: throw IOException("path is required")
                        ToolResult(true, workspace.read(path))
                    }
                    WRITE_FILE -> {
                        val path = args.string("path") ?: throw IOException("path is required")
                        val content = args.string("content") ?: ""
                        workspace.write(path, content)
                        ToolResult(true, "wrote ${content.length} characters to $path")
                    }
                    RUN_SHELL -> {
                        val command = args.string("command") ?: throw IOException("command is required")
                        val result = Shell.run(command, workspace.root)
                        ToolResult(result.exitCode == 0, "exit ${result.exitCode}\n${result.output}".trim())
                    }
                    else -> ToolResult(false, "unknown tool: $name")
                }
            } catch (e: Exception) {
                ToolResult(false, e.message ?: e.toString())
            }
        }
}

object Shell {
    data class Result(val exitCode: Int, val output: String)

    fun run(command: String, cwd: File, timeoutMs: Long = 30_000): Result {
        val builder = ProcessBuilder("/system/bin/sh", "-c", command)
        builder.directory(cwd)
        builder.redirectErrorStream(true)
        builder.environment().apply {
            put("HOME", cwd.absolutePath)
            put("TMPDIR", cwd.absolutePath)
            put("PATH", "/system/bin:/system/xbin")
        }
        val process = builder.start()
        val output = StringBuilder()
        val reader = Thread {
            try {
                process.inputStream.bufferedReader().forEachLine { line ->
                    synchronized(output) {
                        if (output.length < 32_000) output.append(line).append('\n')
                    }
                }
            } catch (_: Exception) {
            }
        }
        reader.isDaemon = true
        reader.start()
        val finished = process.waitFor(timeoutMs, TimeUnit.MILLISECONDS)
        if (!finished) {
            process.destroyForcibly()
            reader.join(1_000)
            return Result(-1, synchronized(output) { output.toString() } + "\n(timed out after ${timeoutMs / 1000}s)")
        }
        reader.join(1_000)
        return Result(process.exitValue(), synchronized(output) { output.toString() }.trimEnd())
    }
}

internal fun JsonObject.string(key: String): String? =
    (this[key] as? JsonPrimitive)?.takeIf { it.isString }?.content
