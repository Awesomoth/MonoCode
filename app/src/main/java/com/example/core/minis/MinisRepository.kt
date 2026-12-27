package com.example.core.minis

import android.content.Context
import android.net.Uri
import androidx.documentfile.provider.DocumentFile
import com.example.data.local.MinisDao
import com.example.data.local.MinisItemEntity
import com.example.data.local.QuickNoteDao
import com.example.data.local.QuickNoteEntity
import com.example.data.local.SecureVault
import com.example.data.local.WorkspaceEntity
import com.example.domain.model.MinisCompat
import com.example.domain.model.MinisItem
import com.example.domain.model.MinisItemType
import com.example.domain.model.OllamaBridgeStatus
import com.example.domain.model.QuickNote
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.util.UUID

class MinisRepository(
    private val context: Context,
    private val minisDao: MinisDao,
    private val quickNoteDao: QuickNoteDao,
) {
    private val keyPrefs by lazy {
        context.getSharedPreferences("monocodes_minis_keys_v1", Context.MODE_PRIVATE)
    }

    val itemsFlow: Flow<List<MinisItem>> = minisDao.observeItems().map { list ->
        list.map { it.toDomain() }
    }

    val notesFlow: Flow<List<QuickNote>> = quickNoteDao.observeNotes().map { list ->
        list.map { it.toDomain() }
    }

    suspend fun seedCatalogIfNeeded() = withContext(Dispatchers.IO) {
        val raw = runCatching {
            context.assets.open("minis/catalog.json").bufferedReader(Charsets.UTF_8).use { it.readText() }
        }.getOrNull() ?: return@withContext

        val entities = parseCatalogJson(raw, nowMs = System.currentTimeMillis())
        if (entities.isNotEmpty()) {
            minisDao.insertIfAbsent(entities)
        }
    }

    suspend fun readAssetMarkdown(localAssetPath: String): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            require(ScriptRunnerHelper.isSafeRelativeAssetPath(localAssetPath)) {
                "Blocked unsafe asset path: $localAssetPath"
            }
            context.assets.open(localAssetPath).bufferedReader(Charsets.UTF_8).use { it.readText() }
        }
    }

    suspend fun setBookmarked(itemId: String, bookmarked: Boolean) = withContext(Dispatchers.IO) {
        minisDao.setBookmarked(itemId, bookmarked)
    }

    suspend fun createOrUpdateNote(
        id: String? = null,
        title: String,
        bodyMarkdown: String,
        linkedSkillSlug: String? = null,
        isPinned: Boolean = false,
    ): QuickNote = withContext(Dispatchers.IO) {
        val cleanTitle = title.trim().ifBlank { "Untitled Note" }
        val noteId = id ?: UUID.randomUUID().toString()
        val now = System.currentTimeMillis()
        val entity = QuickNoteEntity(
            id = noteId,
            title = cleanTitle,
            bodyMarkdown = bodyMarkdown,
            linkedSkillSlug = linkedSkillSlug,
            isPinned = isPinned,
            updatedAt = now,
        )
        quickNoteDao.upsertNote(entity)
        entity.toDomain()
    }

    suspend fun toggleNotePinned(note: QuickNote) = withContext(Dispatchers.IO) {
        quickNoteDao.setPinned(note.id, !note.isPinned, System.currentTimeMillis())
    }

    suspend fun deleteNote(noteId: String) = withContext(Dispatchers.IO) {
        quickNoteDao.deleteNote(noteId)
    }

    /**
     * Copies a skill (SKILL.md + bundled scripts/references) or workflow case into the
     * active workspace so both MonoCodes and external agents (Antigravity / Termux) can use it.
     */
    suspend fun installToWorkspace(
        item: MinisItem,
        workspace: WorkspaceEntity,
    ): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            require(ScriptRunnerHelper.isSafeSlug(item.slug)) { "Invalid item slug: ${item.slug}" }
            require(ScriptRunnerHelper.isSafeRelativeAssetPath(item.localAssetPath)) {
                "Invalid asset path: ${item.localAssetPath}"
            }

            val mainContent = context.assets.open(item.localAssetPath)
                .bufferedReader(Charsets.UTF_8).use { it.readText() }

            val targetRelPath = if (item.itemType == MinisItemType.SKILL) {
                ".agents/skills/${item.slug}/SKILL.md"
            } else {
                "workflows/${item.slug}.md"
            }

            if (workspace.isSafTree) {
                val rootUri = Uri.parse(workspace.pathOrUri)
                val rootDoc = DocumentFile.fromTreeUri(context, rootUri)
                    ?: error("Workspace folder permission expired. Re-open the folder first.")
                writeSafRelative(rootDoc, targetRelPath, mainContent)
                item.scripts.forEach { assetPath ->
                    if (ScriptRunnerHelper.isSafeRelativeAssetPath(assetPath)) {
                        val sub = assetPath.substringAfter("minis/skills/${item.slug}/", "")
                        if (sub.isNotBlank() && !sub.contains("..")) {
                            val txt = context.assets.open(assetPath).bufferedReader(Charsets.UTF_8).use { it.readText() }
                            writeSafRelative(rootDoc, ".agents/skills/${item.slug}/$sub", txt)
                        }
                    }
                }
                item.references.forEach { assetPath ->
                    if (ScriptRunnerHelper.isSafeRelativeAssetPath(assetPath)) {
                        val sub = assetPath.substringAfter("minis/skills/${item.slug}/", "")
                        if (sub.isNotBlank() && !sub.contains("..")) {
                            val txt = context.assets.open(assetPath).bufferedReader(Charsets.UTF_8).use { it.readText() }
                            writeSafRelative(rootDoc, ".agents/skills/${item.slug}/$sub", txt)
                        }
                    }
                }
            } else {
                val root = File(workspace.pathOrUri)
                if (!root.exists()) error("Workspace folder not found: ${workspace.pathOrUri}")
                val targetFile = safeResolve(root, targetRelPath)
                targetFile.parentFile?.mkdirs()
                targetFile.writeText(mainContent, Charsets.UTF_8)
                (item.scripts + item.references).forEach { assetPath ->
                    if (ScriptRunnerHelper.isSafeRelativeAssetPath(assetPath)) {
                        val sub = assetPath.substringAfter("minis/skills/${item.slug}/", "")
                        if (sub.isNotBlank() && !sub.contains("..")) {
                            val txt = context.assets.open(assetPath).bufferedReader(Charsets.UTF_8).use { it.readText() }
                            val dest = safeResolve(root, ".agents/skills/${item.slug}/$sub")
                            dest.parentFile?.mkdirs()
                            dest.writeText(txt, Charsets.UTF_8)
                        }
                    }
                }
            }

            minisDao.setInstalled(item.id, true)
            targetRelPath
        }
    }

    suspend fun materializeScriptForRun(
        item: MinisItem,
        scriptAssetPath: String,
    ): Result<File> = withContext(Dispatchers.IO) {
        runCatching {
            require(ScriptRunnerHelper.isSafeSlug(item.slug)) { "Invalid slug" }
            require(ScriptRunnerHelper.isSafeRelativeAssetPath(scriptAssetPath)) { "Unsafe script path" }
            val runDir = File(context.filesDir, "minis_scripts/${item.slug}").apply { mkdirs() }
            val scriptName = scriptAssetPath.substringAfterLast('/')
            val outFile = safeResolve(runDir, scriptName)
            val content = context.assets.open(scriptAssetPath).bufferedReader(Charsets.UTF_8).use { it.readText() }
            outFile.writeText(content, Charsets.UTF_8)
            outFile.setExecutable(true, true)
            outFile
        }
    }

    fun buildQuickPrompt(item: MinisItem, markdownBody: String): String {
        return buildQuickPromptText(item, markdownBody)
    }

    fun saveEncryptedEnvKey(envVarName: String, plainValue: String): Result<Unit> = runCatching {
        val cleanName = envVarName.trim().uppercase()
        require(cleanName.matches(Regex("^[A-Z0-9_]{2,64}$"))) { "Invalid key name: $envVarName" }
        val (cipherB64, ivB64) = SecureVault.encrypt(plainValue.trim())
        keyPrefs.edit()
            .putString("v_$cleanName", cipherB64)
            .putString("iv_$cleanName", ivB64)
            .apply()
    }

    fun hasEnvKey(envVarName: String): Boolean {
        val cleanName = envVarName.trim().uppercase()
        return keyPrefs.contains("v_$cleanName") && keyPrefs.contains("iv_$cleanName")
    }

    fun removeEnvKey(envVarName: String) {
        val cleanName = envVarName.trim().uppercase()
        keyPrefs.edit().remove("v_$cleanName").remove("iv_$cleanName").apply()
    }

    /**
     * Read-only health check for the user's local Termux Ollama server (Goal 2 prep).
     * Never sends user files or prompts—only queries GET /api/tags on localhost.
     */
    suspend fun checkLocalOllama(endpointUrl: String = "http://127.0.0.1:11434"): OllamaBridgeStatus =
        withContext(Dispatchers.IO) {
            val cleanUrl = endpointUrl.trim().trimEnd('/')
            runCatching {
                val url = URL("$cleanUrl/api/tags")
                val conn = (url.openConnection() as HttpURLConnection).apply {
                    requestMethod = "GET"
                    connectTimeout = 2500
                    readTimeout = 2500
                }
                try {
                    val code = conn.responseCode
                    if (code !in 200..299) {
                        return@withContext OllamaBridgeStatus(
                            endpointUrl = cleanUrl,
                            isChecking = false,
                            isReachable = false,
                            detail = "Server responded with HTTP $code.",
                        )
                    }
                    val body = conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
                    val models = parseOllamaModels(body)
                    OllamaBridgeStatus(
                        endpointUrl = cleanUrl,
                        isChecking = false,
                        isReachable = true,
                        models = models,
                        detail = if (models.isEmpty()) {
                            "Connected to Ollama! No models loaded yet (import your .gguf in Termux)."
                        } else {
                            "Connected! Found ${models.size} model(s) ready for Goal 2."
                        },
                    )
                } finally {
                    conn.disconnect()
                }
            }.getOrElse { err ->
                OllamaBridgeStatus(
                    endpointUrl = cleanUrl,
                    isChecking = false,
                    isReachable = false,
                    detail = "Not running yet. Start Ollama in Termux (`ollama serve`), then tap Check again. (${err.javaClass.simpleName})",
                )
            }
        }

    private fun safeResolve(root: File, relativePath: String): File {
        val canonicalRoot = root.canonicalFile
        val resolved = File(canonicalRoot, relativePath).canonicalFile
        require(resolved.path.startsWith(canonicalRoot.path + File.separator)) {
            "Path escapes workspace root: $relativePath"
        }
        return resolved
    }

    private fun writeSafRelative(rootDoc: DocumentFile, relPath: String, content: String) {
        val parts = relPath.split('/').filter { it.isNotBlank() && it != "." }
        require(parts.none { it == ".." }) { "Invalid SAF path: $relPath" }
        var current = rootDoc
        for (i in 0 until parts.lastIndex) {
            val dirName = parts[i]
            current = current.findFile(dirName)?.takeIf { it.isDirectory }
                ?: current.createDirectory(dirName)
                ?: error("Could not create folder '$dirName' in workspace")
        }
        val fileName = parts.last()
        val target = current.findFile(fileName)
            ?: current.createFile(if (fileName.endsWith(".md")) "text/markdown" else "text/plain", fileName)
            ?: error("Could not create file '$fileName' in workspace")
        context.contentResolver.openOutputStream(target.uri, "wt")?.use { out ->
            out.write(content.toByteArray(Charsets.UTF_8))
            out.flush()
        } ?: error("SAF provider denied write access to $fileName")
    }

    companion object {
        fun parseCatalogJson(rawJson: String, nowMs: Long = 0L): List<MinisItemEntity> {
            val root = JSONObject(rawJson)
            val arr = root.optJSONArray("items") ?: return emptyList()
            val out = mutableListOf<MinisItemEntity>()
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                val id = obj.optString("id").trim()
                val slug = obj.optString("slug").trim()
                val path = obj.optString("localAssetPath").trim()
                if (id.isEmpty() || slug.isEmpty() || !ScriptRunnerHelper.isSafeRelativeAssetPath(path)) {
                    continue
                }
                out.add(
                    MinisItemEntity(
                        id = id,
                        slug = slug,
                        itemType = obj.optString("itemType", "SKILL"),
                        title = obj.optString("title", slug),
                        summary = obj.optString("summary", ""),
                        category = obj.optString("category", "Productivity"),
                        compat = obj.optString("compat", "ANDROID_READY"),
                        localAssetPath = path,
                        scriptsJson = (obj.optJSONArray("scripts") ?: JSONArray()).toString(),
                        referencesJson = (obj.optJSONArray("references") ?: JSONArray()).toString(),
                        requiredEnvVarsJson = (obj.optJSONArray("requiredEnvVars") ?: JSONArray()).toString(),
                        sourceRepo = obj.optString("sourceRepo", "OpenMinis"),
                        sourceCommit = obj.optString("sourceCommit", ""),
                        isAdapted = obj.optBoolean("isAdapted", false),
                        updatedAt = nowMs,
                    ),
                )
            }
            return out
        }

        fun parseOllamaModels(tagsJson: String): List<String> {
            val root = JSONObject(tagsJson)
            val arr = root.optJSONArray("models") ?: return emptyList()
            val names = mutableListOf<String>()
            for (i in 0 until arr.length()) {
                val name = arr.optJSONObject(i)?.optString("name")?.trim().orEmpty()
                if (name.isNotEmpty()) names.add(name)
            }
            return names
        }

        fun buildQuickPromptText(item: MinisItem, markdownBody: String): String {
            val trimmed = markdownBody.trim().take(3500)
            val envNote = if (item.requiredEnvVars.isNotEmpty()) {
                "\nRequired keys/env vars: ${item.requiredEnvVars.joinToString(", ")} (do not paste secrets in chat)."
            } else {
                ""
            }
            return buildString {
                append("Use the following ${if (item.itemType == MinisItemType.SKILL) "skill" else "workflow"} ")
                append("(\"${item.title}\" from ${item.sourceRepo}):")
                append(envNote)
                append("\n\n---\n")
                append(trimmed)
                append("\n---\n\nMy goal on Android (South Africa / ZAR): [describe what you want to do here]")
            }
        }
    }
}

