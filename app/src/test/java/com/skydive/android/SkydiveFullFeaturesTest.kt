package com.skydive.android

import com.skydive.android.agent.ActionParser
import com.skydive.android.agent.ActionPlan
import com.skydive.android.agent.AgentAction
import com.skydive.android.agent.IntRect
import com.skydive.android.agent.SafetyGuard
import com.skydive.android.agent.SafetyVerdictType
import com.skydive.android.agent.ScreenState
import com.skydive.android.agent.SystemKey
import com.skydive.android.agent.UiNodeSnapshot
import com.skydive.android.data.SafetyMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SkydiveFullFeaturesTest {

    private val screen = ScreenState(
        packageName = "com.example.app",
        appName = "Example",
        screenWidth = 1080,
        screenHeight = 2400,
        nodes = listOf(
            UiNodeSnapshot(
                index = 2,
                className = "EditText",
                text = "",
                contentDescription = "Password",
                viewId = "et_pw",
                bounds = IntRect(100, 500, 980, 640),
                isEditable = true,
                isPassword = true
            )
        )
    )

    @Test
    fun parsesAllNewSkydiveActionVerbs() {
        val drag = ActionParser.parse(
            """{"thought":"move","action":{"type":"drag","x1":100,"y1":200,"x2":500,"y2":800,"durationMs":800}}""",
            screen
        ).action as AgentAction.Drag
        assertEquals(500, drag.x2)
        assertEquals(800L, drag.durationMs)

        val paste = ActionParser.parse(
            """{"thought":"paste","action":{"type":"paste","nodeIndex":2,"text":"hello"}}""",
            screen
        ).action as AgentAction.PasteText
        assertEquals("hello", paste.text)

        val url = ActionParser.parse(
            """{"thought":"browse","action":{"type":"open_url","url":"https://example.com"}}""",
            screen
        ).action as AgentAction.OpenUrl
        assertEquals("https://example.com", url.url)

        val arrow = ActionParser.parse(
            """{"thought":"guide","action":{"type":"arrow","x1":540,"y1":1600,"x2":540,"y2":600,"label":"Scroll up"}}""",
            screen
        ).action as AgentAction.ArrowGuide
        assertEquals("Scroll up", arrow.label)

        val confirm = ActionParser.parse(
            """{"thought":"pause","action":{"type":"confirm","message":"Send email?","durationMs":10000}}""",
            screen
        ).action as AgentAction.ConfirmPause
        assertEquals(10000L, confirm.durationMs)

        val tab = ActionParser.parse(
            """{"thought":"next field","action":{"type":"press_key","key":"TAB"}}""",
            screen
        ).action as AgentAction.PressKey
        assertEquals(SystemKey.TAB, tab.key)

        assertTrue(
            ActionParser.parse("""{"thought":"refresh","action":{"type":"screenshot"}}""", screen).action is AgentAction.Screenshot
        )
        assertTrue(
            ActionParser.parse("""{"thought":"bye","action":{"type":"hangup","summary":"Bye"}}""", screen).action is AgentAction.Hangup
        )
    }

    @Test
    fun blocksPasteIntoPasswordFieldAndUnsafeUrlSchemes() {
        val pastePw = ActionPlan("pw", "", AgentAction.PasteText("secret", nodeIndex = 2))
        assertEquals(
            SafetyVerdictType.BLOCK,
            SafetyGuard.evaluate(pastePw, screen, SafetyMode.MINIMAL, emptySet()).type
        )

        val badUrl = ActionPlan("bad", "", AgentAction.OpenUrl("file:///etc/passwd"))
        assertEquals(
            SafetyVerdictType.BLOCK,
            SafetyGuard.evaluate(badUrl, screen, SafetyMode.SENSITIVE_ONLY, emptySet()).type
        )

        val confirmAction = ActionPlan("review", "", AgentAction.ConfirmPause("Proceed?", 7000L))
        assertEquals(
            SafetyVerdictType.REQUIRE_CONFIRMATION,
            SafetyGuard.evaluate(confirmAction, screen, SafetyMode.SENSITIVE_ONLY, emptySet()).type
        )
    }
}
