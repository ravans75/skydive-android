package com.skydive.android

import com.skydive.android.accessibility.AccessibilityStateHelper
import com.skydive.android.capture.LiveStreamConfig
import com.skydive.android.data.BrainPresets
import com.skydive.android.data.LlmProvider
import com.skydive.android.data.PerceptionMode
import com.skydive.android.data.SkydiveSettings
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BrainPresetsAndSystemTest {

    @Test
    fun allFiveFreePresetsArePresentWithValidHttpsEndpoints() {
        val ids = BrainPresets.ALL.map { it.id }.toSet()
        assertTrue(ids.containsAll(setOf("gemini_helium", "pollinations", "groq", "openrouter", "nvidia_nim")))
        BrainPresets.ALL.forEach { preset ->
            assertTrue("Preset ${preset.id} must use HTTPS", preset.baseUrl.startsWith("https://"))
            assertTrue("Preset ${preset.id} model must not be blank", preset.model.isNotBlank())
        }
    }

    @Test
    fun applyingPresetsUpdatesProviderUrlModelAndPerception() {
        val base = SkydiveSettings()

        val helium = BrainPresets.applyTo(base, BrainPresets.byId("gemini_helium")!!)
        assertEquals(LlmProvider.GEMINI, helium.provider)
        assertEquals("gemini-helium", helium.geminiModel)
        assertEquals(PerceptionMode.HYBRID, helium.perceptionMode)

        val pollinations = BrainPresets.applyTo(base, BrainPresets.byId("pollinations")!!)
        assertEquals(LlmProvider.CUSTOM, pollinations.provider)
        assertEquals(PerceptionMode.UI_TREE_ONLY, pollinations.perceptionMode)
        assertTrue(pollinations.isConfigured) // Keyless preset works immediately!

        val groq = BrainPresets.applyTo(base, BrainPresets.byId("groq")!!)
        assertEquals("https://api.groq.com/openai/v1", groq.customBaseUrl)
        assertEquals("groq", groq.activePresetId)

        val openRouter = BrainPresets.applyTo(base, BrainPresets.byId("openrouter")!!)
        assertEquals("https://openrouter.ai/api/v1", openRouter.customBaseUrl)

        val nim = BrainPresets.applyTo(base, BrainPresets.byId("nvidia_nim")!!)
        assertEquals("https://integrate.api.nvidia.com/v1", nim.customBaseUrl)
    }

    @Test
    fun parsesEnabledAccessibilityServicesBothFullAndShortNames() {
        val pkg = "com.skydive.android"
        val cls = "com.skydive.android.accessibility.SkydiveAccessibilityService"

        val full = "com.other/Svc:$pkg/$cls"
        assertTrue(AccessibilityStateHelper.parseEnabledSettingContains(full, pkg, cls))

        val shortForm = "$pkg/.accessibility.SkydiveAccessibilityService"
        assertTrue(AccessibilityStateHelper.parseEnabledSettingContains(shortForm, pkg, cls))

        assertFalse(AccessibilityStateHelper.parseEnabledSettingContains("com.other/Svc", pkg, cls))
        assertFalse(AccessibilityStateHelper.parseEnabledSettingContains(null, pkg, cls))
    }

    @Test
    fun computesLiveVideoScaleAndFpsIntervalCorrectly() {
        val (w, h) = LiveStreamConfig.computeScaledSize(1080, 2400, 720)
        assertEquals(720, h)
        assertEquals(324, w)

        val (sw, sh) = LiveStreamConfig.computeScaledSize(400, 600, 720)
        assertEquals(400, sw)
        assertEquals(600, sh)

        assertEquals(500L, LiveStreamConfig.minFrameIntervalMs(2))
        assertEquals(200L, LiveStreamConfig.minFrameIntervalMs(5))
    }
}
