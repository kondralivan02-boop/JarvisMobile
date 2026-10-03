package io.jarvis.mobile.agent

import java.util.Locale

object ActionSafetyPolicy {

    fun confirmationText(
        action: Action,
        targetDescriptor: String = ""
    ): String? {
        return when (action) {
            is Action.CallContact ->
                "Позвонить контакту " + action.name

            is Action.CallNumber ->
                "Позвонить по номеру " + action.number

            is Action.DismissNotification ->
                "Удалить уведомление: " + action.query

            is Action.ClickText ->
                riskyClickDescription(action.text)

            is Action.ClickViewId ->
                riskyClickDescription(action.viewId)

            is Action.Tap ->
                riskyClickDescription(targetDescriptor)

            else -> null
        }
    }

    private fun riskyClickDescription(label: String): String? {
        val normalized = label
            .lowercase(Locale.ROOT)
            .replace('_', ' ')
            .replace('-', ' ')
            .trim()

        if (normalized.isBlank()) return null

        val risky = RISKY_TERMS.firstOrNull { normalized.contains(it) }
            ?: return null

        return "Подтвердить потенциально необратимое нажатие: " +
            label.take(180) +
            " (" + risky + ")"
    }

    private val RISKY_TERMS = listOf(
        "отправ",
        "send",
        "submit",
        "оплат",
        "pay",
        "payment",
        "купить",
        "покуп",
        "purchase",
        "buy",
        "перевод",
        "transfer",
        "удал",
        "delete",
        "erase",
        "remove account",
        "установ",
        "install",
        "uninstall",
        "подпис",
        "subscribe",
        "заказать",
        "order",
        "опубликов",
        "publish",
        "post"
    )
}
