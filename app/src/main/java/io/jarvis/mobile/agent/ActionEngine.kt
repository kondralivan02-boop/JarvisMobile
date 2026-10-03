package io.jarvis.mobile.agent

import android.accessibilityservice.AccessibilityService
import android.content.Context
import android.content.Intent
import android.net.Uri
import io.jarvis.mobile.accessibility.JarvisAccessibilityService

class ActionEngine(private val context: Context) {

    fun execute(action: Action): Result<String> = runCatching {
        when (action) {
            is Action.OpenApp -> openApp(action.appName)
            Action.Home -> requireService().global(AccessibilityService.GLOBAL_ACTION_HOME)
                .requireSuccess("Home")
            Action.Back -> requireService().global(AccessibilityService.GLOBAL_ACTION_BACK)
                .requireSuccess("Back")
            Action.Recents -> requireService().global(AccessibilityService.GLOBAL_ACTION_RECENTS)
                .requireSuccess("Recents")
            Action.Notifications -> requireService().global(AccessibilityService.GLOBAL_ACTION_NOTIFICATIONS)
                .requireSuccess("Notifications")
            Action.QuickSettings -> requireService().global(AccessibilityService.GLOBAL_ACTION_QUICK_SETTINGS)
                .requireSuccess("Quick settings")
            is Action.Tap -> requireService().tap(action.x, action.y).requireSuccess("Tap")
            is Action.Swipe -> requireService().swipe(
                action.fromX,
                action.fromY,
                action.toX,
                action.toY,
                action.durationMs
            ).requireSuccess("Swipe")
            is Action.ClickText -> requireService().clickText(action.text).requireSuccess("Click text")
            is Action.TypeText -> requireService().typeText(action.text).requireSuccess("Type text")
            is Action.CallNumber -> callNumber(action.number)
        }
    }

    fun screenSummary(): String = JarvisAccessibilityService.instance?.screenSummary().orEmpty()

    private fun requireService(): JarvisAccessibilityService =
        JarvisAccessibilityService.instance
            ?: error("Accessibility service is not enabled")

    private fun openApp(name: String): String {
        val pm = context.packageManager
        val apps = pm.queryIntentActivities(
            Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER),
            0
        )
        val match = apps.firstOrNull {
            it.loadLabel(pm).toString().contains(name, ignoreCase = true)
        } ?: error("App not found: $name")

        val launch = pm.getLaunchIntentForPackage(match.activityInfo.packageName)
            ?: error("Cannot launch: $name")
        launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        context.startActivity(launch)
        return "Opened ${match.loadLabel(pm)}"
    }

    private fun callNumber(number: String): String {
        val cleaned = number.filter { it.isDigit() || it == '+' }
        require(cleaned.isNotBlank()) { "Phone number is empty" }
        val intent = Intent(Intent.ACTION_CALL, Uri.parse("tel:$cleaned"))
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        context.startActivity(intent)
        return "Calling $cleaned"
    }

    private fun Boolean.requireSuccess(label: String): String {
        if (!this) error("$label action was rejected")
        return "$label OK"
    }
}
