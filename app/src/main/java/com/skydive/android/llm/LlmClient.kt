package com.skydive.android.llm

import com.skydive.android.agent.ActionPlan
import com.skydive.android.agent.ScreenState
import com.skydive.android.data.AgentMode
import com.skydive.android.data.PerceptionMode

interface LlmClient {
    val providerName: String

    suspend fun planNextAction(
        userGoal: String,
        screen: ScreenState,
        history: List<String>,
        stepNumber: Int,
        maxSteps: Int,
        agentMode: AgentMode,
        perceptionMode: PerceptionMode,
        steeringNote: String? = null
    ): ActionPlan
}

class LlmException(message: String, cause: Throwable? = null) : Exception(message, cause)
