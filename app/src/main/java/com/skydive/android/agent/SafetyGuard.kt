package com.skydive.android.agent

import com.skydive.android.data.SafetyMode

enum class SafetyVerdictType {
    ALLOW,
    REQUIRE_CONFIRMATION,
    BLOCK
}

data class SafetyVerdict(
    val type: SafetyVerdictType,
    val category: String = "",
    val reason: String = ""
) {
    val isAllowed: Boolean get() = type == SafetyVerdictType.ALLOW
    val needsConfirmation: Boolean get() = type == SafetyVerdictType.REQUIRE_CONFIRMATION
    val isBlocked: Boolean get() = type == SafetyVerdictType.BLOCK
}

/**
 * Local Guardian-style safety guard inspired by Skydive's review pauses.
 * Flags irreversible, financial, communication, and credential actions before execution.
 */
object SafetyGuard {

    private val sendKeywords = Regex(
        "\\b(send|post|publish|reply|forward|tweet|share now|submit order|place order|confirm order|send message|send email)\\b",
        RegexOption.IGNORE_CASE
    )
    private val deleteKeywords = Regex(
        "\\b(delete|remove|uninstall|erase|clear all|wipe|factory reset|format|deactivate|close account|permanently)\\b",
        RegexOption.IGNORE_CASE
    )
    private val paymentKeywords = Regex(
        "\\b(pay|buy|purchase|checkout|transfer|upi|send money|withdraw|deposit|subscribe|upgrade plan|donate)\\b",
        RegexOption.IGNORE_CASE
    )
    private val callKeywords = Regex(
        "\\b(call|dial|place call|emergency|911|112)\\b",
        RegexOption.IGNORE_CASE
    )
    private val credentialKeywords = Regex(
        "\\b(password|passcode|pin|otp|cvv|card number|biometric|fingerprint|face unlock|two-factor|2fa|secret key|seed phrase)\\b",
        RegexOption.IGNORE_CASE
    )

    private val positiveConfirmRegex = Regex(
        "^\\s*(yes|yep|yeah|confirm|go ahead|do it|approve|proceed|ok|okay|sure|continue|send it|delete it)\\b",
        RegexOption.IGNORE_CASE
    )
    private val negativeConfirmRegex = Regex(
        "^\\s*(no|nope|cancel|stop|abort|don't|do not|wait|hold on|never mind|skip|deny|reject)\\b",
        RegexOption.IGNORE_CASE
    )

