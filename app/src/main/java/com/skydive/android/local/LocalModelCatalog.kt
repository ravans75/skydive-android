package com.skydive.android.local

import com.skydive.android.data.PerceptionMode

data class LocalModelSpec(
    val id: String,
    val name: String,
    val fileName: String,
    val downloadUrl: String,
    val expectedSizeBytes: Long,
    val supportsVision: Boolean,
    val minRamGb: Int,
    val badge: String,
    val description: String,
    val recommendedPerception: PerceptionMode
) {
    val sizeLabel: String get() = formatBytes(expectedSizeBytes)
}

enum class LocalBackendPreference(val label: String) {
    AUTO_GPU("Auto (GPU → CPU)"),
    CPU_ONLY("CPU Only")
}

object LocalModelCatalog {
    /**
     * Verified public (non-gated) Hugging Face litert-community `.litertlm` builds.
     */
    val MODELS: List<LocalModelSpec> = listOf(
        LocalModelSpec(
            id = "gemma4_e4b",
            name = "Gemma 4 E4B",
            fileName = "gemma-4-E4B-it.litertlm",
            downloadUrl = "https://huggingface.co/litert-community/gemma-4-E4B-it-litert-lm/resolve/main/gemma-4-E4B-it.litertlm",
            expectedSizeBytes = 3_486_040_064L,
            supportsVision = true,
            minRamGb = 10,
            badge = "Best for 12 GB RAM",
            description = "Smartest offline brain with vision + text. Ideal for flagship 12 GB+ phones.",
            recommendedPerception = PerceptionMode.HYBRID
        ),
        LocalModelSpec(
            id = "gemma4_e2b",
            name = "Gemma 4 E2B",
            fileName = "gemma-4-E2B-it.litertlm",
            downloadUrl = "https://huggingface.co/litert-community/gemma-4-E2B-it-litert-lm/resolve/main/gemma-4-E2B-it.litertlm",
            expectedSizeBytes = 2_481_831_936L,
            supportsVision = true,
            minRamGb = 8,
            badge = "Balanced + Vision",
            description = "Fast offline multimodal model with vision + text. Works great on 8–12 GB phones.",
            recommendedPerception = PerceptionMode.HYBRID
        ),
        LocalModelSpec(
            id = "qwen3_06b",
            name = "Qwen 3 0.6B",
            fileName = "Qwen3-0.6B.litertlm",
            downloadUrl = "https://huggingface.co/litert-community/Qwen3-0.6B/resolve/main/Qwen3-0.6B.litertlm",
            expectedSizeBytes = 613_722_264L,
            supportsVision = false,
            minRamGb = 4,
            badge = "Tiny & Fast",
            description = "Compact text-only model for super-fast UI Tree Only actions on any phone.",
            recommendedPerception = PerceptionMode.UI_TREE_ONLY
        )
    )

    fun byId(id: String): LocalModelSpec? = MODELS.firstOrNull { it.id == id }
}

fun formatBytes(bytes: Long): String {
    if (bytes <= 0L) return "0 MB"
    val mb = bytes / (1024.0 * 1024.0)
    return if (mb >= 1024.0) {
        "%.2f GB".format(mb / 1024.0)
    } else {
        "%.0f MB".format(mb)
    }
}
