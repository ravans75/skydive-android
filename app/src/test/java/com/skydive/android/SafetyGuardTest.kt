package com.skydive.android

import com.skydive.android.agent.ActionPlan
import com.skydive.android.agent.AgentAction
import com.skydive.android.agent.IntRect
import com.skydive.android.agent.SafetyGuard
import com.skydive.android.agent.SafetyVerdictType
import com.skydive.android.agent.ScreenState
import com.skydive.android.agent.UiNodeSnapshot
import com.skydive.android.data.SafetyMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SafetyGuardTest {

    private val screen = ScreenState(
        packageName = "com.example.chat",
        appName = "Chat",
        screenWidth = 1080,
        screenHeight = 2400,
        nodes = listOf(
            UiNodeSnapshot(
                index = 1,
                className = "Button",
                text = "Send",
                contentDescription = "Send message",
                viewId = "btn_send",
                bounds = IntRect(800, 2100, 1020, 2240),
                isClickable = true
            ),
            UiNodeSnapshot(
                index = 2,
                className = "EditText",
                text = "",
                contentDescription = "Enter password",
                viewId = "et_password",
                bounds = IntRect(100, 600, 980, 740),
                isEditable = true,
                isPassword = true
            ),
            UiNodeSnapshot(
                index = 3,
                className = "Button",
                text = "Open Settings",
                contentDescription = "",
                viewId = "btn_settings",
                bounds = IntRect(100, 1000, 400, 1120),
                isClickable = true
            )
        )
    )

    @Test
    fun confirmsSendAndDeleteInSensitiveOnlyMode() {
        val sendPlan = ActionPlan("send", "Sending", AgentAction.Tap(900, 2150, nodeIndex = 1, label = "Send"))
        val verdict = SafetyGuard.evaluate(sendPlan, screen, SafetyMode.SENSITIVE_ONLY, emptySet())
        assertEquals(SafetyVerdictType.REQUIRE_CONFIRMATION, verdict.type)
        assertTrue(verdict.category.contains("Send"))

        val deletePlan = ActionPlan("rm", "Deleting", AgentAction.Tap(500, 500, label = "Delete photo"))
        val delVerdict = SafetyGuard.evaluate(deletePlan, screen, SafetyMode.SENSITIVE_ONLY, emptySet())
        assertEquals(SafetyVerdictType.REQUIRE_CONFIRMATION, delVerdict.type)
        assertTrue(delVerdict.category.contains("Delete"))
    }

    @Test
    fun blocksPasswordTypingEvenInMinimalMode() {
        val pwPlan = ActionPlan("type pw", "", AgentAction.TypeText("secret123", nodeIndex = 2))
        val verdict = SafetyGuard.evaluate(pwPlan, screen, SafetyMode.MINIMAL, emptySet())
        assertEquals(SafetyVerdictType.BLOCK, verdict.type)
    }

    @Test
    fun blocksProtectedApps() {
        val plan = ActionPlan("tap", "", AgentAction.Tap(200, 1050, nodeIndex = 3))
        val verdict = SafetyGuard.evaluate(plan, screen, SafetyMode.MINIMAL, setOf("com.example.chat"))
        assertEquals(SafetyVerdictType.BLOCK, verdict.type)
    }

    @Test
    fun allowsBenignTapInSensitiveOnlyModeAndConfirmsInAlwaysAsk() {
        val benign = ActionPlan("open", "", AgentAction.Tap(200, 1050, nodeIndex = 3, label = "Open Settings"))
        assertEquals(
            SafetyVerdictType.ALLOW,
            SafetyGuard.evaluate(benign, screen, SafetyMode.SENSITIVE_ONLY, emptySet()).type
        )
        assertEquals(
            SafetyVerdictType.REQUIRE_CONFIRMATION,
            SafetyGuard.evaluate(benign, screen, SafetyMode.ALWAYS_ASK, emptySet()).type
        )
    }

    @Test
    fun parsesVoiceConfirmations() {
        assertEquals(true, SafetyGuard.parseVoiceConfirmation("yes go ahead"))
        assertEquals(true, SafetyGuard.parseVoiceConfirmation("Confirm"))
        assertEquals(false, SafetyGuard.parseVoiceConfirmation("no cancel that"))
        assertEquals(false, SafetyGuard.parseVoiceConfirmation("stop"))
        assertNull(SafetyGuard.parseVoiceConfirmation("what time is it"))
    }
}