    fun evaluate(
        plan: ActionPlan,
        screen: ScreenState,
        safetyMode: SafetyMode,
        blockedPackages: Set<String>
    ): SafetyVerdict {
        val action = plan.action

        // Read-only / control / guide actions never need blocking or confirmation
        if (action is AgentAction.Done ||
            action is AgentAction.Hangup ||
            action is AgentAction.AskUser ||
            action is AgentAction.Wait ||
            action is AgentAction.Screenshot ||
            action is AgentAction.PointGuide ||
            action is AgentAction.ArrowGuide
        ) {
            return SafetyVerdict(SafetyVerdictType.ALLOW)
        }

        // Explicit timed review pause requested by model (`confirm`)
        if (action is AgentAction.ConfirmPause) {
            return SafetyVerdict(
                type = SafetyVerdictType.REQUIRE_CONFIRMATION,
                category = "Review Pause",
                reason = action.message
            )
        }

        // Check blocked sensitive apps (e.g., password managers, wallets)
        if (blockedPackages.any { screen.packageName.equals(it, ignoreCase = true) }) {
            return SafetyVerdict(
                type = SafetyVerdictType.BLOCK,
                category = "Blocked App",
                reason = "${screen.appName.ifBlank { screen.packageName }} is in your protected apps list."
            )
        }

        // Hard-block typing or pasting into password fields
        if (action is AgentAction.TypeText || action is AgentAction.PasteText) {
            val idx = when (action) {
                is AgentAction.TypeText -> action.nodeIndex
                is AgentAction.PasteText -> action.nodeIndex
                else -> null
            }
            val targetNode = idx?.let { i -> screen.nodes.firstOrNull { it.index == i } }
                ?: screen.nodes.firstOrNull { it.isFocused && it.isEditable }
            if (targetNode?.isPassword == true || credentialKeywords.containsMatchIn(targetNode?.label.orEmpty())) {
                return SafetyVerdict(
                    type = SafetyVerdictType.BLOCK,
                    category = "Credentials",
                    reason = "For security, Skydive never enters text into password, PIN, or OTP fields automatically. Please enter it yourself."
                )
            }
        }

        // Always confirm lock-screen / power dialog outside Minimal mode
        if (action is AgentAction.Global &&
            (action.globalAction == DeviceGlobalAction.LOCK_SCREEN || action.globalAction == DeviceGlobalAction.POWER_DIALOG)
        ) {
            return if (safetyMode == SafetyMode.MINIMAL) {
                SafetyVerdict(SafetyVerdictType.ALLOW)
            } else {
                SafetyVerdict(
                    type = SafetyVerdictType.REQUIRE_CONFIRMATION,
                    category = "Device Control",
                    reason = "Confirm before triggering ${action.globalAction.name.lowercase().replace('_', ' ')}."
                )
            }
        }

        // Validate OpenUrl schemes (allow only http/https)
        if (action is AgentAction.OpenUrl) {
            val lower = action.url.lowercase()
            if (!lower.startsWith("https://") && !lower.startsWith("http://")) {
                return SafetyVerdict(
                    type = SafetyVerdictType.BLOCK,
                    category = "Unsafe URL",
                    reason = "Blocked non-HTTP URL scheme: ${action.url.take(60)}"
                )
            }
        }

        // If the LLM itself asked for confirmation
        if (plan.modelRequestsConfirm && safetyMode != SafetyMode.MINIMAL) {
            return SafetyVerdict(
                type = SafetyVerdictType.REQUIRE_CONFIRMATION,
                category = "Model Safety Check",
                reason = plan.confirmReason?.ifBlank { null } ?: "Skydive requested your approval before continuing."
            )
        }

        // Always Ask mode: confirm every mutating gesture/input
        if (safetyMode == SafetyMode.ALWAYS_ASK) {
            return SafetyVerdict(
                type = SafetyVerdictType.REQUIRE_CONFIRMATION,
                category = "Manual Approval",
                reason = "Confirm action: ${action.describe()}"
            )
        }

        // Minimal mode skips soft keyword confirmations (password/blocked-app protections above still apply!)
        if (safetyMode == SafetyMode.MINIMAL) {
            return SafetyVerdict(SafetyVerdictType.ALLOW)
        }

        // SENSITIVE_ONLY mode: inspect target label, coordinates, and action text
        val targetText = resolveTargetText(action, screen)

        return when {
            paymentKeywords.containsMatchIn(targetText) -> SafetyVerdict(
                type = SafetyVerdictType.REQUIRE_CONFIRMATION,
                category = "Payment / Purchase",
                reason = "This looks like a payment or purchase action: ${action.describe()}"
            )
            deleteKeywords.containsMatchIn(targetText) -> SafetyVerdict(
                type = SafetyVerdictType.REQUIRE_CONFIRMATION,
                category = "Delete / Remove",
                reason = "This action may delete or uninstall data: ${action.describe()}"
            )
            sendKeywords.containsMatchIn(targetText) -> SafetyVerdict(
                type = SafetyVerdictType.REQUIRE_CONFIRMATION,
                category = "Send / Publish",
                reason = "This action may send or publish something externally: ${action.describe()}"
            )
            callKeywords.containsMatchIn(targetText) -> SafetyVerdict(
                type = SafetyVerdictType.REQUIRE_CONFIRMATION,
                category = "Phone Call",
                reason = "Confirm before placing a call: ${action.describe()}"
            )
            credentialKeywords.containsMatchIn(targetText) -> SafetyVerdict(
                type = SafetyVerdictType.REQUIRE_CONFIRMATION,
                category = "Security / Credentials",
                reason = "Sensitive security control detected: ${action.describe()}"
            )
            else -> SafetyVerdict(SafetyVerdictType.ALLOW)
        }
    }

    /**
     * Parses a spoken confirmation response:
     * true = approved, false = rejected/cancel, null = ambiguous (re-prompt).
     */
    fun parseVoiceConfirmation(transcript: String): Boolean? {
        val cleaned = transcript.trim()
        if (cleaned.isEmpty()) return null
        if (negativeConfirmRegex.containsMatchIn(cleaned)) return false
        if (positiveConfirmRegex.containsMatchIn(cleaned)) return true
        return null
    }

    private fun resolveTargetText(action: AgentAction, screen: ScreenState): String {
        return when (action) {
            is AgentAction.Tap -> {
                val node = action.nodeIndex?.let { idx -> screen.nodes.firstOrNull { it.index == idx } }
                    ?: findNodeAt(screen.nodes, action.x, action.y)
                listOf(action.label, node?.text.orEmpty(), node?.contentDescription.orEmpty(), node?.viewId.orEmpty())
                    .joinToString(" ")
            }
            is AgentAction.LongPress -> {
                val node = findNodeAt(screen.nodes, action.x, action.y)
                listOf(action.label, node?.text.orEmpty(), node?.contentDescription.orEmpty()).joinToString(" ")
            }
            is AgentAction.DoubleTap -> {
                val node = findNodeAt(screen.nodes, action.x, action.y)
                listOf(action.label, node?.text.orEmpty(), node?.contentDescription.orEmpty()).joinToString(" ")
            }
            is AgentAction.TypeText -> {
                val node = action.nodeIndex?.let { idx -> screen.nodes.firstOrNull { it.index == idx } }
                val base = listOf(node?.label.orEmpty(), node?.viewId.orEmpty()).joinToString(" ")
                if (action.submit) "$base send submit" else base
            }
            else -> action.describe()
        }
    }

    private fun findNodeAt(nodes: List<UiNodeSnapshot>, x: Int, y: Int): UiNodeSnapshot? {
        return nodes
            .filter { x in it.bounds.left..it.bounds.right && y in it.bounds.top..it.bounds.bottom }
            .minByOrNull { it.bounds.width.toLong() * it.bounds.height.toLong() }
    }
}
