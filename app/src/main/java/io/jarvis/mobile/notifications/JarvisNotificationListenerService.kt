package io.jarvis.mobile.notifications

import android.app.Notification
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification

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
            }
        }.joinToString("\n")
    }

    fun openMatching(query: String): String {
        val target = findUnique(query)
        val intent = target.notification.contentIntent
            ?: error("Notification cannot be opened")
        intent.send()
        return "Opened notification from " + target.packageName
    }

    fun dismissMatching(query: String): String {
        val target = findUnique(query)
        cancelNotification(target.key)
        return "Dismissed notification from " + target.packageName
    }

    private fun findUnique(query: String): StatusBarNotification {
        val needle = query.trim()
        require(needle.isNotBlank()) { "Notification query is empty" }

        val matches = activeNotifications
            ?.filter { matches(it, needle) }
            .orEmpty()

        require(matches.isNotEmpty()) { "Notification not found: $needle" }
        require(matches.size == 1) {
            "Notification query is ambiguous; matches=" + matches.size
        }
        return matches.single()
    }

    private fun matches(sbn: StatusBarNotification, query: String): Boolean {
        val extras = sbn.notification.extras
        val title = extras.getCharSequence(Notification.EXTRA_TITLE)?.toString().orEmpty()
        val text = extras.getCharSequence(Notification.EXTRA_TEXT)?.toString().orEmpty()
        return sbn.packageName.contains(query, ignoreCase = true) ||
            title.contains(query, ignoreCase = true) ||
            text.contains(query, ignoreCase = true)
    }

    companion object {
        @Volatile
        var instance: JarvisNotificationListenerService? = null
            private set
    }
}
