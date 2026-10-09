package io.jarvis.mobile.agent.intent

import java.util.Locale

/** A user request, separate from the Android Action chosen by the planner. */
enum class IntentKind {
    TAKE_PHOTO, TAKE_SCREENSHOT, OPEN_APP, GO_HOME, GO_BACK,
    SHOW_RECENTS, READ_NOTIFICATIONS, OPEN_NOTIFICATION,
    DISMISS_NOTIFICATION, PLAY_MEDIA, SEND_MESSAGE, CALL,
    SET_ALARM, SET_TIMER, GENERIC_AGENT_TASK
}

data class CommandIntent(
    val kind: IntentKind,
    val ambiguousCapture: Boolean = false,
    val prohibitsCameraCapture: Boolean = false,
    val prohibitsScreenCapture: Boolean = false
)

/** Conservative, offline classifier. Unknown requests remain generic, not guessed. */
/** Android regex already handles Unicode word classes; do not require JVM-only flags. */
object IntentClassifier {
    private val photoRequest = Regex("""\b(?:сфотографируй|сфоткай|сними\s+(?:мне\s+)?фото|сделай\s+(?:мне\s+)?(?:фото|фотографию)|take\s+(?:a\s+)?(?:photo|picture))\b""")
    private val screenshotRequest = Regex("""\b(?:скриншот|скриншотик|скрин|screenshot|screen\s+capture|снимок\s+экрана|сфотографируй\s+экран)\b""")
    private val vagueShot = Regex("""\b(?:сделай|сними)\s+(?:мне\s+)?снимок\b""")
    private val cameraNegation = Regex("""\b(?:не\s+(?:делай|снимай)\s+(?:мне\s+)?(?:фото|фотографию|снимок)|не\s+(?:фотографируй|сфотографируй|фоткай)|без\s+(?:фото|фотографии|съемки|снимка))\b""")
    private val screenNegation = Regex("""\b(?:не\s+(?:делай|снимай)\s+(?:мне\s+)?(?:скриншот|скрин|снимок\s+экрана)|без\s+(?:скриншота|скрина|снимка\s+экрана))\b""")

    fun classify(raw: String): CommandIntent {
        val text = raw.lowercase(Locale.ROOT).replace('ё', 'е')
            .replace(Regex("""\s+"""), " ").trim()
        val noPhoto = cameraNegation.containsMatchIn(text)
        val noScreen = screenNegation.containsMatchIn(text)
        val photo = photoRequest.containsMatchIn(text) && !noPhoto &&
            !Regex("""\bсфотографируй\s+экран\b""").containsMatchIn(text)
        val screen = screenshotRequest.containsMatchIn(text) && !noScreen
        val vague = vagueShot.containsMatchIn(text) && !noPhoto && !screen && !photo
        val mixed = photo && screen
        val kind = when {
            mixed || vague -> IntentKind.GENERIC_AGENT_TASK
            screen -> IntentKind.TAKE_SCREENSHOT
            photo -> IntentKind.TAKE_PHOTO
            Regex("""\b(?:открой|запусти|открыть)\s+(?:приложение\s+)?(?:камеру|camera)\b""").containsMatchIn(text) -> IntentKind.OPEN_APP
            text in setOf("домой", "на главный экран", "вернись на главный экран") -> IntentKind.GO_HOME
            text in setOf("назад", "вернись назад") -> IntentKind.GO_BACK
            text.contains("последние приложения") -> IntentKind.SHOW_RECENTS
            text.contains("удали уведомление") || text.contains("убери уведомление") -> IntentKind.DISMISS_NOTIFICATION
            text.contains("открой уведомление") -> IntentKind.OPEN_NOTIFICATION
            text.contains("уведомления") -> IntentKind.READ_NOTIFICATIONS
            Regex("""\b(?:включи|запусти|поставь)\s+(?:музыку|трек|песню)\b""").containsMatchIn(text) -> IntentKind.PLAY_MEDIA
            Regex("""\b(?:отправь|напиши)\s+(?:сообщение|смс|sms)\b""").containsMatchIn(text) -> IntentKind.SEND_MESSAGE
            Regex("""\b(?:позвони|набери\s+номер)\b""").containsMatchIn(text) -> IntentKind.CALL
            text.contains("будильник") -> IntentKind.SET_ALARM
            text.contains("таймер") -> IntentKind.SET_TIMER
            else -> IntentKind.GENERIC_AGENT_TASK
        }
        return CommandIntent(kind, ambiguousCapture = mixed || vague,
            prohibitsCameraCapture = noPhoto,
            prohibitsScreenCapture = noScreen)
    }
}
