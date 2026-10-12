import io.jarvis.mobile.agent.Action
import io.jarvis.mobile.agent.ActionSafetyPolicy

fun main() {
    val tap = Action.Tap(10f, 20f)
    var passed = 0
    fun expect(name: String, allowed: Boolean, expected: Boolean) {
        check(allowed == expected) { "$name expected=$expected actual=$allowed" }
        passed++
    }
    expect("normal known target", ActionSafetyPolicy.canDispatchObservedTap(tap, "Настройки"), true)
    expect("new shutter without approval", ActionSafetyPolicy.canDispatchObservedTap(tap, "Фото"), false)
    expect("shutter-specific approval", ActionSafetyPolicy.canDispatchObservedTap(tap, "Фото", true), true)
    expect("empty live target", ActionSafetyPolicy.canDispatchObservedTap(tap, ""), false)
    expect("blank live target", ActionSafetyPolicy.canDispatchObservedTap(tap, "  "), false)
    expect("empty target even after shutter approval", ActionSafetyPolicy.canDispatchObservedTap(tap, "", true), false)
    expect("unlabeled button with accessibility identifier", ActionSafetyPolicy.canDispatchObservedTap(tap, "app:id/settings"), true)
    // Generic high-risk UI action must never be dispatched without an approval
    // for exactly the current live risk prompt.
    val deleteTap = Action.Tap(30f, 40f)
    val deletePrompt = ActionSafetyPolicy.confirmationText(deleteTap, "Удалить файл")
    check(deletePrompt != null)
    expect("delete denied without approval", ActionSafetyPolicy.canDispatchObservedTap(deleteTap, "Удалить файл"), false)
    expect("matching delete approval", ActionSafetyPolicy.canDispatchObservedTap(deleteTap, "Удалить файл", approvedConfirmationText = deletePrompt), true)
    expect("changed account-delete target", ActionSafetyPolicy.canDispatchObservedTap(deleteTap, "Удалить аккаунт", approvedConfirmationText = deletePrompt), false)
    expect("changed payment target", ActionSafetyPolicy.canDispatchObservedTap(deleteTap, "Оплатить заказ", approvedConfirmationText = deletePrompt), false)
    expect("wrong approval", ActionSafetyPolicy.canDispatchObservedTap(deleteTap, "Удалить файл", approvedConfirmationText = "Подтвердить фото"), false)
    val id = Action.ClickViewId("android:id/button1")
    val idPrompt = ActionSafetyPolicy.confirmationText(id, "Удалить файл")
    check(idPrompt != null)
    expect("view id deletes blocked", ActionSafetyPolicy.canDispatch(id, "Удалить файл"), false)
    expect("view id exact confirmation works", ActionSafetyPolicy.canDispatch(id, "Удалить файл", approvedConfirmationText = idPrompt), true)
    expect("view id live target changed", ActionSafetyPolicy.canDispatch(id, "Удалить аккаунт", approvedConfirmationText = idPrompt), false)
    val click = Action.ClickText("OK")
    expect("generic ok safe", ActionSafetyPolicy.canDispatch(click, "Подтверждение"), true)
    expect("new risky click label blocked", ActionSafetyPolicy.canDispatch(click, "Оплатить"), false)
    expect("photo permission cannot approve delete", ActionSafetyPolicy.canDispatch(deleteTap, "Удалить файл", cameraCaptureConfirmed = true), false)
    expect("delete permission cannot approve shutter", ActionSafetyPolicy.canDispatchObservedTap(deleteTap, "Фото", cameraCaptureConfirmed = true, approvedConfirmationText = deletePrompt), false)
    expect("unknown target denied with risk approval", ActionSafetyPolicy.canDispatchObservedTap(deleteTap, "", approvedConfirmationText = deletePrompt), false)
    println("CAMERA OBSERVED TAP: $passed/$passed PASS")
}
