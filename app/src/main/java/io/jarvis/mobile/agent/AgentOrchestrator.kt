package io.jarvis.mobile.agent

import io.jarvis.mobile.openai.OpenAiClient
import io.jarvis.mobile.openai.OpenAiSession
import org.json.JSONObject

class AgentOrchestrator(
    private val engine: ActionEngine,
    private val client: OpenAiClient = OpenAiClient()
) {
    data class Outcome(
        val reply: String,
        val results: List<String>,
        val pendingConfirmation: Action? = null,
        val confirmationText: String? = null
    )

    fun executeConfirmed(action: Action): Result<String> = engine.execute(action)

    fun run(session: OpenAiSession, model: String, userText: String): Outcome {
        val raw = client.askForActionPlan(
            accessToken = session.accessToken,
            model = model,
            userText = userText,
            screenSummary = engine.screenSummary()
        )
        val root = JSONObject(raw)
        val reply = root.optString("reply", "")
        val actions = root.optJSONArray("actions")
        val results = mutableListOf<String>()
        var pendingConfirmation: Action? = null
        var confirmationText: String? = null

        if (actions != null) {
            for (i in 0 until actions.length()) {
                val obj = actions.optJSONObject(i) ?: continue
                val action = parseAction(obj) ?: continue
                if (requiresConfirmation(action)) {
                    if (pendingConfirmation == null) {
                        pendingConfirmation = action
                        confirmationText = describeForConfirmation(action)
                        results += "CONFIRMATION_REQUIRED: $confirmationText"
                    } else {
                        results += "SKIPPED: another confirmation is already pending"
                    }
                } else {
                    results += engine.execute(action).fold(
                        onSuccess = { it },
                        onFailure = { "ERROR: ${it.message}" }
                    )
                }
            }
        }
        return Outcome(
            reply = reply,
            results = results,
            pendingConfirmation = pendingConfirmation,
            confirmationText = confirmationText
        )
    }

    private fun requiresConfirmation(action: Action): Boolean =
        action is Action.CallNumber || action is Action.CallContact

    private fun describeForConfirmation(action: Action): String = when (action) {
        is Action.CallContact -> "Позвонить контакту ${action.name}"
        is Action.CallNumber -> "Позвонить по номеру ${action.number}"
        else -> "Выполнить действие"
    }

    private fun parseAction(o: JSONObject): Action? = when (o.optString("type")) {
        "open_app" -> Action.OpenApp(o.getString("app"))
        "home" -> Action.Home
        "back" -> Action.Back
        "recents" -> Action.Recents
        "notifications" -> Action.Notifications
        "quick_settings" -> Action.QuickSettings
        "tap" -> Action.Tap(o.getDouble("x").toFloat(), o.getDouble("y").toFloat())
        "swipe" -> Action.Swipe(
            o.getDouble("fromX").toFloat(),
            o.getDouble("fromY").toFloat(),
            o.getDouble("toX").toFloat(),
            o.getDouble("toY").toFloat(),
            o.optLong("durationMs", 450L)
        )
        "click_text" -> Action.ClickText(o.getString("text"))
        "type_text" -> Action.TypeText(o.getString("text"))
        "set_volume" -> Action.SetVolume(o.getInt("percent"))
        "media_play_pause" -> Action.MediaPlayPause
        "media_next" -> Action.MediaNext
        "media_previous" -> Action.MediaPrevious
        "call_contact" -> Action.CallContact(o.getString("name"))
        "call_number" -> Action.CallNumber(o.getString("number"))
        else -> null
    }
}
