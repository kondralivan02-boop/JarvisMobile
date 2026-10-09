import io.jarvis.mobile.agent.Action
import io.jarvis.mobile.agent.ActionSafetyPolicy

fun main() {
    var passed = 0

    fun test(name: String, condition: () -> Boolean) {
        check(condition()) { "FAIL: $name" }
        passed += 1
        println("PASS: $name")
    }

    val shutterCases: List<Pair<String, Pair<Action, String>>> = listOf(
        "English shutter click" to (Action.ClickText("shutter") to ""),
        "Russian take photo" to (Action.ClickText("Сделать фото") to ""),
        "Russian take snapshot" to (Action.ClickText("Сделать снимок") to ""),
        "camera shutter view id" to (Action.ClickViewId("camera:id/shutter_button") to ""),
        "recognized shutter tap" to (Action.Tap(10f, 20f) to "Camera shutter"),
        "recognized capture tap" to (Action.Tap(10f, 20f) to "capture"),
        "Russian shutter label" to (Action.Tap(10f, 20f) to "затвор"),
        "Russian photo mode label" to (Action.Tap(10f, 20f) to "Съёмка"),
        "Russian alternate spelling" to (Action.Tap(10f, 20f) to "Съемка"),
        "unlabeled Russian photo button" to (Action.ClickText("Фото") to ""),
        "unlabeled English photo button" to (Action.ClickText("Photo") to ""),
        "Russian photo descriptor chain" to (Action.ClickText("Фото") to "Фото | android:id/action_button"),
        "Russian photo view id with label" to (Action.ClickViewId("app:id/button") to "Фото | camera control"),
        "English photo tap descriptor" to (Action.Tap(10f, 20f) to "Photo | camera:id/action_button"),
        "unidentified coordinate tap" to (Action.Tap(10f, 20f) to "")
    )

    for ((name, actionAndTarget) in shutterCases) {
        val (action, target) = actionAndTarget
        for (explicitPhotoRequest in listOf(false, true)) {
            test("$name (explicit photo request=$explicitPhotoRequest)") {
                !ActionSafetyPolicy.confirmationText(
                    action = action,
                    targetDescriptor = target,
                    cameraCaptureAuthorized = explicitPhotoRequest
                ).isNullOrBlank()
            }
        }
    }

    test("photo gallery compound label is not mistaken for a shutter") {
        ActionSafetyPolicy.confirmationText(Action.ClickText("Фотоальбом")) == null
    }
    test("photo library longer English label stays navigable") {
        ActionSafetyPolicy.confirmationText(Action.ClickText("Photography gallery")) == null
    }

    test("benign click does not require confirmation") {
        ActionSafetyPolicy.confirmationText(Action.ClickText("Открыть настройки")) == null
    }
    test("call still requires confirmation") {
        !ActionSafetyPolicy.confirmationText(Action.CallContact("Тест")).isNullOrBlank()
    }
    test("risky payment still requires confirmation") {
        !ActionSafetyPolicy.confirmationText(Action.ClickText("Оплатить")).isNullOrBlank()
    }
    test("recognized camera label classified as shutter") {
        ActionSafetyPolicy.isCameraCaptureAction(
            Action.Tap(10f, 20f), "Съёмка"
        )
    }

    println("CAMERA SAFETY JVM: $passed PASS")
}
