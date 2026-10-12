package io.jarvis.mobile.agent.runtime

import io.jarvis.mobile.agent.Action
import io.jarvis.mobile.diagnostics.LocalActionEvidence
import io.jarvis.mobile.diagnostics.VoiceTaskTrace

/**
 * Privacy-safe receipt for an Android action actually attempted by AgentOrchestrator.
 *
 * It intentionally stores no action arguments, user text, model text, contacts,
 * coordinates, notification contents or screen data. The free-form engine result
 * remains available through the legacy Outcome.results path, but task truthfulness
 * must use this typed evidence instead of parsing those strings.
 */
data class ActionReceipt(
    val ordinal: Int,
    val kind: Kind,
    val evidence: VoiceTaskTrace.Evidence
) {
    init {
        require(ordinal > 0)
        require(evidence != VoiceTaskTrace.Evidence.NONE)
    }

    enum class Kind {
        OPEN_APP,
        HOME,
        BACK,
        RECENTS,
        NOTIFICATIONS,
        READ_NOTIFICATIONS,
        OPEN_NOTIFICATION,
        DISMISS_NOTIFICATION,
        NOTIFICATION_ACCESS_SETTINGS,
        QUICK_SETTINGS,
        LOCK_SCREEN,
        POWER_DIALOG,
        SYSTEM_SCREENSHOT,
        INTERNET_SETTINGS,
        BLUETOOTH_SETTINGS,
        DISPLAY_SETTINGS,
        SOUND_SETTINGS,
        TAP,
        SWIPE,
        CLICK_TEXT,
        CLICK_VIEW_ID,
        TYPE_TEXT,
        TYPE_VIEW_ID,
        SCROLL_FORWARD,
        SCROLL_BACKWARD,
        READ_CLIPBOARD,
        SET_CLIPBOARD,
        SET_VOLUME,
        SET_FLASHLIGHT,
        SET_ALARM,
        SET_TIMER,
        SHOW_ALARMS,
        SHOW_TIMERS,
        OPEN_CALENDAR,
        CREATE_CALENDAR_EVENT,
        MEDIA_PLAY_APP,
        MEDIA_PLAY_PAUSE,
        MEDIA_NEXT,
        MEDIA_PREVIOUS,
        COMPOSE_SMS_CONTACT,
        COMPOSE_SMS_NUMBER,
        CALL_CONTACT,
        CALL_NUMBER
    }

    fun confirmedAfterObservation(): ActionReceipt =
        if (evidence == VoiceTaskTrace.Evidence.RETURNED_UNVERIFIED) {
            copy(evidence = VoiceTaskTrace.Evidence.STATE_CONFIRMED)
        } else {
            this
        }

    companion object {
        fun fromExecution(
            ordinal: Int,
            action: Action,
            result: Result<String>
        ): ActionReceipt = ActionReceipt(
            ordinal = ordinal,
            kind = kindOf(action),
            evidence = LocalActionEvidence.classify(action, result)
        )

        fun kindOf(action: Action): Kind = when (action) {
            is Action.OpenApp -> Kind.OPEN_APP
            Action.Home -> Kind.HOME
            Action.Back -> Kind.BACK
            Action.Recents -> Kind.RECENTS
            Action.Notifications -> Kind.NOTIFICATIONS
            Action.ReadNotifications -> Kind.READ_NOTIFICATIONS
            is Action.OpenNotification -> Kind.OPEN_NOTIFICATION
            is Action.DismissNotification -> Kind.DISMISS_NOTIFICATION
            Action.NotificationAccessSettings -> Kind.NOTIFICATION_ACCESS_SETTINGS
            Action.QuickSettings -> Kind.QUICK_SETTINGS
            Action.LockScreen -> Kind.LOCK_SCREEN
            Action.PowerDialog -> Kind.POWER_DIALOG
            Action.SystemScreenshot -> Kind.SYSTEM_SCREENSHOT
            Action.InternetSettings -> Kind.INTERNET_SETTINGS
            Action.BluetoothSettings -> Kind.BLUETOOTH_SETTINGS
            Action.DisplaySettings -> Kind.DISPLAY_SETTINGS
            Action.SoundSettings -> Kind.SOUND_SETTINGS
            is Action.Tap -> Kind.TAP
            is Action.Swipe -> Kind.SWIPE
            is Action.ClickText -> Kind.CLICK_TEXT
            is Action.ClickViewId -> Kind.CLICK_VIEW_ID
            is Action.TypeText -> Kind.TYPE_TEXT
            is Action.TypeViewId -> Kind.TYPE_VIEW_ID
            Action.ScrollForward -> Kind.SCROLL_FORWARD
            Action.ScrollBackward -> Kind.SCROLL_BACKWARD
            Action.ReadClipboard -> Kind.READ_CLIPBOARD
            is Action.SetClipboard -> Kind.SET_CLIPBOARD
            is Action.SetVolume -> Kind.SET_VOLUME
            is Action.SetFlashlight -> Kind.SET_FLASHLIGHT
            is Action.SetAlarm -> Kind.SET_ALARM
            is Action.SetTimer -> Kind.SET_TIMER
            Action.ShowAlarms -> Kind.SHOW_ALARMS
            Action.ShowTimers -> Kind.SHOW_TIMERS
            Action.OpenCalendar -> Kind.OPEN_CALENDAR
            is Action.CreateCalendarEvent -> Kind.CREATE_CALENDAR_EVENT
            is Action.MediaPlayApp -> Kind.MEDIA_PLAY_APP
            Action.MediaPlayPause -> Kind.MEDIA_PLAY_PAUSE
            Action.MediaNext -> Kind.MEDIA_NEXT
            Action.MediaPrevious -> Kind.MEDIA_PREVIOUS
            is Action.ComposeSmsContact -> Kind.COMPOSE_SMS_CONTACT
            is Action.ComposeSmsNumber -> Kind.COMPOSE_SMS_NUMBER
            is Action.CallContact -> Kind.CALL_CONTACT
            is Action.CallNumber -> Kind.CALL_NUMBER
        }
    }
}
