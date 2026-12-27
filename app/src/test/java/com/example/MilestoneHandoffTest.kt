package com.example

import com.example.core.minis.MilestoneHandoffDraft
import com.example.core.minis.MilestoneHandoffHelper
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class MilestoneHandoffTest {

    @Test
    fun `parse state markdown extracts all sections`() {
        val raw = """
            # Project State
            - **Updated:** 2026-12-27 02:32 UTC (OpenCode)
            - **Goal:** Ship milestone handoff memory for MonoCodes.
            - **Branch / Commit:** main @ abc123
            - **Done:**
              - Added handoff helper
              - Added workspace root file helpers
            - **Key Decisions:**
              - Keep STATE.md concise and local
              - Never store secrets in STATE.md
            - **Open Blockers:** None
            - **Next Step:** Wire the UI pill and verify tests.
        """.trimIndent()

        val draft = MilestoneHandoffHelper.parseStateMarkdown(raw)
        assertEquals("Ship milestone handoff memory for MonoCodes.", draft.goal)
        assertEquals("main @ abc123", draft.branchOrCommit)
        assertEquals(listOf("Added handoff helper", "Added workspace root file helpers"), draft.done)
        assertEquals(
            listOf("Keep STATE.md concise and local", "Never store secrets in STATE.md"),
            draft.keyDecisions,
        )
        assertEquals("None", draft.openBlockers)
        assertEquals("Wire the UI pill and verify tests.", draft.nextStep)
    }

    @Test
    fun `parse state markdown tolerates missing sections and still active bullets`() {
        val draft = MilestoneHandoffHelper.parseStateMarkdown(
            """
            # Notes
            - **Goal:** Minimal project
            - **Done:**
              - (none)
            - **Key Decisions:**
              - (none)
            """.trimIndent()
        )
        assertEquals("Minimal project", draft.goal)
        assertEquals("", draft.branchOrCommit)
        assertTrue(draft.done.isEmpty())
        assertTrue(draft.keyDecisions.isEmpty())
        assertEquals("", draft.openBlockers)
        assertEquals("", draft.nextStep)
    }

    @Test
    fun `render state markdown is compact and round trips through parser`() {
        val draft = MilestoneHandoffDraft(
            goal = "Offline Android IDE with milestone handoff",
            branchOrCommit = "feature/handoff @ deadbeef",
            done = listOf("Added helper", "Added tests"),
            keyDecisions = listOf("Use device local time"),
            openBlockers = "None",
            nextStep = "Run Gradle tests",
        )
        val timestamp = 1_800_000_000_000L
        val rendered = MilestoneHandoffHelper.renderStateMarkdown(draft, timestamp)

        assertTrue(rendered.startsWith("# Project State\n"))
        assertTrue(Regex("""- \*\*Updated:\*\* \d{4}-\d{2}-\d{2} \d{2}:\d{2} \S+ \(MonoCodes\)""").containsMatchIn(rendered))
        assertTrue(rendered.contains("- **Goal:** Offline Android IDE with milestone handoff"))
        assertTrue(rendered.trimEnd().lines().size <= 40)

        val parsed = MilestoneHandoffHelper.parseStateMarkdown(rendered)
        assertEquals(draft.goal, parsed.goal)
        assertEquals(draft.branchOrCommit, parsed.branchOrCommit)
        assertEquals(draft.done, parsed.done)
        assertEquals(draft.keyDecisions, parsed.keyDecisions)
        assertEquals(draft.openBlockers, parsed.openBlockers)
        assertEquals(draft.nextStep, parsed.nextStep)
    }

    @Test
    fun `render state markdown caps long lists at forty lines`() {
        val draft = MilestoneHandoffDraft(
            goal = "Large milestone",
            done = (1..50).map { "Done item $it" },
            keyDecisions = (1..20).map { "Decision $it" },
            openBlockers = "Waiting on review",
            nextStep = "Continue",
        )
        val rendered = MilestoneHandoffHelper.renderStateMarkdown(draft, 0L)
        val lineCount = rendered.trimEnd().lines().size
        assertTrue("Expected <= 40 lines, got $lineCount", lineCount <= 40)
        assertTrue(rendered.contains("- **Next Step:** Continue"))
        assertTrue(rendered.contains("- **Open Blockers:** Waiting on review"))
    }

    @Test
    fun `handoff prompt includes workspace name and state markdown`() {
        val state = "# Project State\n- **Goal:** Finish handoff\n- **Next Step:** Test it\n"
        val prompt = MilestoneHandoffHelper.buildHandoffPrompt("MonoCode", state)
        assertTrue(prompt.contains("MonoCode"))
        assertTrue(prompt.contains("Read STATE.md and LESSONS.md first"))
        assertTrue(prompt.contains("## Current STATE.md"))
        assertTrue(prompt.contains(state.trim()))
    }
}
