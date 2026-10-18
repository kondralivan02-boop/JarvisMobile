package io.jarvis.mobile.localbrain

import android.app.KeyguardManager
import android.content.Context
import android.media.AudioManager
import android.os.Looper
import android.os.SystemClock
import android.widget.LinearLayout
import android.widget.Switch
import android.widget.TextView
import io.jarvis.mobile.BuildConfig
import io.jarvis.mobile.agent.AgentCommandCancellation
import io.jarvis.mobile.agent.AndroidOperationAuthority
import io.jarvis.mobile.agent.runtime.LocalBrainShadowObserver
import io.jarvis.mobile.agent.runtime.TaskContext
import io.jarvis.mobile.agent.runtime.ShadowTaskQueue
import io.jarvis.mobile.agent.runtime.cognitive.CognitiveAndroidVolumeObservation
import io.jarvis.mobile.agent.runtime.cognitive.CognitiveAndroidTorchObservation
import io.jarvis.mobile.agent.runtime.cognitive.GoalReasoningCore as Core
import java.security.MessageDigest
import java.util.concurrent.ArrayBlockingQueue
import java.util.concurrent.ThreadPoolExecutor
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicLong

/** Explicit session opt-in, diagnostics ONLY. No ActionEngine/Android mutation/cloud. */
object LocalBrainFeature {
    private const val MODEL_SHA="ff7cd0f3b4db55fdc55593988f3240d06e6696ae91a20563dfe755b07ca1518c"
    @Volatile private var enabled=false // never persisted; process restart is OFF
    private val generation=AtomicLong()
    private val captureSequence=AtomicLong()
    private val attempts=AtomicLong();private val candidates=AtomicLong();private val failures=AtomicLong();private val inspected=AtomicLong()
    private val pool=ThreadPoolExecutor(0,1,10,TimeUnit.SECONDS,ArrayBlockingQueue(1),
        { r -> Thread(r,"Jarvis-LB-shadow").apply { isDaemon=true } },ThreadPoolExecutor.AbortPolicy())

