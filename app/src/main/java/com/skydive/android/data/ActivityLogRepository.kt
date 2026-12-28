package com.skydive.android.data

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.UUID

enum class LogStatus(val label: String) {
    INFO("Info"),
    EXECUTED("Executed"),
    CONFIRMED("Confirmed"),
    CANCELLED("Cancelled"),
    BLOCKED("Blocked"),
    ERROR("Error")
}

data class ActivityLogEntry(
    val id: String = UUID.randomUUID().toString(),
    val timestampMs: Long = System.currentTimeMillis(),
    val stepNumber: Int = 0,
    val appPackage: String = "",
    val voiceTranscript: String = "",
    val actionVerb: String = "",
    val actionDetail: String = "",
    val thought: String = "",
    val status: LogStatus = LogStatus.INFO,
    val safetyReason: String? = null,
    val hadScreenshot: Boolean = false,
    val latencyMs: Long = 0L
)

class ActivityLogRepository(private val maxEntries: Int = 200) {
    private val _entries = MutableStateFlow<List<ActivityLogEntry>>(emptyList())
    val entries: StateFlow<List<ActivityLogEntry>> = _entries.asStateFlow()

    fun add(entry: ActivityLogEntry) {
        _entries.value = (listOf(entry) + _entries.value).take(maxEntries)
    }

    fun clear() {
        _entries.value = emptyList()
    }
}
