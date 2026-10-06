package io.jarvis.mobile.agent

import java.util.Locale

object LocalCommandRouter {
    data class Match(
        val action: Action,
        val successReply: String
    )

    fun match(raw: String): Match? {
        val command = normalize(raw)

        return when (command) {
            "включи фонарик",
            "фонарик включи",
            "зажги фонарик" ->
                Match(
                    action = Action.SetFlashlight(true),
                    successReply = "Фонарик включён."
                )

            "выключи фонарик",
            "фонарик выключи",
            "погаси фонарик" ->
                Match(
                    action = Action.SetFlashlight(false),
                    successReply = "Фонарик выключен."
                )

            "домой",
            "на главный экран",
            "вернись на главный экран",
            "открой главный экран" ->
                Match(
                    action = Action.Home,
                    successReply = "Главный экран открыт."
                )

            "назад",
            "вернись назад" ->
                Match(
                    action = Action.Back,
                    successReply = "Вернулся назад."
                )

            "последние приложения",
            "открой последние приложения",
            "покажи последние приложения" ->
                Match(
                    action = Action.Recents,
                    successReply = "Последние приложения открыты."
                )

            "покажи уведомления",
            "покажи мои уведомления",
            "открой уведомления",
            "открой панель уведомлений" ->
                Match(
                    action = Action.Notifications,
                    successReply = "Уведомления открыты."
                )

            else -> null
        }
    }

    private fun normalize(raw: String): String =
        raw
            .lowercase(Locale.ROOT)
            .replace('ё', 'е')
            .replace(Regex("[!?.,:;]+"), " ")
            .replace(Regex("\\s+"), " ")
            .trim()
}
