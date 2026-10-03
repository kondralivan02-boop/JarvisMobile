package io.jarvis.mobile.agent

import android.accessibilityservice.AccessibilityService
import android.content.Context
import android.content.Intent
import android.media.AudioManager
import android.net.Uri
import android.view.KeyEvent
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
            is Action.SetVolume -> setVolume(action.percent)
            Action.MediaPlayPause -> mediaKey(KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE, "Media play/pause")
            Action.MediaNext -> mediaKey(KeyEvent.KEYCODE_MEDIA_NEXT, "Media next")
            Action.MediaPrevious -> mediaKey(KeyEvent.KEYCODE_MEDIA_PREVIOUS, "Media previous")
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

    private fun setVolume(percent: Int): String {
        val audio = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        val clamped = percent.coerceIn(0, 100)
        val max = audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
        val target = ((max * clamped) / 100.0).toInt().coerceIn(0, max)
        audio.setStreamVolume(AudioManager.STREAM_MUSIC, target, 0)
        return "Media volume $clamped%"
    }

    private fun mediaKey(keyCode: Int, label: String): String {
        val audio = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        audio.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, keyCode))
        audio.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_UP, keyCode))
        return "$label OK"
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
