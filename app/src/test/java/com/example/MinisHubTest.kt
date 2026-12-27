package com.example

import com.example.core.minis.MinisRepository
import com.example.core.minis.ScriptRunnerHelper
import com.example.domain.model.MinisCompat
import com.example.domain.model.MinisItem
import com.example.domain.model.MinisItemType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.File

@RunWith(RobolectricTestRunner::class)
class MinisHubTest {

    @Test
    fun `script runner validates safe paths slugs and quotes shell args`() {
        assertTrue(ScriptRunnerHelper.isSafeRelativeAssetPath("minis/skills/android-dev/SKILL.md"))
        assertFalse(ScriptRunnerHelper.isSafeRelativeAssetPath("../secrets.txt"))
        assertFalse(ScriptRunnerHelper.isSafeRelativeAssetPath("minis/../other/SKILL.md"))
        assertFalse(ScriptRunnerHelper.isSafeRelativeAssetPath("minis\\bad\\path"))

        assertTrue(ScriptRunnerHelper.isSafeSlug("android-dev"))
        assertTrue(ScriptRunnerHelper.isSafeSlug("reverse-dcf"))
        assertFalse(ScriptRunnerHelper.isSafeSlug("../escape"))
        assertFalse(ScriptRunnerHelper.isSafeSlug("bad slug!"))

        assertEquals("'it'\"'\"'s safe'", ScriptRunnerHelper.shellQuote("it's safe"))
        assertEquals("python3", ScriptRunnerHelper.detectRequiredBinary("minis/skills/disk-scan/scripts/disk_scan.py"))
        assertEquals("node", ScriptRunnerHelper.detectRequiredBinary("minis/skills/demo/scripts/run.js"))
        assertEquals("sh", ScriptRunnerHelper.detectRequiredBinary("minis/skills/demo/scripts/run.sh"))
    }

    @Test
    fun `catalog parser skips unsafe paths and keeps valid entries`() {
        val raw = """
            {
              "items": [
                {
                  "id": "skill:android-dev",
                  "slug": "android-dev",
                  "itemType": "SKILL",
                  "title": "Android Dev",
                  "summary": "Build APKs on device",
                  "category": "Android",
                  "compat": "TERMUX_SCRIPT",
                  "localAssetPath": "minis/skills/android-dev/SKILL.md",
                  "scripts": ["minis/skills/android-dev/scripts/doctor.sh"],
                  "references": [],
                  "requiredEnvVars": [],
                  "sourceRepo": "OpenMinis/MinisSkills",
                  "sourceCommit": "abc123",
                  "isAdapted": true
                },
                {
                  "id": "skill:evil",
                  "slug": "evil",
                  "localAssetPath": "minis/../etc/passwd"
                }
              ]
            }
        """.trimIndent()

        val parsed = MinisRepository.parseCatalogJson(raw, nowMs = 100L)
        assertEquals(1, parsed.size)
        assertEquals("skill:android-dev", parsed[0].id)
        assertTrue(parsed[0].isAdapted)
    }

    @Test
    fun `ollama tags parser extracts local model names`() {
        val sample = """{"models":[{"name":"llama3.2:3b"},{"name":"lfm2:latest"}]}"""
        assertEquals(listOf("llama3.2:3b", "lfm2:latest"), MinisRepository.parseOllamaModels(sample))
        assertTrue(MinisRepository.parseOllamaModels("""{"models":[]}""").isEmpty())
    }

    @Test
    fun `quick prompt builder includes ZA context and env names without secrets`() {
        val item = MinisItem(
            id = "skill:reverse-dcf",
            slug = "reverse-dcf",
            itemType = MinisItemType.SKILL,
            title = "Reverse DCF Stock Calculator",
            summary = "Back-solve implied growth",
            category = "Finance (ZA)",
            compat = MinisCompat.ZA_ADAPTED,
            localAssetPath = "minis/skills/reverse-dcf/SKILL.md",
            requiredEnvVars = listOf("TAVILY_API_KEY"),
            sourceRepo = "OpenMinis/MinisSkills",
            sourceCommit = "deadbeef",
            isAdapted = true,
        )
        val prompt = MinisRepository.buildQuickPromptText(item, "# Reverse DCF\nUse ZAR inputs.")
        assertTrue(prompt.contains("Reverse DCF Stock Calculator"))
        assertTrue(prompt.contains("South Africa / ZAR"))
        assertTrue(prompt.contains("TAVILY_API_KEY"))
        assertTrue(prompt.contains("do not paste secrets"))
    }

    @Test
    fun `bundled catalog file exists parses cleanly and excludes iOS and CN skills`() {
        val candidates = listOf(
            File("src/main/assets/minis/catalog.json"),
            File("app/src/main/assets/minis/catalog.json"),
        )
        val catalogFile = candidates.firstOrNull { it.exists() }
        assertTrue("Bundled catalog.json must exist", catalogFile != null)
        val parsed = MinisRepository.parseCatalogJson(catalogFile!!.readText(Charsets.UTF_8))
        assertTrue("Expected at least 50 curated items, got ${parsed.size}", parsed.size >= 50)
        val slugs = parsed.map { it.slug }.toSet()
        val forbidden = setOf("ios-dev", "apple-reminders", "shortcuts-builder", "bilibili-hub", "douyin-downloader", "us-stock", "korea-stock")
        assertTrue("Forbidden slugs leaked: ${slugs.intersect(forbidden)}", slugs.intersect(forbidden).isEmpty())
        assertTrue("Expected android-dev in catalog", "android-dev" in slugs)
        assertTrue("Expected ZA-adapted item in catalog", parsed.any { it.compat == MinisCompat.ZA_ADAPTED.name })
    }
}
