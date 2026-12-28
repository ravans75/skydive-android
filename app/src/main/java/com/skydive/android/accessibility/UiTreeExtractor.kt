package com.skydive.android.accessibility

import android.graphics.Rect
import android.os.Build
import android.view.accessibility.AccessibilityNodeInfo
import com.skydive.android.agent.IntRect
import com.skydive.android.agent.UiNodeSnapshot

object UiTreeExtractor {

    fun extract(
        root: AccessibilityNodeInfo?,
        screenWidth: Int,
        screenHeight: Int,
        maxNodes: Int = 110
    ): Pair<List<UiNodeSnapshot>, Map<Int, AccessibilityNodeInfo>> {
        if (root == null) return emptyList<UiNodeSnapshot>() to emptyMap()

        val snapshots = mutableListOf<UiNodeSnapshot>()
        val nodeRefs = mutableMapOf<Int, AccessibilityNodeInfo>()
        var nextIndex = 1

        fun visit(node: AccessibilityNodeInfo?, depth: Int) {
            if (node == null || depth > 22 || snapshots.size >= maxNodes) return

            val bounds = Rect()
            node.getBoundsInScreen(bounds)
            val isOnScreen = node.isVisibleToUser &&
                bounds.width() > 0 && bounds.height() > 0 &&
                bounds.right > 0 && bounds.bottom > 0 &&
                bounds.left < screenWidth && bounds.top < screenHeight

            val text = node.text?.toString()?.trim().orEmpty()
            val desc = node.contentDescription?.toString()?.trim().orEmpty()
            val viewId = node.viewIdResourceName?.trim().orEmpty()

            val isInteresting = node.isClickable ||
                node.isEditable ||
                node.isScrollable ||
                node.isCheckable ||
                node.isFocusable && (text.isNotEmpty() || desc.isNotEmpty()) ||
                text.isNotEmpty() ||
                desc.isNotEmpty()

            if (isOnScreen && isInteresting) {
                val index = nextIndex++
                val shortClass = node.className?.toString()?.substringAfterLast('.').orEmpty().ifBlank { "View" }
                snapshots += UiNodeSnapshot(
                    index = index,
                    className = shortClass,
                    text = text,
                    contentDescription = desc,
                    viewId = viewId,
                    bounds = IntRect(bounds.left, bounds.top, bounds.right, bounds.bottom),
                    isClickable = node.isClickable,
                    isEditable = node.isEditable,
                    isScrollable = node.isScrollable,
                    isCheckable = node.isCheckable,
                    isChecked = node.isChecked,
                    isPassword = node.isPassword,
                    isFocused = node.isFocused,
                    isEnabled = node.isEnabled
                )
                nodeRefs[index] = node
            }

            val count = node.childCount
            for (i in 0 until count) {
                if (snapshots.size >= maxNodes) break
                val child = node.getChild(i)
                visit(child, depth + 1)
            }
        }

        visit(root, 0)
        return snapshots to nodeRefs
    }

    fun recycleAll(refs: Map<Int, AccessibilityNodeInfo>, root: AccessibilityNodeInfo?) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) return
        @Suppress("DEPRECATION")
        refs.values.forEach { runCatching { if (it != root) it.recycle() } }
        @Suppress("DEPRECATION")
        runCatching { root?.recycle() }
    }
}
