package io.jarvis.mobile.accessibility

import android.accessibilityservice.AccessibilityService
import android.app.KeyguardManager
import android.content.Context
import android.accessibilityservice.GestureDescription
import android.graphics.Path
import android.graphics.Rect
import android.os.Bundle
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import io.jarvis.mobile.agent.Action
import io.jarvis.mobile.agent.ActionSafetyPolicy
import io.jarvis.mobile.agent.DeviceLockActionPolicy
import io.jarvis.mobile.agent.SensitiveUiActionPolicy

class JarvisAccessibilityService : AccessibilityService() {
    private val indicatorHandler = android.os.Handler(android.os.Looper.getMainLooper())
    private val indicatorGeneration = java.util.concurrent.atomic.AtomicLong()
    private var indicator: android.view.View? = null

    /** Display only the actual submitted endpoints; never infer touch delivery or success. */
    private fun showGestureIndicator(x: Float, y: Float, endX: Float, endY: Float, timeout: Long): Long {
        val generation = indicatorGeneration.incrementAndGet()
        indicatorHandler.post {
            if (generation != indicatorGeneration.get() || instance !== this) return@post
            removeIndicator()
            val manager = getSystemService(android.view.WindowManager::class.java)
            val dot = object : android.view.View(this) {
                val paint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
                    color = android.graphics.Color.argb(180, 151, 206, 198)
                }
                val origin = IntArray(2)
                override fun onDraw(canvas: android.graphics.Canvas) {
                    getLocationOnScreen(origin)
                    val radius = 3f * resources.displayMetrics.density
                    canvas.drawCircle(x - origin[0], y - origin[1], radius, paint)
                    if (x != endX || y != endY)
                        canvas.drawCircle(endX - origin[0], endY - origin[1], radius, paint)
                }
            }.apply {
                importantForAccessibility = android.view.View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
                isClickable = false
                isFocusable = false
            }
            val params = android.view.WindowManager.LayoutParams(
                android.view.WindowManager.LayoutParams.MATCH_PARENT,
                android.view.WindowManager.LayoutParams.MATCH_PARENT,
                android.view.WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                android.view.WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                    android.view.WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                    android.view.WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
                android.graphics.PixelFormat.TRANSLUCENT
            ).apply { gravity = android.view.Gravity.TOP or android.view.Gravity.LEFT }
            runCatching { manager.addView(dot, params); indicator = dot }
            indicatorHandler.postDelayed({ hideGestureIndicator(generation) }, timeout)
        }
        return generation
    }

    private fun hideGestureIndicator(generation: Long) {
        indicatorHandler.post {
            if (generation == indicatorGeneration.get()) removeIndicator()
        }
    }

    private fun removeIndicator() {
        indicator?.let { view ->
            runCatching { getSystemService(android.view.WindowManager::class.java).removeView(view) }
        }
        indicator = null
    }

    fun clearGestureIndicator() {
        indicatorGeneration.incrementAndGet()
        indicatorHandler.removeCallbacksAndMessages(null)
        indicatorHandler.post { removeIndicator() }
    }

    override fun onServiceConnected() {
        // XML deliberately keeps production's original event subscription.
        // Lab needs windows-changed as well for pending-confirmation invalidation.
        if (io.jarvis.mobile.BuildConfig.APPLICATION_ID.endsWith(".lab")) {
            val info = serviceInfo
            info.eventTypes = info.eventTypes or AccessibilityEvent.TYPE_WINDOWS_CHANGED
            serviceInfo = info
        }
        invalidatePendingLabConfirmation()
        instance = this
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (event?.eventType == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED ||
            event?.eventType == AccessibilityEvent.TYPE_WINDOWS_CHANGED) {
            invalidatePendingLabConfirmation()
        }
    }

    /** Invalidates pending approvals only; never cancels an ordinary multi-step run. */
    private fun invalidatePendingLabConfirmation() {
        if (io.jarvis.mobile.BuildConfig.APPLICATION_ID.endsWith(".lab")) {
            io.jarvis.mobile.agent.ConfirmationTicketGate.invalidateAll()
        }
    }

    override fun onInterrupt() { invalidatePendingLabConfirmation(); clearGestureIndicator() }

    override fun onUnbind(intent: android.content.Intent?): Boolean {
        invalidatePendingLabConfirmation()
        clearGestureIndicator()
        if (instance === this) instance = null
        return super.onUnbind(intent)
    }

    override fun onDestroy() {
        invalidatePendingLabConfirmation()
        clearGestureIndicator()
        if (instance === this) instance = null
        super.onDestroy()
    }

    fun global(action: Int): Boolean =
        if (io.jarvis.mobile.BuildConfig.APPLICATION_ID.endsWith(".lab") &&
            (isSystemLockActiveOrUnknown() ||
                (action == GLOBAL_ACTION_TAKE_SCREENSHOT && isSensitiveWindowActive()))) false
        else performGlobalAction(action)

    /** Query both Android states; error or missing system service denies UI automation. */
    private fun isSystemLockActiveOrUnknown(): Boolean = runCatching {
        val keyguard = getSystemService(Context.KEYGUARD_SERVICE) as? KeyguardManager
        keyguard == null || DeviceLockActionPolicy.blocksAutomation(
            keyguard.isDeviceLocked,
            keyguard.isKeyguardLocked
        )
    }.getOrDefault(true)

    /** Fail closed on locked OS, missing or truncated tree. Human touch is unaffected. */
    fun isSensitiveWindowActive(): Boolean {
        if (!io.jarvis.mobile.BuildConfig.APPLICATION_ID.endsWith(".lab")) return false
        return try { sensitiveWindowActive() } catch (_: Exception) { true }
    }

    private fun sensitiveWindowActive(): Boolean {
        if (isSystemLockActiveOrUnknown()) return true
        val root = rootInActiveWindow ?: return true
        val pkg = root.packageName?.toString()
        if (pkg.isNullOrBlank()) return true
        if (SensitiveUiActionPolicy.isSensitiveWindow(pkg, false)) return true
        var inspected = 0
        var truncated = false
        fun hasPassword(node: AccessibilityNodeInfo?): Boolean {
            if (node == null) { truncated = true; return false }
            if (inspected >= MAX_SENSITIVE_WINDOW_NODES) {
                truncated = true
                return false
            }
            inspected++
            if (node.isPassword) return true
            for (index in 0 until node.childCount) {
                // Stop parent loops as well: limiting recursive visits alone
                // would still fetch every remaining sibling through Binder.
                if (inspected >= MAX_SENSITIVE_WINDOW_NODES) {
                    truncated = true
                    return false
                }
                if (hasPassword(node.getChild(index))) return true
                if (truncated) return false
            }
            return false
        }
        val hasPasswordField = hasPassword(root)
        return truncated || SensitiveUiActionPolicy.isSensitiveWindow(pkg, hasPasswordField)
    }

    fun tap(x: Float, y: Float): Boolean {
        if (isSensitiveWindowActive()) return false
        val marker = showGestureIndicator(x, y, x, y, TAP_COMPLETION_TIMEOUT_MS)
        val path = Path().apply {
            moveTo(x, y)
        }
        val gesture = GestureDescription.Builder()
            .addStroke(GestureDescription.StrokeDescription(path, 0, 70))
            .build()

        val completed = java.util.concurrent.CountDownLatch(1)
        val succeeded = java.util.concurrent.atomic.AtomicBoolean(false)
        val accepted = dispatchGesture(
            gesture,
            object : GestureResultCallback() {
                override fun onCompleted(gestureDescription: GestureDescription?) {
                    hideGestureIndicator(marker)
                    succeeded.set(true)
                    completed.countDown()
                }

                override fun onCancelled(gestureDescription: GestureDescription?) {
                    hideGestureIndicator(marker)
                    completed.countDown()
                }
            },
            null
        )
        if (!accepted) { hideGestureIndicator(marker); return false }

        return try {
            completed.await(
                TAP_COMPLETION_TIMEOUT_MS,
                java.util.concurrent.TimeUnit.MILLISECONDS
            ) && succeeded.get()
        } catch (_: InterruptedException) {
            Thread.currentThread().interrupt()
            false
        }
    }

    fun swipe(fromX: Float, fromY: Float, toX: Float, toY: Float, durationMs: Long): Boolean {
        if (isSensitiveWindowActive()) return false
        val safeDurationMs =
            durationMs.coerceIn(MIN_GESTURE_DURATION_MS, MAX_GESTURE_DURATION_MS)
        val marker = showGestureIndicator(fromX, fromY, toX, toY, safeDurationMs + GESTURE_COMPLETION_MARGIN_MS)
        val path = Path().apply {
            moveTo(fromX, fromY)
            lineTo(toX, toY)
        }
        val gesture = GestureDescription.Builder()
            .addStroke(GestureDescription.StrokeDescription(path, 0, safeDurationMs))
            .build()

        val completed = java.util.concurrent.CountDownLatch(1)
        val succeeded = java.util.concurrent.atomic.AtomicBoolean(false)
        val accepted = dispatchGesture(
            gesture,
            object : GestureResultCallback() {
                override fun onCompleted(gestureDescription: GestureDescription?) {
                    hideGestureIndicator(marker)
                    succeeded.set(true)
                    completed.countDown()
                }

                override fun onCancelled(gestureDescription: GestureDescription?) {
                    hideGestureIndicator(marker)
                    completed.countDown()
                }
            },
            null
        )
        if (!accepted) { hideGestureIndicator(marker); return false }

        return try {
            completed.await(
                safeDurationMs + GESTURE_COMPLETION_MARGIN_MS,
                java.util.concurrent.TimeUnit.MILLISECONDS
            ) && succeeded.get()
        } catch (_: InterruptedException) {
            Thread.currentThread().interrupt()
            false
        }
    }

    fun clickText(text: String, cameraCaptureConfirmed: Boolean = false): Boolean {
        if (isSensitiveWindowActive()) return false
        val root = rootInActiveWindow ?: return false
        val target = root.findAccessibilityNodeInfosByText(text)
            .firstOrNull { it.isVisibleToUser }
            ?: return false
        return clickNodeOrParent(target, Action.ClickText(text), cameraCaptureConfirmed)
    }

    fun clickViewId(viewId: String, cameraCaptureConfirmed: Boolean = false): Boolean {
        if (isSensitiveWindowActive()) return false
        val root = rootInActiveWindow ?: return false
        val target = root.findAccessibilityNodeInfosByViewId(viewId)
            .firstOrNull { it.isVisibleToUser }
            ?: return false
        return clickNodeOrParent(target, Action.ClickViewId(viewId), cameraCaptureConfirmed)
    }

    fun typeText(text: String): Boolean {
        if (isSensitiveWindowActive()) return false
        val root = rootInActiveWindow ?: return false
        val focused = root.findFocus(AccessibilityNodeInfo.FOCUS_INPUT) ?: return false
        if (focused.isPassword) return false
        return setNodeText(focused, text)
    }

    fun typeTextByViewId(viewId: String, text: String): Boolean {
        if (isSensitiveWindowActive()) return false
        val root = rootInActiveWindow ?: return false
        val target = root.findAccessibilityNodeInfosByViewId(viewId)
            .firstOrNull { it.isVisibleToUser && it.isEditable && !it.isPassword }
            ?: return false
        return setNodeText(target, text)
    }

    fun scrollForward(): Boolean =
        if (isSensitiveWindowActive()) false
        else findScrollableNode(rootInActiveWindow)
            ?.performAction(AccessibilityNodeInfo.ACTION_SCROLL_FORWARD)
            ?: false

    fun scrollBackward(): Boolean =
        if (isSensitiveWindowActive()) false
        else findScrollableNode(rootInActiveWindow)
            ?.performAction(AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD)
            ?: false

    private fun setNodeText(node: AccessibilityNodeInfo, text: String): Boolean {
        val args = Bundle().apply {
            putCharSequence(
                AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE,
                text
            )
        }
        return node.performAction(
            AccessibilityNodeInfo.ACTION_SET_TEXT,
            args
        )
    }

    private fun findScrollableNode(node: AccessibilityNodeInfo?): AccessibilityNodeInfo? {
        if (node == null) return null
        if (node.isVisibleToUser && node.isScrollable) return node

        for (i in 0 until node.childCount) {
            val found = findScrollableNode(node.getChild(i))
            if (found != null) return found
        }
        return null
    }

    fun describeText(text: String): String {
        if (isSensitiveWindowActive()) return ""
        val root = rootInActiveWindow ?: return ""
        val target = root.findAccessibilityNodeInfosByText(text)
            .firstOrNull { it.isVisibleToUser }
            ?: return ""
        return describeNodeChain(target)
    }

    fun describeViewId(viewId: String): String {
        if (isSensitiveWindowActive()) return ""
        val root = rootInActiveWindow ?: return ""
        val target = root.findAccessibilityNodeInfosByViewId(viewId)
            .firstOrNull { it.isVisibleToUser }
            ?: return ""
        return describeNodeChain(target)
    }

    fun describeNodeAt(x: Float, y: Float): String {
        if (isSensitiveWindowActive()) return ""
        val root = rootInActiveWindow ?: return ""

        var best: AccessibilityNodeInfo? = null
        var bestArea = Long.MAX_VALUE

        fun walk(node: AccessibilityNodeInfo?) {
            if (node == null || !node.isVisibleToUser) return

            val bounds = Rect().also { node.getBoundsInScreen(it) }
            if (bounds.contains(x.toInt(), y.toInt())) {
                val area = bounds.width().toLong() * bounds.height().toLong()
                if (area in 1 until bestArea) {
                    best = node
                    bestArea = area
                }
            }

            for (i in 0 until node.childCount) {
                walk(node.getChild(i))
            }
        }

        walk(root)
        var node: AccessibilityNodeInfo? =
            best ?: return ""

        val labels = linkedSetOf<String>()

        repeat(5) {
            val current = node ?: return@repeat

            if (current.isPassword) {
                labels += "[REDACTED]"
            } else {
                current.text
                    ?.toString()
                    ?.trim()
                    ?.takeIf { it.isNotBlank() }
                    ?.let { labels += it }

                current.contentDescription
                    ?.toString()
                    ?.trim()
                    ?.takeIf { it.isNotBlank() }
                    ?.let { labels += it }

                current.viewIdResourceName
                    ?.trim()
                    ?.takeIf { it.isNotBlank() }
                    ?.let { labels += it }
            }

            node = current.parent
        }

        return labels
            .joinToString(" | ")
            .take(700)
    }

    private fun describeNodeChain(start: AccessibilityNodeInfo): String {
        var node: AccessibilityNodeInfo? = start
        val labels = linkedSetOf<String>()

        repeat(5) {
            val current = node ?: return@repeat

            if (current.isPassword) {
                labels += "[REDACTED]"
            } else {
                current.text
                    ?.toString()
                    ?.trim()
                    ?.takeIf { it.isNotBlank() }
                    ?.let { labels += it }

                current.contentDescription
                    ?.toString()
                    ?.trim()
                    ?.takeIf { it.isNotBlank() }
                    ?.let { labels += it }

                current.viewIdResourceName
                    ?.trim()
                    ?.takeIf { it.isNotBlank() }
                    ?.let { labels += it }
            }

            node = current.parent
        }

        return labels
            .joinToString(" | ")
            .take(700)
    }

    fun screenSummary(maxNodes: Int = 160): String {
        if (isSensitiveWindowActive()) return "SENSITIVE_WINDOW_REDACTED"
        val root = rootInActiveWindow ?: return ""
        val out = StringBuilder()
        var seen = 0

        fun walk(node: AccessibilityNodeInfo?, depth: Int) {
            if (node == null || seen >= maxNodes) return
            seen++
            val password = node.isPassword
            val text = if (password) {
                "[REDACTED]"
            } else {
                node.text?.toString()?.trim().orEmpty()
            }
            val desc = if (password) {
                "[REDACTED]"
            } else {
                node.contentDescription?.toString()?.trim().orEmpty()
            }
            val viewId = node.viewIdResourceName.orEmpty()
            val bounds = Rect().also { node.getBoundsInScreen(it) }

            if (
                text.isNotEmpty() ||
                desc.isNotEmpty() ||
                viewId.isNotEmpty() ||
                node.isClickable ||
                node.isEditable ||
                node.isScrollable
            ) {
                out.append(depth)
                    .append('|')
                    .append(node.className ?: "")
                    .append("|pkg=").append(node.packageName ?: "")
                    .append("|id=").append(viewId.take(180))
                    .append("|text=").append(text.take(180))
                    .append("|desc=").append(desc.take(180))
                    .append("|bounds=")
                    .append(bounds.left).append(',')
                    .append(bounds.top).append(',')
                    .append(bounds.right).append(',')
                    .append(bounds.bottom)
                    .append("|clickable=").append(node.isClickable)
                    .append("|editable=").append(node.isEditable)
                    .append("|password=").append(password)
                    .append("|scrollable=").append(node.isScrollable)
                    .append('\n')
            }
            for (i in 0 until node.childCount) walk(node.getChild(i), depth + 1)
        }

        walk(root, 0)
        return out.toString()
    }

    private fun clickNodeOrParent(
        node: AccessibilityNodeInfo?,
        action: Action,
        cameraCaptureConfirmed: Boolean
    ): Boolean {
        if (isSensitiveWindowActive()) return false
        // The node selected now may differ from the one observed by the planner.
        // Preserve child labels while checking each clickable ancestor.
        val selectedDescription = node?.let { describeNodeChain(it) }.orEmpty()
        var current = node
        repeat(8) {
            val candidate = current ?: return false
            if (candidate.isClickable) {
                val actualTarget = selectedDescription + " | " + describeNodeChain(candidate)
                if (!ActionSafetyPolicy.canDispatch(action, actualTarget, cameraCaptureConfirmed)) {
                    throw SecurityException("Camera shutter requires separate confirmation")
                }
                if (candidate.performAction(AccessibilityNodeInfo.ACTION_CLICK)) return true
            }
            current = candidate.parent
        }
        return false
    }

    companion object {
        private const val MAX_SENSITIVE_WINDOW_NODES = 512
        private const val TAP_COMPLETION_TIMEOUT_MS = 1_000L
        private const val MIN_GESTURE_DURATION_MS = 80L
        private const val MAX_GESTURE_DURATION_MS = 2_000L
        private const val GESTURE_COMPLETION_MARGIN_MS = 750L

        @Volatile
        var instance: JarvisAccessibilityService? = null
            private set
    }
}
