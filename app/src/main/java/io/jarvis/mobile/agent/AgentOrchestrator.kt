package io.jarvis.mobile.agent

import io.jarvis.mobile.openai.OpenAiClient
import io.jarvis.mobile.openai.OpenAiSession
import org.json.JSONObject

class AgentOrchestrator(
    private val engine: ActionEngine,
    private val client: OpenAiClient
) {
    data class Outcome(
        val reply: String,
        val results: List<String>,
        val pendingConfirmation: Action? = null,
        val confirmationText: String? = null
    )

    fun executeConfirmed(
        action: Action,
        allowAndroidActions: Boolean
    ): Result<String> {
        if (!allowAndroidActions) {
            return Result.failure(
                SecurityException(
                    "Confirmed Android action refused: owner authorization is no longer valid"
                )
            )
        }
        return engine.execute(action)
    }

    fun run(
        session: OpenAiSession,
        model: String,
        userText: String,
        conversation: List<Pair<String, String>> = emptyList(),
        allowAndroidActions: Boolean = true,
        attachmentName: String? = null,
        attachmentText: String? = null,
        attachmentImageDataUrls: List<String> = emptyList()
    ): Outcome {
        val results = mutableListOf<String>()
        var finalReply = ""
        var previousResult: String? = null

        for (round in 0 until MAX_AGENT_STEPS) {
            val requestText = if (round == 0) {
                userText
            } else {
                buildString {
                    append("Original user request: ")
                    append(userText)
                    append("\nPrevious Android action result: ")
                    append(previousResult.orEmpty())
                    append("\nThe screen has been observed again. Continue only if another action is needed.")
                }
            }

            val screenSummary = engine.screenSummary()
            val screenImage = if (
                engine.shouldUseVision(
                    screenSummary,
                    previousResult
                )
            ) {
                engine.captureVisionFrame()
            } else {
                null
            }

            val raw = if (screenImage != null) {
                runCatching {
                    client.askForActionPlan(
                        session = session,
                        model = model,
                        userText = requestText,
                        screenSummary = screenSummary,
                        conversation = conversation,
                        screenImageJpegBase64 = screenImage,
                        attachmentName = if (round == 0) attachmentName else null,
                        attachmentText = if (round == 0) attachmentText else null,
                        attachmentImageDataUrls = if (round == 0) attachmentImageDataUrls else emptyList()
                    )
                }.getOrElse {
                    if (it is io.jarvis.mobile.openai.ReauthRequiredException ||
                        it is io.jarvis.mobile.openai.SessionRefreshException ||
                        it is io.jarvis.mobile.openai.AuthProtocolException ||
                        it is io.jarvis.mobile.openai.AuthAfterRefreshException ||
                        it is io.jarvis.mobile.openai.OpenAiRequestAfterRefreshException ||
                        (it is io.jarvis.mobile.openai.OpenAiHttpException && it.statusCode == 401)) throw it
                    client.askForActionPlan(
                        session = session,
                        model = model,
                        userText = requestText,
                        screenSummary = screenSummary,
                        conversation = conversation,
                        attachmentName = if (round == 0) attachmentName else null,
                        attachmentText = if (round == 0) attachmentText else null,
                        attachmentImageDataUrls = if (round == 0) attachmentImageDataUrls else emptyList()
                    )
                }
            } else {
                client.askForActionPlan(
                    session = session,
                    model = model,
                    userText = requestText,
                    screenSummary = screenSummary,
                    conversation = conversation,
                    attachmentName = if (round == 0) attachmentName else null,
                    attachmentText = if (round == 0) attachmentText else null,
                    attachmentImageDataUrls = if (round == 0) attachmentImageDataUrls else emptyList()
                )
            }
            val root = JSONObject(raw)
            val plannedReply = root.optString("reply", "")
            val actions = root.optJSONArray("actions")

            if (actions == null || actions.length() == 0) {
                finalReply = plannedReply.ifBlank {
                    if (
                        previousResult
                            ?.startsWith("ERROR:") ==
                        true
                    ) {
                        "Не удалось выполнить действие"
                    } else {
                        "Готово"
                    }
                }
                return Outcome(
                    reply = finalReply,
                    results = results
                )
            }

            if (actions.length() > 1) {
                results += "MODEL_WARNING: only the first action was accepted"
            }

            val obj = actions.optJSONObject(0)
                ?: return Outcome(
                    reply = finalReply.ifBlank { "Не удалось разобрать следующий шаг" },
                    results = results
                )
            val action = parseAction(obj)
                ?: return Outcome(
                    reply = finalReply.ifBlank { "Получено неизвестное действие" },
                    results = results
                )

            if (!allowAndroidActions) {
                results += "ACTIONS_DISABLED: enrollment build"
                return Outcome(
                    reply =
                        "Android action was not executed: " +
                            "this enrollment build keeps device control disabled",
                    results = results
                )
            }

            val confirmation = engine.confirmationText(action)
            if (confirmation != null) {
                results += "CONFIRMATION_REQUIRED: " + confirmation
                return Outcome(
                    reply = "",
                    results = results,
                    pendingConfirmation = action,
                    confirmationText = confirmation
                )
            }

            val execution = executeConfirmed(action, allowAndroidActions = allowAndroidActions)
            val resultText = execution.fold(
                onSuccess = { it },
                onFailure = { "ERROR: " + (it.message ?: "unknown Android action failure") }
            )
            results += resultText
            previousResult = resultText

            Thread.sleep(
                if (execution.isFailure) {
                    FAILURE_SETTLE_DELAY_MS
                } else {
                    UI_SETTLE_DELAY_MS
                }
            )
        }

        results += "STOPPED: maximum agent steps reached"
        return Outcome(
            reply = "Остановился после максимального числа шагов без подтверждённого завершения",
            results = results
        )
    }

    private fun parseAction(o: JSONObject): Action? = when (o.optString("type")) {
        "open_app" -> Action.OpenApp(o.getString("app"))
        "home" -> Action.Home
        "back" -> Action.Back
        "recents" -> Action.Recents
        "notifications" -> Action.Notifications
        "read_notifications" -> Action.ReadNotifications
        "open_notification" -> Action.OpenNotification(o.getString("query"))
        "dismiss_notification" -> Action.DismissNotification(o.getString("query"))
        "notification_access_settings" -> Action.NotificationAccessSettings
        "quick_settings" -> Action.QuickSettings
        "lock_screen" -> Action.LockScreen
        "power_dialog" -> Action.PowerDialog
        "system_screenshot" -> Action.SystemScreenshot
        "internet_settings" -> Action.InternetSettings
        "bluetooth_settings" -> Action.BluetoothSettings
        "display_settings" -> Action.DisplaySettings
        "sound_settings" -> Action.SoundSettings
        "tap" -> Action.Tap(o.getDouble("x").toFloat(), o.getDouble("y").toFloat())
        "swipe" -> Action.Swipe(
            o.getDouble("fromX").toFloat(),
            o.getDouble("fromY").toFloat(),
            o.getDouble("toX").toFloat(),
            o.getDouble("toY").toFloat(),
            o.optLong("durationMs", 450L)
        )
        "click_text" -> Action.ClickText(o.getString("text"))
        "click_view_id" -> Action.ClickViewId(o.getString("viewId"))
        "type_text" -> Action.TypeText(o.getString("text"))
        "type_view_id" -> Action.TypeViewId(o.getString("viewId"), o.getString("text"))
        "scroll_forward" -> Action.ScrollForward
        "scroll_backward" -> Action.ScrollBackward
        "read_clipboard" -> Action.ReadClipboard
        "set_clipboard" -> Action.SetClipboard(o.getString("text"))
        "set_volume" -> Action.SetVolume(o.getInt("percent"))
        "set_flashlight" -> Action.SetFlashlight(o.getBoolean("enabled"))
        "set_alarm" -> Action.SetAlarm(o.getInt("hour"), o.getInt("minute"), o.optString("message", ""))
        "set_timer" -> Action.SetTimer(o.getInt("seconds"), o.optString("message", ""))
        "show_alarms" -> Action.ShowAlarms
        "show_timers" -> Action.ShowTimers
        "open_calendar" -> Action.OpenCalendar
        "create_calendar_event" -> Action.CreateCalendarEvent(
            title = o.getString("title"),
            startLocal = o.getString("startLocal"),
            durationMinutes = o.getInt("durationMinutes"),
            location = o.optString("location", ""),
            description = o.optString("description", "")
        )
        "media_play_app" -> Action.MediaPlayApp(o.getString("app"))
        "media_play_pause" -> Action.MediaPlayPause
        "media_next" -> Action.MediaNext
        "media_previous" -> Action.MediaPrevious
        "compose_sms_contact" -> Action.ComposeSmsContact(o.getString("name"), o.getString("text"))
        "compose_sms_number" -> Action.ComposeSmsNumber(o.getString("number"), o.getString("text"))
        "call_contact" -> Action.CallContact(o.getString("name"))
        "call_number" -> Action.CallNumber(o.getString("number"))
        else -> null
    }

    companion object {
        private const val MAX_AGENT_STEPS = 6
        private const val UI_SETTLE_DELAY_MS = 300L
        private const val FAILURE_SETTLE_DELAY_MS = 180L
    }
}
