package io.jarvis.mobile.notifications

import android.app.Notification
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import java.util.Locale

class JarvisNotificationListenerService : NotificationListenerService() {

    override fun onListenerConnected() {
        instance = this
    }

    override fun onListenerDisconnected() {
        if (instance === this) instance = null
    }

    override fun onDestroy() {
        if (instance === this) instance = null
        super.onDestroy()
    }

    fun summary(maxItems: Int = 20): String {
        val items = activeNotifications
            ?.take(maxItems)
            .orEmpty()

        if (items.isEmpty()) return "No active notifications"

        return items.mapIndexed { index, sbn ->
            val title = sbn.notification.extras
                .getCharSequence(Notification.EXTRA_TITLE)
                ?.toString()
                ?.trim()
                .orEmpty()
            val text = sbn.notification.extras
                .getCharSequence(Notification.EXTRA_TEXT)
                ?.toString()
                ?.trim()
                .orEmpty()

            buildString {
                append(index + 1)
                append("|package=")
                append(sbn.packageName)
                append("|title=")
                append(title.take(180))
                append("|text=")
                append(text.take(300))
                append("|clearable=")
                append(sbn.isClearable)
            }
        }.joinToString("\n")
    }

    fun openMatching(query: String): String {
        val target = findUnique(query)
        val intent = target.notification.contentIntent
            ?: error("Notification cannot be opened")
        intent.send()
        return "Notification open request sent for " +
            target.packageName
    }

    fun validateDismissTarget(query: String): String {
        val target = findUnique(query)
        require(target.isClearable) {
            "Notification is not clearable: " +
                target.packageName
        }
        return "Notification ready for dismissal from " +
            target.packageName
    }

    fun dismissMatching(query: String): String {
        val target = findUnique(query)
        require(target.isClearable) {
            "Notification is not clearable: " +
                target.packageName
        }

        val key = target.key
        cancelNotification(key)

        val deadline =
            System.currentTimeMillis() +
                DISMISS_VERIFY_TIMEOUT_MS

        while (System.currentTimeMillis() < deadline) {
            if (!isActive(key)) {
                return "Dismissed notification from " +
                    target.packageName
            }
            Thread.sleep(DISMISS_VERIFY_POLL_MS)
        }

        error(
            "Notification dismissal was not confirmed: " +
                target.packageName
        )
    }

    private fun isActive(key: String): Boolean =
        activeNotifications
            ?.any { it.key == key }
            ?: false

    private fun findUnique(query: String): StatusBarNotification {
        val needle = query.trim()
        require(needle.isNotBlank()) {
            "Notification query is empty"
        }

        val matches = activeNotifications
            ?.filter { matches(it, needle) }
            .orEmpty()

        require(matches.isNotEmpty()) {
            "Notification not found: $needle"
        }
        require(matches.size == 1) {
            "Notification query is ambiguous; matches=" +
                matches.size
        }
        return matches.single()
    }

    private fun matches(
        sbn: StatusBarNotification,
        query: String
    ): Boolean {
        val extras = sbn.notification.extras
        val fields = listOf(
            sbn.packageName,
            extras
                .getCharSequence(Notification.EXTRA_TITLE)
                ?.toString()
                .orEmpty(),
            extras
                .getCharSequence(Notification.EXTRA_TEXT)
                ?.toString()
                .orEmpty(),
            extras
                .getCharSequence(Notification.EXTRA_SUB_TEXT)
                ?.toString()
                .orEmpty(),
            extras
                .getCharSequence(Notification.EXTRA_BIG_TEXT)
                ?.toString()
                .orEmpty()
        )
            .map(::normalizeForMatch)

        val queryTokens =
            normalizeForMatch(query)
                .split(' ')
                .filter { it.isNotBlank() }

        if (queryTokens.isEmpty()) {
            return false
        }

        return queryTokens.all { token ->
            fields.any { field ->
                field.contains(token)
            }
        }
    }

    private fun normalizeForMatch(value: String): String =
        value
            .lowercase(Locale.ROOT)
            .replace(
                Regex("[^\\p{L}\\p{N}]+"),
                " "
            )
            .trim()

    companion object {
        private const val DISMISS_VERIFY_TIMEOUT_MS =
            1_500L
        private const val DISMISS_VERIFY_POLL_MS =
            100L

        @Volatile
        var instance: JarvisNotificationListenerService? = null
            private set
    }
}
