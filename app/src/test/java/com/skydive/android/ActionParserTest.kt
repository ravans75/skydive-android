package com.skydive.android

import com.skydive.android.agent.ActionParser
import com.skydive.android.agent.AgentAction
import com.skydive.android.agent.DeviceGlobalAction
import com.skydive.android.agent.IntRect
import com.skydive.android.agent.ScreenState
import com.skydive.android.agent.ScrollDirection
import com.skydive.android.agent.UiNodeSnapshot
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ActionParserTest {

    private val sampleScreen = ScreenState(
        packageName = "com.example.app",
        appName = "Example",
        screenWidth = 1080,
        screenHeight = 2400,
        nodes = listOf(
            UiNodeSnapshot(
                index = 3,
                className = "Button",
                text = "Search",
                contentDescription = "Search button",
                viewId = "com.example.app:id/btn_search",
                bounds = IntRect(100, 200, 300, 280),
                isClickable = true
            )
        )
    )

    @Test
    fun parsesFencedJsonAndMapsNodeIndexToCoordinates() {
        val raw = """
            ```json
            {
              "thought": "Tap the search button",
              "speech": "Opening search",
              "confirm": false,
              "action": {"type": "tap", "nodeIndex": 3}
            }
            ```
        """.trimIndent()

        val plan = ActionParser.parse(raw, sampleScreen)
        assertEquals("Opening search", plan.speech)
        assertTrue(plan.action is AgentAction.Tap)
        val tap = plan.action as AgentAction.Tap
        assertEquals(200, tap.x)
        assertEquals(240, tap.y)
        assertEquals("Search", tap.label)
        assertEquals(3, tap.nodeIndex)
    }

    @Test
    fun clampsOutOfBoundsCoordinates() {
        val raw = """
            {"thought":"oob","speech":"","action":{"type":"tap","x":5000,"y":-40,"label":"Edge"}}
        """.trimIndent()

        val plan = ActionParser.parse(raw, sampleScreen)
        val tap = plan.action as AgentAction.Tap
        assertEquals(1080, tap.x)
        assertEquals(0, tap.y)
    }

    @Test
    fun parsesScrollGlobalAndPointGuide() {
        val scrollPlan = ActionParser.parse(
            """{"thought":"more","speech":"","action":{"type":"scroll","direction":"DOWN","amount":0.7}}""",
            sampleScreen
        )
        assertEquals(ScrollDirection.DOWN, (scrollPlan.action as AgentAction.Scroll).direction)

        val globalPlan = ActionParser.parse(
            """{"thought":"go home","speech":"","action":{"type":"global","globalAction":"HOME"}}""",
            sampleScreen
        )
        assertEquals(DeviceGlobalAction.HOME, (globalPlan.action as AgentAction.Global).globalAction)

        val pointPlan = ActionParser.parse(
            """{"thought":"show user","speech":"Tap here","action":{"type":"point","nodeIndex":3,"explanation":"This opens search"}}""",
            sampleScreen
        )
        val pt = pointPlan.action as AgentAction.PointGuide
        assertEquals(200, pt.x)
        assertEquals(240, pt.y)
        assertEquals("This opens search", pt.explanation)
    }

    @Test(expected = IllegalArgumentException::class)
    fun rejectsUnsupportedActionType() {
        ActionParser.parse(
            """{"thought":"bad","speech":"","action":{"type":"teleport"}}""",
            sampleScreen
        )
    }
}
