package io.jarvis.mobile.agent

fun main() {
    var passed = 0
    fun test(label: String, ok: Boolean) {
        check(ok) { "FAIL: $label" }
        passed++
    }
    ConfirmationTicketGate.resetForTest()
    val action = Action.ClickViewId("android:id/button1")
    val first = "android:id/button1 | Удалить аккаунт " + "А".repeat(240) + " (документ 1)"
    val changed = "android:id/button1 | Удалить аккаунт " + "А".repeat(240) + " (документ 2)"
    val prompt = requireNotNull(ActionSafetyPolicy.confirmationText(action, first))
    val digest = ActionSafetyPolicy.targetDigest(first)
    val ticket = requireNotNull(ConfirmationTicketGate.issue(action, AgentCommandCancellation.snapshot(), prompt, digest))
    test("truncated warning collision reproduced", prompt == ActionSafetyPolicy.confirmationText(action, changed))
    test("full target SHA-256 differs", digest != ActionSafetyPolicy.targetDigest(changed))
    test("warning bound to ticket", ticket.approvedConfirmationText == prompt)
    test("complete target digest bound to ticket", ticket.approvedTargetDigest == digest)
    test("single-use ticket accepted", ConfirmationTicketGate.consume(ticket, action))
    test("consumed ticket not reusable", !ConfirmationTicketGate.consume(ticket, action))
    test("original target passes digest gate", ActionSafetyPolicy.approvedTargetMatches(action, first, prompt, digest))
    test("modified tail fails digest gate", !ActionSafetyPolicy.approvedTargetMatches(action, changed, prompt, digest))
    test("missing digest fails closed", !ActionSafetyPolicy.approvedTargetMatches(action, first, prompt, null))
    test("wrong digest fails closed", !ActionSafetyPolicy.approvedTargetMatches(action, first, prompt, "0".repeat(64)))
    test("unapproved deletion blocked", !ActionSafetyPolicy.canDispatch(action, "Удалить аккаунт"))
    test("approved deletion allowed", ActionSafetyPolicy.canDispatch(action, first, approvedConfirmationText=prompt))
    test("different payment blocked", !ActionSafetyPolicy.canDispatch(action, "Оплатить счёт", approvedConfirmationText=prompt))

    val click = Action.ClickText("Продолжить")
    test("harmless click allowed", ActionSafetyPolicy.canDispatch(click, "Продолжить | Настройки"))
    test("new destructive parent blocked", !ActionSafetyPolicy.canDispatchObservedClick(click,
        "Продолжить | Настройки", "Продолжить | Настройки | Удалить аккаунт"))
    test("new shutter parent blocked", !ActionSafetyPolicy.canDispatchObservedClick(click,
        "Продолжить | Настройки", "Продолжить | Настройки | Фото"))
    val clickPrompt = requireNotNull(ActionSafetyPolicy.confirmationText(click, "Продолжить | Удалить"))
    test("same destructive parent accepted after approval", ActionSafetyPolicy.canDispatchObservedClick(
        click, "Продолжить | Удалить", "Удалить | Продолжить | Удалить", approvedConfirmationText=clickPrompt))
    test("different destructive ancestor requires reapproval", !ActionSafetyPolicy.canDispatchObservedClick(
        click, "Продолжить | Удалить", "Продолжить | Удалить | Удалить аккаунт", approvedConfirmationText=clickPrompt))

    val photo = Action.ClickText("Фото")
    val cameraTicket = requireNotNull(ConfirmationTicketGate.issue(photo,
        AgentCommandCancellation.snapshot(), "Подтвердить съёмку фотографии", ActionSafetyPolicy.targetDigest("Фото | camera:id/shutter")))
    test("photo ticket carries camera privilege", cameraTicket.cameraCaptureAuthorized)
    test("camera consent cannot approve deletion", !ActionSafetyPolicy.canDispatch(action,
        "Удалить аккаунт", cameraCaptureConfirmed=cameraTicket.cameraCaptureAuthorized,
        approvedConfirmationText=cameraTicket.approvedConfirmationText))
    test("camera binding disallows changed shutter", !ActionSafetyPolicy.approvedTargetMatches(photo,
        "Фото | camera:id/other", cameraTicket.approvedConfirmationText, cameraTicket.approvedTargetDigest))
    test("camera binding allows expected shutter", ActionSafetyPolicy.approvedTargetMatches(photo,
        "Фото | camera:id/shutter", cameraTicket.approvedConfirmationText, cameraTicket.approvedTargetDigest))
    val tap = Action.Tap(4f, 5f)
    test("unknown coordinate requires consent", !ActionSafetyPolicy.canDispatch(tap, ""))
    test("coordinate newly dangerous text denied", !ActionSafetyPolicy.canDispatchObservedTap(tap, "Оплатить"))
    test("call requires own consent", !ActionSafetyPolicy.canDispatch(Action.CallNumber("+123"), ""))
    test("call with own consent allowed", ActionSafetyPolicy.canDispatch(Action.CallNumber("+123"), "",
        approvedConfirmationText=ActionSafetyPolicy.confirmationText(Action.CallNumber("+123"))))
    test("no consent needed for local flashlight", ActionSafetyPolicy.canDispatch(Action.SetFlashlight(true), ""))
    println("TARGET BINDING REGRESSION: $passed/$passed PASS")
}
