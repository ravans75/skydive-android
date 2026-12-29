package com.skydive.android.agent

data class IntRect(val left: Int, val top: Int, val right: Int, val bottom: Int) {
    val centerX: Int get() = (left + right) / 2
    val centerY: Int get() = (top + bottom) / 2
    val width: Int get() = (right - left).coerceAtLeast(0)
    val height: Int get() = (bottom - top).coerceAtLeast(0)

    override fun toString(): String = "($left,$top)-($right,$bottom)"
}

data class UiNodeSnapshot(
    val index: Int,
    val className: String,
    val text: String,
    val contentDescription: String,
    val viewId: String,
    val bounds: IntRect,
    val isClickable: Boolean = false,
    val isEditable: Boolean = false,
    val isScrollable: Boolean = false,
    val isCheckable: Boolean = false,
    val isChecked: Boolean = false,
    val isPassword: Boolean = false,
    val isFocused: Boolean = false,
    val isEnabled: Boolean = true
) {
    val label: String
        get() = text.ifBlank { contentDescription }.ifBlank {
            viewId.substringAfterLast('/').ifBlank { className }
        }

    fun toPromptLine(): String {
        val flags = buildList {
            if (isClickable) add("click")
            if (isEditable) add("edit")
            if (isScrollable) add("scroll")
            if (isCheckable) add(if (isChecked) "checked" else "unchecked")
            if (isPassword) add("PASSWORD")
            if (isFocused) add("focused")
            if (!isEnabled) add("disabled")
        }.joinToString(",")
        val txt = if (text.isNotBlank()) " text=\"${text.replace("\n", " ").take(60)}\"" else ""
        val desc = if (contentDescription.isNotBlank() && contentDescription != text) {
            " desc=\"${contentDescription.replace("\n", " ").take(60)}\""
        } else ""
        val id = if (viewId.isNotBlank()) " id=${viewId.substringAfterLast('/')}" else ""
        val flagStr = if (flags.isNotEmpty()) " [$flags]" else ""
        return "[$index] $className$txt$desc$id @ (${bounds.centerX},${bounds.centerY}) ${bounds.width}x${bounds.height}$flagStr"
    }
}

data class ScreenState(
    val packageName: String,
    val appName: String,
    val screenWidth: Int,
    val screenHeight: Int,
    val nodes: List<UiNodeSnapshot>,
    val screenshotBase64: String? = null,
    val capturedAtMs: Long = System.currentTimeMillis()
) {
    fun formatNodeTree(maxNodes: Int = 90): String {
        if (nodes.isEmpty()) return "(no accessible UI nodes)"
        val shown = nodes.take(maxNodes)
        val suffix = if (nodes.size > maxNodes) "\n... (+${nodes.size - maxNodes} more nodes)" else ""
        return shown.joinToString("\n") { it.toPromptLine() } + suffix
    }
}

enum class ScrollDirection { UP, DOWN, LEFT, RIGHT }

enum class SystemKey { ENTER, BACKSPACE, DELETE, TAB }

enum class DeviceGlobalAction {
    BACK,
    HOME,
    RECENTS,
    NOTIFICATIONS,
    QUICK_SETTINGS,
    LOCK_SCREEN,
    POWER_DIALOG
}

/**
 * Full Skydive action vocabulary adapted for Android:
 * - Pointer: tap, double_tap, long_press, drag, swipe, scroll
 * - Input: type, paste, press_key
 * - Navigation: launch, open_url, global
 * - Pace & Vision: wait, screenshot
 * - Collaboration: point, arrow, confirm, ask, done, hangup
 */
sealed class AgentAction {
    abstract val verb: String
    abstract fun describe(): String

    data class Tap(
        val x: Int,
        val y: Int,
        val nodeIndex: Int? = null,
        val label: String = ""
    ) : AgentAction() {
        override val verb = "tap"
        override fun describe(): String = if (label.isNotBlank()) "Tap \"$label\" ($x,$y)" else "Tap ($x,$y)"
    }

    data class DoubleTap(
        val x: Int,
        val y: Int,
        val label: String = ""
    ) : AgentAction() {
        override val verb = "double_tap"
        override fun describe(): String = if (label.isNotBlank()) "Double-tap \"$label\" ($x,$y)" else "Double-tap ($x,$y)"
    }