    fun attach(context:Context,panel:LinearLayout) {
        if(!BuildConfig.APPLICATION_ID.endsWith(".lab") || !BuildConfig.LOCAL_BRAIN_SHADOW_ENABLED) return
        val app=context.applicationContext
        panel.addView(TextView(context).apply { text="Локальная модель: эксперимент, только гипотезы; команды не исполняет." })
        panel.addView(Switch(context).apply {
            text="Локальная модель — shadow (сброс OFF после перезапуска)"
            isChecked=enabled
            setOnCheckedChangeListener { _,on ->
                enabled=on;generation.incrementAndGet();pool.queue.clear()
                if(!on) LocalBrainShadowObserver.install(null)
                else LocalBrainShadowObserver.install { text,task,active -> enqueue(app,text,task,active) }
            }
        })
        panel.addView(android.widget.Button(context).apply {
            text="Отчёт локальной модели"
            setOnClickListener {
                android.app.AlertDialog.Builder(context).setTitle("LB shadow: не доказательство исполнения")
                    .setMessage("Включено: $enabled\nПроверок: ${attempts.get()}\nКандидатов: ${candidates.get()}\nNative preview: ${inspected.get()}\nОшибок/отказов: ${failures.get()}\nAndroid-действия из модели: 0")
                    .setPositiveButton("Закрыть",null).show()
            }
        })
    }
    private fun enqueue(context:Context,text:String,task:TaskContext.Task,active:()->Boolean) {
        val epoch=task.cancellationEpoch
        val ownGeneration=generation.get()
        fun valid()=enabled && ownGeneration==generation.get() && active() &&
            AgentCommandCancellation.isActive(epoch) && TaskContext.isFresh(task)
        if(!valid()) { TaskContext.cancel(task); return }
        // Reject overflow explicitly. The newest shadow task must not remain QUEUED
        // when a saturated one-slot worker silently discards its Runnable.
        ShadowTaskQueue.submit(pool,task) {
            var bytes:ByteArray?=null
            try {
                if(!valid()) return@submit
                // Loading, JNI-free inference and release all happen on this worker.
                check(Looper.myLooper()!=Looper.getMainLooper())
                val lock=context.getSystemService(KeyguardManager::class.java) ?: return@submit
                if(lock.isDeviceLocked || lock.isKeyguardLocked) return@submit
                AndroidOperationAuthority.requireOwner(context)
                if(!valid()) return@submit
                attempts.incrementAndGet()
                bytes=context.assets.open("local_brain/model-int8.bin").use { input ->
                    val bounded=ByteArray(LocalBrainModel.MAX_FILE_BYTES+1)
                    var used=0
                    while(used<bounded.size) {
                        val n=input.read(bounded,used,bounded.size-used)
                        if(n<0) break
                        check(n>0) { "MODEL_READ_STALLED" };used+=n
                    }
                    require(used<=LocalBrainModel.MAX_FILE_BYTES)
                    bounded.copyOf(used).also { bounded.fill(0) }
                }
                val hash=MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it.toInt() and 255) }
                check(hash==MODEL_SHA) { "MODEL_INTEGRITY" }
                val result=LocalBrainModel.load(bytes).use { it.infer(text) }
                if(!valid()) return@submit
                if(result.decision==LocalBrainContract.Decision.CANDIDATE_ONLY) candidates.incrementAndGet()
                val wantsVolume=result.capability in setOf(
                    LocalBrainContract.Capability.VOLUME_UP, LocalBrainContract.Capability.VOLUME_DOWN)
                val wantsTorch=result.capability in setOf(
                    LocalBrainContract.Capability.FLASHLIGHT_ON, LocalBrainContract.Capability.FLASHLIGHT_OFF)
                if((wantsVolume || wantsTorch) && valid()) {
                    // taskId stays the shadow identity. captureSequence below is only
                    // the Android observation number and must not be reused as either.
                    val inspecting=TaskContext.advance(task,TaskContext.Stage.INSPECTING) ?: return@submit
                    if(wantsVolume) {
                        val audio=context.getSystemService(AudioManager::class.java) ?: return@submit
                        val index=audio.getStreamVolume(AudioManager.STREAM_MUSIC)
                        val max=audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
                        if(max<=0 || index !in 0..max || !valid()) return@submit
                        val now=SystemClock.elapsedRealtime()
                        val world=Core.World(captureSequence.incrementAndGet(),listOf(
                            Core.Observation(Core.Fact("audio.media.volume.index",index.toString()),now,Core.Source.DEVICE_ADAPTER),
                            Core.Observation(Core.Fact("audio.media.volume.max",max.toString()),now,Core.Source.DEVICE_ADAPTER)))
                        val symbolic=LocalBrainGoalAdapter.inspect(result,world,epoch,AgentCommandCancellation.snapshot(),now,
                            ownerReady=true,unlocked=!lock.isDeviceLocked && !lock.isKeyguardLocked,isActive=::valid)
                        if(symbolic is LocalBrainGoalAdapter.Verdict.Hypothesis && symbolic.proposal is Core.Proposal.Plan && valid()) {
                            val target=symbolic.proposal.steps.first().expectedEffects.single().value.toInt()
                            val percent=kotlin.math.ceil(target*100.0/max).toInt().coerceIn(0,100)
                            // Reuse native owner/epoch/context checks; NEVER execute the returned Action.
                            val preview=CognitiveAndroidVolumeObservation.inspectReadOnly(context,inspecting.taskId,epoch,percent)
                            if(preview.isSuccess && valid() &&
                                TaskContext.publish(inspecting,AgentCommandCancellation.snapshot())!=null) inspected.incrementAndGet()
                        }
                    } else {
                        // The Android system reports the actual torch state via a short-lived
                        // CameraManager callback. Never write torch state from model output.
                        val requested = result.capability == LocalBrainContract.Capability.FLASHLIGHT_ON
                        val preview = CognitiveAndroidTorchObservation.inspectReadOnly(
                            context, inspecting.taskId, epoch, requested
                        )
                        if(preview.isSuccess && valid() &&
                            TaskContext.publish(inspecting,AgentCommandCancellation.snapshot())!=null) inspected.incrementAndGet()
                    }
                }
            } catch (_:Exception) { if(valid()) failures.incrementAndGet() }
            finally {
                bytes?.fill(0)
                if(AgentCommandCancellation.isActive(epoch)) TaskContext.close(task) else TaskContext.cancel(task)
            }
        }
    }
}
