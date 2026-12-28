package com.skydive.android

import com.skydive.android.agent.IntRect
import com.skydive.android.agent.ScreenState
import com.skydive.android.agent.SystemPromptBuilder
import com.skydive.android.agent.UiNodeSnapshot
import com.skydive.android.data.AgentMode
import com.skydive.android.data.PerceptionMode
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SystemPromptBuilderTest {

    private val screen = ScreenState(
        packageName = "com.android.settings",
        appName = "Settings",
        screenWidth = 1080,
        screenHeight = 2400,
        nodes = listOf(
            UiNodeSnapshot(1, "TextView", "Display", "", "title", IntRect(40, 200, 300, 260), isClickable = true)
        )
    )

    @Test
    fun guideModeForbidsDirectTapsAndMentionsPoint() {
        val sys = SystemPromptBuilder.buildSystemPrompt(AgentMode.GUIDE, PerceptionMode.HYBRID)
        assertTrue(sys.contains("GUIDE mode"))
        assertTrue(sys.contains("DO NOT tap"))
        assertTrue(sys.contains("UNTRUSTED data"))
    }

    @Test
    fun visionOnlyOmitsUiTreeFromUserPrompt() {
        val prompt = SystemPromptBuilder.buildUserPrompt(
            userGoal = "Turn on dark mode",
            screen = screen,
            history = listOf("Open Settings -> ok"),
            stepNumber = 2,
            maxSteps = 15,
            perceptionMode = PerceptionMode.VISION_ONLY,
            steeringNote = "Also lower brightness"
        )
        assertFalse(prompt.contains("UI Tree:"))
        assertTrue(prompt.contains("Also lower brightness"))
    }
}
