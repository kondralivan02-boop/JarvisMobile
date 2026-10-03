package io.jarvis.mobile.agent

import io.jarvis.mobile.openai.OpenAiClient
import io.jarvis.mobile.openai.OpenAiSession
import org.json.JSONObject

class AgentOrchestrator(
    private val engine: ActionEngine,
    private val client: OpenAiClient = OpenAiClient()
) {
    data class Outcome(val reply: String, val results: List<String>)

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

        if (actions != null) {
            for (i in 0 until actions.length()) {
                val obj = actions.optJSONObject(i) ?: continue
                val action = parseAction(obj) ?: continue
                results += engine.execute(action).fold(
                    onSuccess = { it },
                    onFailure = { "ERROR: ${it.message}" }
                )
            }
        }
        return Outcome(reply = reply, results = results)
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
        "call_number" -> Action.CallNumber(o.getString("number"))
        else -> null
    }
}
