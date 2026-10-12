package io.jarvis.mobile.cellresearch.android

import android.content.Context
import android.content.SharedPreferences
import io.jarvis.mobile.agent.Action
import io.jarvis.mobile.agent.runtime.TaskEvidenceLedger
import java.io.File
import java.nio.file.Files

/** Android API stubs: validates fail-off wiring only, NEVER real KeyStore behavior. */
object LabExperienceRuntimeStubJvmTest {
    private var passed=0
    class FakeContext(
        override val packageName: String,
        private val isOn: Boolean,
        private val failPrefs: Boolean=false,
        override val filesDir: File,
    ): Context() {
        var prefsReads=0
        override fun getSharedPreferences(name: String, mode: Int): SharedPreferences {
            prefsReads++
            if(failPrefs) throw IllegalStateException("test prefs unavailable")
            check(name=="cell_lab_experiment")
            return object: SharedPreferences {
                override fun getBoolean(name: String, defaultValue: Boolean): Boolean {
                    check(name=="cell_history_enabled" && !defaultValue)
                    return isOn
                }
            }
        }
    }
    private fun test(name:String, body:()->Unit) {
        TaskEvidenceLedger.resetForTest()
        body();passed++;println("PASS: $name")
    }
    @JvmStatic fun main(args:Array<String>) {
        val temp=Files.createTempDirectory("cell53-stub-")
        try {
            test("Lab flag OFF: no KeyStore or experience file; original receipt still counted") {
                val ctx=FakeContext("io.jarvis.mobile.lab",false,filesDir=temp.toFile())
                LabExperienceRuntime.open(ctx).use { session ->
                    check(!session.storageReady)
                    TaskEvidenceLedger.begin(41)
                    TaskEvidenceLedger.route(41,TaskEvidenceLedger.Route.LOCAL)
                    session.receipts.recordLocal(41,Action.SetFlashlight(true),Result.success("Flashlight on confirmed"))
                    check(TaskEvidenceLedger.get(41)?.actionReceipts?.total==1)
                }
                check(!Files.exists(temp.resolve("cell_research")))
                check(ctx.prefsReads==1)
            }
            test("Non-Lab package: no preferences, no file, original ledger result") {
                val ctx=FakeContext("io.jarvis.mobile",true,failPrefs=true,filesDir=temp.toFile())
                LabExperienceRuntime.open(ctx).use { session ->
                    check(!session.storageReady)
                    TaskEvidenceLedger.begin(42)
                    TaskEvidenceLedger.route(42,TaskEvidenceLedger.Route.CLOUD)
                    session.receipts.recordCloudAction(42,Action.SetFlashlight(true),Result.success("Flashlight on confirmed"))
                    check(TaskEvidenceLedger.get(42)?.actionReceipts?.total==1)
                }
                check(ctx.prefsReads==0)
                check(!Files.exists(temp.resolve("cell_research")))
            }
            test("Preference failure: no storage, native evidence survives") {
                val ctx=FakeContext("io.jarvis.mobile.lab",true,failPrefs=true,filesDir=temp.toFile())
                LabExperienceRuntime.open(ctx).use { session ->
                    check(!session.storageReady)
                    TaskEvidenceLedger.begin(43)
                    TaskEvidenceLedger.route(43,TaskEvidenceLedger.Route.LOCAL)
                    session.receipts.recordLocal(43,Action.SetFlashlight(true),Result.success("Flashlight on confirmed"))
                    check(TaskEvidenceLedger.get(43)?.actionReceipts?.total==1)
                }
                check(!Files.exists(temp.resolve("cell_research")))
            }
            test("Lab enabled but mock machine lacks AndroidKeyStore: falls back safely") {
                val ctx=FakeContext("io.jarvis.mobile.lab",true,filesDir=temp.toFile())
                LabExperienceRuntime.open(ctx).use { session ->
                    check(!session.storageReady)
                    TaskEvidenceLedger.begin(44)
                    TaskEvidenceLedger.route(44,TaskEvidenceLedger.Route.LOCAL)
                    session.receipts.recordLocal(44,Action.SetFlashlight(true),Result.success("Flashlight on confirmed"))
                    check(TaskEvidenceLedger.get(44)?.actionReceipts?.total==1)
                }
                check(!Files.exists(temp.resolve("cell_research")))
            }
        } finally {
            Files.walk(temp).sorted(java.util.Comparator.reverseOrder()).forEach{Files.deleteIfExists(it)}
        }
        println("CELL-05.3 Android STUB tests: $passed PASS (no Android hardware)")
    }
}
