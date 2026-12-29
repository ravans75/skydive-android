package com.skydive.android.agent

import org.json.JSONObject

object ActionParser {

    fun parse(rawText: String, screen: ScreenState): ActionPlan {
        val cleaned = extractJsonObject(rawText)
        val json = JSONObject(cleaned)

        val thought = json.optString("thought", "").trim()
        val speech = json.optString("speech", "").trim()
        val confirm = json.optBoolean("confirm", false)
        val confirmReason = json.optString("confirmReason", "").trim().ifBlank { null }

        val actionObj = json.optJSONObject("action")
            ?: throw IllegalArgumentException("Missing 'action' object in LLM response")

        val action = parseAction(actionObj, screen)
        return ActionPlan(
            thought = thought,
            speech = speech,
            action = action,
            modelRequestsConfirm = confirm,
            confirmReason = confirmReason,
            rawResponse = rawText
        )
    }

    private fun parseAction(obj: JSONObject, screen: ScreenState): AgentAction {
        val type = obj.optString("type", "").trim().lowercase()
        val maxW = screen.screenWidth.coerceAtLeast(1)
        val maxH = screen.screenHeight.coerceAtLeast(1)

        return when (type) {
            "tap", "click" -> {
                val nodeIdx = if (obj.has("nodeIndex") && !obj.isNull("nodeIndex")) obj.optInt("nodeIndex") else null
                val node = nodeIdx?.let { idx -> screen.nodes.firstOrNull { it.index == idx } }
                val rawX = node?.bounds?.centerX ?: obj.optInt("x", maxW / 2)
                val rawY = node?.bounds?.centerY ?: obj.optInt("y", maxH / 2)
                val label = obj.optString("label", "").ifBlank { node?.label.orEmpty() }
                AgentAction.Tap(
                    x = rawX.coerceIn(0, maxW),
                    y = rawY.coerceIn(0, maxH),
                    nodeIndex = node?.index,
                    label = label
                )
            }
            "double_tap" -> {
                val rawX = obj.optInt("x", maxW / 2)
                val rawY = obj.optInt("y", maxH / 2)
                AgentAction.DoubleTap(
                    x = rawX.coerceIn(0, maxW),
                    y = rawY.coerceIn(0, maxH),
                    label = obj.optString("label", "")
                )
            }
            "long_press" -> {
                val nodeIdx = if (obj.has("nodeIndex") && !obj.isNull("nodeIndex")) obj.optInt("nodeIndex") else null
                val node = nodeIdx?.let { idx -> screen.nodes.firstOrNull { it.index == idx } }
                val rawX = node?.bounds?.centerX ?: obj.optInt("x", maxW / 2)
                val rawY = node?.bounds?.centerY ?: obj.optInt("y", maxH / 2)
                AgentAction.LongPress(
                    x = rawX.coerceIn(0, maxW),
                    y = rawY.coerceIn(0, maxH),
                    durationMs = obj.optLong("durationMs", 700L).coerceIn(450L, 2500L),
                    label = obj.optString("label", "").ifBlank { node?.label.orEmpty() }
                )
            }
            "drag" -> AgentAction.Drag(
                x1 = obj.optInt("x1", maxW / 2).coerceIn(0, maxW),
                y1 = obj.optInt("y1", (maxH * 0.7).toInt()).coerceIn(0, maxH),
                x2 = obj.optInt("x2", maxW / 2).coerceIn(0, maxW),
                y2 = obj.optInt("y2", (maxH * 0.3).toInt()).coerceIn(0, maxH),
                durationMs = obj.optLong("durationMs", 750L).coerceIn(300L, 2500L)
            )
            "swipe" -> AgentAction.Swipe(
                x1 = obj.optInt("x1", maxW / 2).coerceIn(0, maxW),
                y1 = obj.optInt("y1", (maxH * 0.7).toInt()).coerceIn(0, maxH),
                x2 = obj.optInt("x2", maxW / 2).coerceIn(0, maxW),
                y2 = obj.optInt("y2", (maxH * 0.3).toInt()).coerceIn(0, maxH),
                durationMs = obj.optLong("durationMs", 350L).coerceIn(100L, 2000L)
            )
            "scroll" -> {
                val dirStr = obj.optString("direction", "down").trim().uppercase()
                val dir = runCatching { ScrollDirection.valueOf(dirStr) }.getOrDefault(ScrollDirection.DOWN)
                val amount = obj.optDouble("amount", 0.65).toFloat().coerceIn(0.2f, 0.9f)
                AgentAction.Scroll(dir, amount)
            }
            "type", "input" -> {
                val nodeIdx = if (obj.has("nodeIndex") && !obj.isNull("nodeIndex")) obj.optInt("nodeIndex") else null
                AgentAction.TypeText(
                    text = obj.optString("text", ""),
                    nodeIndex = nodeIdx,
                    clearFirst = obj.optBoolean("clearFirst", false),
                    submit = obj.optBoolean("submit", false)
                )
            }
            "paste" -> {
                val nodeIdx = if (obj.has("nodeIndex") && !obj.isNull("nodeIndex")) obj.optInt("nodeIndex") else null
                AgentAction.PasteText(
                    text = obj.optString("text", ""),
                    nodeIndex = nodeIdx
                )
            }
            "press_key", "key" -> {
                val keyStr = obj.optString("key", "ENTER").trim().uppercase()
                val key = runCatching { SystemKey.valueOf(keyStr) }.getOrDefault(SystemKey.ENTER)
                AgentAction.PressKey(key)
            }
            "launch", "open", "open_app", "spotlight" -> AgentAction.LaunchApp(
                appName = obj.optString("appName", obj.optString("app", "")).trim()
            )
            "open_url", "url" -> AgentAction.OpenUrl(
                url = obj.optString("url", "").trim()
            )
            "global", "system" -> {
                val gStr = obj.optString("globalAction", obj.optString("name", "BACK")).trim().uppercase()
                val g = runCatching { DeviceGlobalAction.valueOf(gStr) }.getOrDefault(DeviceGlobalAction.BACK)
                AgentAction.Global(g)
            }
            "point", "guide", "highlight", "canvas" -> {
                val nodeIdx = if (obj.has("nodeIndex") && !obj.isNull("nodeIndex")) obj.optInt("nodeIndex") else null
                val node = nodeIdx?.let { idx -> screen.nodes.firstOrNull { it.index == idx } }
                val rawX = node?.bounds?.centerX ?: obj.optInt("x", maxW / 2)
                val rawY = node?.bounds?.centerY ?: obj.optInt("y", maxH / 2)
                AgentAction.PointGuide(
                    x = rawX.coerceIn(0, maxW),
                    y = rawY.coerceIn(0, maxH),
                    radius = obj.optInt("radius", 72).coerceIn(28, 220),
                    label = obj.optString("label", node?.label.orEmpty()),
                    explanation = obj.optString("explanation", "")
                )
            }
            "arrow" -> AgentAction.ArrowGuide(
                x1 = obj.optInt("x1", maxW / 2).coerceIn(0, maxW),
                y1 = obj.optInt("y1", (maxH * 0.7).toInt()).coerceIn(0, maxH),
                x2 = obj.optInt("x2", maxW / 2).coerceIn(0, maxW),
                y2 = obj.optInt("y2", (maxH * 0.35).toInt()).coerceIn(0, maxH),
                label = obj.optString("label", ""),
                explanation = obj.optString("explanation", "")
            )
            "confirm" -> AgentAction.ConfirmPause(
                message = obj.optString("message", obj.optString("reason", "Please review before continuing.")),
                durationMs = obj.optLong("durationMs", 8000L).coerceIn(2000L, 60000L)
            )
            "screenshot", "observe" -> AgentAction.Screenshot(
                reason = obj.optString("reason", "Refresh live view")
            )
            "wait" -> AgentAction.Wait(obj.optLong("durationMs", 1000L).coerceIn(150L, 5000L))
            "ask", "ask_user" -> AgentAction.AskUser(
                question = obj.optString("question", "How would you like to proceed?")
            )
            "done", "finish" -> AgentAction.Done(
                summary = obj.optString("summary", "Task completed.")
            )
            "hangup", "exit" -> AgentAction.Hangup(
                summary = obj.optString("summary", "Voice session ended.")
            )
            else -> throw IllegalArgumentException("Unsupported action type: '$type'")
        }
    }

    internal fun extractJsonObject(raw: String): String {
        val trimmed = raw.trim()
        val unfenced = if (trimmed.startsWith("```")) {
            trimmed
                .removePrefix("```json")
                .removePrefix("```JSON")
                .removePrefix("```")
                .substringBeforeLast("```")
                .trim()
        } else {
            trimmed
        }

        val start = unfenced.indexOf('{')
        val end = unfenced.lastIndexOf('}')
        if (start == -1 || end == -1 || end <= start) {
            throw IllegalArgumentException("No JSON object found in model output: ${raw.take(120)}")
        }
        return unfenced.substring(start, end + 1)
    }
}
