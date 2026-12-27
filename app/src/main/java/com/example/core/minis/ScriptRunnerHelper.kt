package com.example.core.minis

import com.example.domain.model.MinisItem
import com.example.domain.model.ScriptRunRequest
import java.io.File

object ScriptRunnerHelper {

    fun shellQuote(value: String): String = "'" + value.replace("'", "'\"'\"'") + "'"

    fun detectRequiredBinary(scriptAssetPath: String): String? {
        val ext = scriptAssetPath.substringAfterLast('.', "").lowercase()
        return when (ext) {
            "py" -> "python3"
            "js", "mjs", "ts" -> "node"
            "sh", "bash" -> "sh"
            else -> null
        }
    }

    fun isBinaryAvailable(binary: String): Boolean {
        val pathEnv = System.getenv("PATH") ?: "/system/bin:/system/xbin:/data/data/com.termux/files/usr/bin"
        val candidates = pathEnv.split(":").filter { it.isNotBlank() } +
            listOf("/data/data/com.termux/files/usr/bin", "/system/bin")
        return candidates.distinct().any { dir ->
            val f = File(dir, binary)
            f.exists() && f.canExecute()
        }
    }

    fun buildRunRequest(
        item: MinisItem,
        scriptAssetPath: String,
        materializedScriptFile: File,
        workingDir: String,
    ): ScriptRunRequest {
        val scriptName = scriptAssetPath.substringAfterLast('/')
        val interpreter = detectRequiredBinary(scriptAssetPath)
        val missing = if (interpreter != null && interpreter != "sh" && !isBinaryAvailable(interpreter)) {
            listOf(interpreter)
        } else {
            emptyList()
        }
        val quotedPath = shellQuote(materializedScriptFile.absolutePath)
        val command = when (interpreter) {
            "python3" -> "python3 $quotedPath"
            "node" -> "node $quotedPath"
            "sh" -> "sh $quotedPath"
            else -> "sh $quotedPath"
        }
        return ScriptRunRequest(
            itemTitle = item.title,
            scriptName = scriptName,
            shellCommand = command,
            workingDir = workingDir,
            missingTools = missing,
            requiredEnvVars = item.requiredEnvVars,
        )
    }

    fun isSafeRelativeAssetPath(path: String): Boolean {
        if (!path.startsWith("minis/")) return false
        if (path.contains("..") || path.contains("\\") || path.contains('\u0000')) return false
        return true
    }

    fun isSafeSlug(slug: String): Boolean {
        return slug.matches(Regex("^[a-z0-9][a-z0-9._-]{0,63}$"))
    }
}