    data class LongPress(
        val x: Int,
        val y: Int,
        val durationMs: Long = 700L,
        val label: String = ""
    ) : AgentAction() {
        override val verb = "long_press"
        override fun describe(): String = if (label.isNotBlank()) "Long-press \"$label\" ($x,$y)" else "Long-press ($x,$y)"
    }

    data class Drag(
        val x1: Int,
        val y1: Int,
        val x2: Int,
        val y2: Int,
        val durationMs: Long = 750L
    ) : AgentAction() {
        override val verb = "drag"
        override fun describe(): String = "Drag ($x1,$y1) -> ($x2,$y2)"
    }

    data class Swipe(
        val x1: Int,
        val y1: Int,
        val x2: Int,
        val y2: Int,
        val durationMs: Long = 350L
    ) : AgentAction() {
        override val verb = "swipe"
        override fun describe(): String = "Swipe ($x1,$y1) -> ($x2,$y2)"
    }

    data class Scroll(
        val direction: ScrollDirection,
        val amount: Float = 0.65f
    ) : AgentAction() {
        override val verb = "scroll"
        override fun describe(): String = "Scroll ${direction.name.lowercase()}"
    }

    data class TypeText(
        val text: String,
        val nodeIndex: Int? = null,
        val clearFirst: Boolean = false,
        val submit: Boolean = false
    ) : AgentAction() {
        override val verb = "type"
        override fun describe(): String = "Type \"${text.take(40)}\"" + if (submit) " + enter" else ""
    }

    data class PasteText(
        val text: String,
        val nodeIndex: Int? = null
    ) : AgentAction() {
        override val verb = "paste"
        override fun describe(): String = "Paste \"${text.take(40)}\""
    }

    data class PressKey(val key: SystemKey) : AgentAction() {
        override val verb = "press_key"
        override fun describe(): String = "Press ${key.name}"
    }

    data class LaunchApp(val appName: String) : AgentAction() {
        override val verb = "launch"
        override fun describe(): String = "Open $appName"
    }

    data class OpenUrl(val url: String) : AgentAction() {
        override val verb = "open_url"
        override fun describe(): String = "Open URL $url"
    }

    data class Global(val globalAction: DeviceGlobalAction) : AgentAction() {
        override val verb = "global"
        override fun describe(): String = "System ${globalAction.name.lowercase().replace('_', ' ')}"
    }

    data class PointGuide(
        val x: Int,
        val y: Int,
        val radius: Int = 72,
        val label: String = "",
        val explanation: String = ""
    ) : AgentAction() {
        override val verb = "point"
        override fun describe(): String = "Guide: ${label.ifBlank { "highlight" }} ($x,$y)"
    }

    data class ArrowGuide(
        val x1: Int,
        val y1: Int,
        val x2: Int,
        val y2: Int,
        val label: String = "",
        val explanation: String = ""
    ) : AgentAction() {
        override val verb = "arrow"
        override fun describe(): String = "Guide arrow: ${label.ifBlank { "swipe here" }}"
    }

    data class ConfirmPause(
        val message: String,
        val durationMs: Long = 8000L
    ) : AgentAction() {
        override val verb = "confirm"
        override fun describe(): String = "Review: $message"
    }

    data class Screenshot(val reason: String = "Refresh view") : AgentAction() {
        override val verb = "screenshot"
        override fun describe(): String = "Refresh live frame"
    }

    data class Wait(val durationMs: Long = 1000L) : AgentAction() {
        override val verb = "wait"
        override fun describe(): String = "Wait ${durationMs}ms"
    }

    data class AskUser(val question: String) : AgentAction() {
        override val verb = "ask"
        override fun describe(): String = "Ask: $question"
    }

    data class Done(val summary: String) : AgentAction() {
        override val verb = "done"
        override fun describe(): String = "Done: $summary"
    }

    data class Hangup(val summary: String = "Session ended.") : AgentAction() {
        override val verb = "hangup"
        override fun describe(): String = "Hang up: $summary"
    }
}

data class ActionPlan(
    val thought: String,
    val speech: String,
    val action: AgentAction,
    val modelRequestsConfirm: Boolean = false,
    val confirmReason: String? = null,
    val rawResponse: String = ""
)

enum class AgentLifecycleState(val label: String) {
    IDLE("Ready"),
    LISTENING("Listening"),
    OBSERVING("Watching"),
    THINKING("Thinking"),
    CONFIRMING("Needs OK"),
    ACTING("Acting"),
    SPEAKING("Speaking"),
    PAUSED("Paused"),
    ERROR("Error")
}
