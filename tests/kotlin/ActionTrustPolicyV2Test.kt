import io.jarvis.mobile.agent.Action
import io.jarvis.mobile.agent.ActionTrustPolicyV2

fun main() {
    var checked = 0
    fun expect(name: String, action: Action, expected: ActionTrustPolicyV2.Decision, label: String = "", verified: Boolean = false) {
        val actual = ActionTrustPolicyV2.decide(action, label, verified)
        check(actual == expected) { "$name expected=$expected actual=$actual" }
        checked++
    }
    val auto = ActionTrustPolicyV2.Decision.AUTO
    val review = ActionTrustPolicyV2.Decision.REVIEW_TARGET
    val confirm = ActionTrustPolicyV2.Decision.CONFIRM

    expect("open app", Action.OpenApp("Telegram"), auto)
    expect("display settings", Action.DisplaySettings, auto)
    expect("bluetooth settings", Action.BluetoothSettings, auto)
    expect("quick settings", Action.QuickSettings, auto)
    expect("volume", Action.SetVolume(40), auto)
    expect("torch", Action.SetFlashlight(true), auto)
    expect("read notifications", Action.ReadNotifications, auto)
    expect("compose but do not send SMS", Action.ComposeSmsContact("Саша", "Опоздаю"), auto)
    expect("media", Action.MediaNext, auto)
    expect("known UI navigation", Action.ClickText("Настройки"), auto, "Настройки", true)
    expect("known safe vertical swipe", Action.Swipe(0f, 0f, 0f, 300f), auto, "Список", true)
    expect("unknown tap is re-inspected not approved blindly", Action.Tap(20f, 50f), review)
    expect("unverified click", Action.ClickText("Настройки"), review, "Настройки")
    expect("unknown input target", Action.TypeText("привет"), review)
    expect("known input", Action.TypeText("привет"), auto, "Поле черновика", true)
    expect("call person", Action.CallContact("Мама"), confirm)
    expect("call number", Action.CallNumber("123"), confirm)
    expect("remove notification", Action.DismissNotification("Банк"), confirm)
    expect("screenshot", Action.SystemScreenshot, confirm)
    expect("camera shutter", Action.ClickText("Фото"), confirm, "Кнопка", true)
    expect("stale click target changed to camera", Action.ClickText("Настройки"), confirm, "Фото", true)
    expect("unknown coords currently camera", Action.Tap(20f, 50f), confirm, "shutter", false)
    expect("purchase", Action.ClickText("Оплатить"), confirm, "Оплатить", true)
    expect("dangerous target behind innocuous command", Action.ClickText("Продолжить"), confirm, "Удалить", true)
    expect("sensitive view id", Action.ClickViewId("app:id/send_button"), confirm, "", true)
    expect("dangerous swipe target", Action.Swipe(0f, 0f, 300f, 0f), confirm, "Перевод денег", true)
    expect("unverified safe vertical swipe", Action.Swipe(0f, 0f, 0f, 300f), review, "Список")
    expect("confirmed owner does not change decision", Action.ClickText("Опубликовать"), confirm, "Опубликовать", true)

    expect("verified but blank tap target is not permission", Action.Tap(20f, 50f), review, "", true)
    expect("verified but blank click target is not permission", Action.ClickText("Настройки"), review, "", true)
    expect("verified horizontal swipe still requires confirmation", Action.Swipe(0f, 0f, 300f, 0f), confirm, "Список", true)
    expect("verified blank vertical swipe target is not permission", Action.Swipe(0f, 0f, 0f, 300f), review, "", true)

    expect("verified but blank typing target is not permission", Action.TypeText("hello"), review, "", true)
    expect("verified but blank view-ID typing target is not permission", Action.TypeViewId("app:id/text", "hello"), review, "", true)

    println("ACTION TRUST V2: $checked/$checked PASS")
}
