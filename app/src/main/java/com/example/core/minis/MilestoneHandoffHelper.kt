package com.example.core.minis

import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Structured view of a workspace's STATE.md handoff memory.
 */
data class MilestoneHandoffDraft(
    val goal: String = "",
    val branchOrCommit: String = "",
    val done: List<String> = emptyList(),
    val keyDecisions: List<String> = emptyList(),
    val openBlockers: String = "",
    val nextStep: String = "",
)

object MilestoneHandoffHelper {

    private const val STATE_FILE_NAME = "STATE.md"
    private const val MAX_TOTAL_LINES = 40
    private const val MAX_DONE_ITEMS = 16
    private const val MAX_DECISION_ITEMS = 8
    private const val MAX_FIELD_CHARS = 240
    private const val MAX_ITEM_CHARS = 200

    private val HeaderRegex = Regex("""^\s*[-*]?\s*\*\*(.+?):\*\*\s*(.*)$""")
    private val BulletRegex = Regex("""^\s*[-*]\s+(.+)$""")

    val stateFileName: String get() = STATE_FILE_NAME

    /**
     * Parses a STATE.md markdown document into a [MilestoneHandoffDraft].
     * Unknown sections and formatting are ignored; missing fields stay empty.
     */
    fun parseStateMarkdown(raw: String): MilestoneHandoffDraft {
        var goal = ""
        var branchOrCommit = ""
        var openBlockers = ""
        var nextStep = ""
        val done = mutableListOf<String>()
        val keyDecisions = mutableListOf<String>()
        var activeList: MutableList<String>? = null

        for (rawLine in raw.lines()) {
            val line = rawLine.trimEnd()
            val header = HeaderRegex.matchEntire(line)
            if (header != null) {
                val key = header.groupValues[1].trim().lowercase(Locale.US)
                val value = header.groupValues[2].trim()
                activeList = null
                when {
                    key.startsWith("goal") -> goal = value
                    key.startsWith("branch") -> branchOrCommit = value
                    key == "done" || key.startsWith("done ") || key.startsWith("done:") -> {
                        activeList = done
                        if (value.isNotBlank() && !isNoneSentinel(value)) done += value
                    }
                    key.contains("decision") -> {
                        activeList = keyDecisions
                        if (value.isNotBlank() && !isNoneSentinel(value)) keyDecisions += value
                    }
                    key.contains("blocker") -> openBlockers = value
                    key.contains("next step") -> nextStep = value
                }
                continue
            }

            val currentList = activeList
            val bullet = BulletRegex.matchEntire(line)
            if (bullet != null && currentList != null) {
                val item = bullet.groupValues[1].trim()
                if (item.isNotEmpty() && !isNoneSentinel(item)) {
                    currentList.add(item)
                }
                continue
            }

            if (line.isNotBlank() && currentList != null && line.first().isWhitespace()) {
                // Continuation line for a wrapped bullet item.
                val continuation = line.trim()
                if (currentList.isNotEmpty() && continuation.isNotEmpty()) {
                    currentList[currentList.lastIndex] = "${currentList.last()} $continuation".trim()
                }
            }
        }

        return MilestoneHandoffDraft(
            goal = goal.trim(),
            branchOrCommit = branchOrCommit.trim(),
            done = done.map { it.trim() }.filter { it.isNotEmpty() },
            keyDecisions = keyDecisions.map { it.trim() }.filter { it.isNotEmpty() },
            openBlockers = openBlockers.trim(),
            nextStep = nextStep.trim(),
        )
    }

    /**
     * Renders a compact STATE.md (at most ~40 lines) using the device's local time zone.
     */
    fun renderStateMarkdown(
        draft: MilestoneHandoffDraft,
        timestamp: Long = System.currentTimeMillis(),
    ): String {
        val formatter = SimpleDateFormat("yyyy-MM-dd HH:mm z", Locale.US)
        val updated = formatter.format(Date(timestamp))

        val doneItems = normalizeItems(draft.done).take(MAX_DONE_ITEMS).toMutableList()
        val decisionItems = normalizeItems(draft.keyDecisions).take(MAX_DECISION_ITEMS).toMutableList()

        // Fixed lines: title, updated, goal, branch/commit, done header,
        // key decisions header, blockers, next step = 8 lines.
        val fixedLines = 8
        var availableForBullets = MAX_TOTAL_LINES - fixedLines
        while (doneItems.size + decisionItems.size > availableForBullets) {
            if (doneItems.isNotEmpty()) {
                doneItems.removeAt(doneItems.lastIndex)
            } else if (decisionItems.isNotEmpty()) {
                decisionItems.removeAt(decisionItems.lastIndex)
            } else {
                break
            }
        }

        val lines = mutableListOf<String>()
        lines += "# Project State"
        lines += "- **Updated:** $updated (MonoCodes)"
        lines += "- **Goal:** ${singleLine(draft.goal, MAX_FIELD_CHARS).ifBlank { "Not set" }}"
        lines += "- **Branch / Commit:** ${singleLine(draft.branchOrCommit, MAX_FIELD_CHARS).ifBlank { "Not set" }}"
        lines += "- **Done:**"
        if (doneItems.isEmpty()) {
            lines += "  - (none)"
        } else {
            doneItems.forEach { lines += "  - $it" }
        }
        lines += "- **Key Decisions:**"
        if (decisionItems.isEmpty()) {
            lines += "  - (none)"
        } else {
            decisionItems.forEach { lines += "  - $it" }
        }
        lines += "- **Open Blockers:** ${singleLine(draft.openBlockers, MAX_FIELD_CHARS).ifBlank { "None" }}"
        lines += "- **Next Step:** ${singleLine(draft.nextStep, MAX_FIELD_CHARS).ifBlank { "Not set" }}"

        return lines.take(MAX_TOTAL_LINES).joinToString("\n") + "\n"
    }

    /**
     * Builds a copy-paste prompt for an external agent resuming work in this workspace.
     */
    fun buildHandoffPrompt(workspaceName: String, stateMarkdown: String): String {
        val name = workspaceName.trim().ifBlank { "Workspace" }
        return buildString {
            appendLine("# Milestone Handoff — $name")
            appendLine()
            appendLine("You are resuming work on the MonoCodes workspace \"$name\".")
            appendLine("Read STATE.md and LESSONS.md first, confirm the current state, then continue from the Next Step.")
            appendLine("Do not repeat completed work, and keep STATE.md and LESSONS.md updated as you progress.")
            appendLine()
            appendLine("## Current STATE.md")
            appendLine()
            append(stateMarkdown.trim())
            appendLine()
        }
    }

    private fun normalizeItems(items: List<String>): List<String> =
        items.asSequence()
            .map { singleLine(it, MAX_ITEM_CHARS) }
            .filter { it.isNotEmpty() }
            .distinct()
            .toList()

    private fun singleLine(text: String, maxChars: Int): String {
        val collapsed = text.replace(Regex("\\s+"), " ").trim()
        return if (collapsed.length > maxChars) collapsed.take(maxChars - 1).trimEnd() + "…" else collapsed
    }

    private fun isNoneSentinel(value: String): Boolean {
        val cleaned = value.trim().trim('(', ')').lowercase(Locale.US)
        return cleaned == "none" || cleaned == "-"
    }
}