private fun MinisItemEntity.toDomain(): MinisItem = MinisItem(
    id = id,
    slug = slug,
    itemType = runCatching { MinisItemType.valueOf(itemType) }.getOrDefault(MinisItemType.SKILL),
    title = title,
    summary = summary,
    category = category,
    compat = runCatching { MinisCompat.valueOf(compat) }.getOrDefault(MinisCompat.ANDROID_READY),
    localAssetPath = localAssetPath,
    scripts = scriptsJson.toStringList(),
    references = referencesJson.toStringList(),
    requiredEnvVars = requiredEnvVarsJson.toStringList(),
    sourceRepo = sourceRepo,
    sourceCommit = sourceCommit,
    isAdapted = isAdapted,
    isBookmarked = isBookmarked,
    isInstalled = isInstalled,
)

private fun QuickNoteEntity.toDomain(): QuickNote = QuickNote(
    id = id,
    title = title,
    bodyMarkdown = bodyMarkdown,
    linkedSkillSlug = linkedSkillSlug,
    isPinned = isPinned,
    updatedAt = updatedAt,
)

private fun String.toStringList(): List<String> = runCatching {
    val arr = JSONArray(this)
    buildList {
        for (i in 0 until arr.length()) {
            val s = arr.optString(i)
            if (s.isNotBlank()) add(s)
        }
    }
}.getOrDefault(emptyList())
