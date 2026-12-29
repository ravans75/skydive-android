package com.skydive.android

import com.skydive.android.llm.AntigravityBridgeClient
import com.skydive.android.llm.AntigravityCloudClient
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AntigravityClientsTest {

    @Test
    fun extractsDirectOutputTextAndOutputsArrayFromInteractionsResponse() {
        val cloud = AntigravityCloudClient(apiKey = "dummy")

        val direct = """{"id":"i1","output_text":"{\"thought\":\"ok\",\"action\":{\"type\":\"done\",\"summary\":\"hi\"}}"}"""
        assertTrue(cloud.extractOutputText(direct).contains("\"done\""))

        val arrayResp = """
            {
              "outputs": [
                {"type":"thought","text":"thinking"},
                {"type":"message","content":[{"type":"text","text":"{\"thought\":\"go\",\"action\":{\"type\":\"scroll\",\"direction\":\"down\"}}"}]}
              ]
            }
        """.trimIndent()
        assertTrue(cloud.extractOutputText(arrayResp).contains("\"scroll\""))
    }

    @Test
    fun extractsPlanTextFromBridgeEnvelopeOrRawAction() {
        val bridge = AntigravityBridgeClient(baseUrl = "https://example.ts.net", pairingToken = "tok")

        val wrapped = """{"result":"{\"thought\":\"ok\",\"action\":{\"type\":\"global\",\"globalAction\":\"HOME\"}}"}"""
        assertTrue(bridge.extractPlanText(wrapped).contains("\"HOME\""))

        val raw = """{"thought":"direct","action":{"type":"wait","durationMs":500}}"""
        assertEquals(raw, bridge.extractPlanText(raw))
    }
}
