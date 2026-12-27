package com.example.domain.model

import androidx.compose.runtime.Immutable

enum class MinisItemType(val label: String) {
    SKILL("Skills"),
    CASE("Workflows"),
}

enum class MinisCompat(val label: String) {
    ANDROID_READY("Android Ready"),
    ZA_ADAPTED("ZA Adapted"),
    TERMUX_SCRIPT("Termux Script"),
    NEEDS_KEY("Needs Key"),
}

@Immutable
data class MinisItem(
    val id: String,
    val slug: String,
    val itemType: MinisItemType,
    val title: String,
    val summary: String,
    val category: String,
    val compat: MinisCompat,
    val localAssetPath: String,
    val scripts: List<String> = emptyList(),
    val references: List<String> = emptyList(),
    val requiredEnvVars: List<String> = emptyList(),
    val sourceRepo: String,
    val sourceCommit: String,
    val isAdapted: Boolean = false,
    val isBookmarked: Boolean = false,
    val isInstalled: Boolean = false,
)

@Immutable
data class QuickNote(
    val id: String,
    val title: String,
    val bodyMarkdown: String,
    val linkedSkillSlug: String? = null,
    val isPinned: Boolean = false,
    val updatedAt: Long = System.currentTimeMillis(),
)

@Immutable
data class ScriptRunRequest(
    val itemTitle: String,
    val scriptName: String,
    val shellCommand: String,
    val workingDir: String,
    val missingTools: List<String> = emptyList(),
    val requiredEnvVars: List<String> = emptyList(),
)

/**
 * Clean Phase 2 bridge config so on-device Ollama (Termux + GGUF) or cloud API
 * integration can plug into the Skills & Notes Hub without changing Goal 1 tables.
 */
@Immutable
data class OllamaBridgeStatus(
    val endpointUrl: String = "http://127.0.0.1:11434",
    val isChecking: Boolean = false,
    val isReachable: Boolean? = null,
    val models: List<String> = emptyList(),
    val detail: String = "Tap Check to see if Termux Ollama is running on this phone.",
)
