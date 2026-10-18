import io.jarvis.mobile.localbrain.LocalBrainContract as Contract
import io.jarvis.mobile.localbrain.LocalBrainGoalAdapter as Adapter
import io.jarvis.mobile.agent.runtime.LocalBrainShadowObserver as Observer
import io.jarvis.mobile.agent.runtime.cognitive.GoalReasoningCore as Core

fun main() {
    var checks=0
    fun expect(ok:Boolean) { check(ok);checks++ }
    // These typed world fixtures are SYNTHETIC host inputs, not device observations.
    val now=10000L
    fun world(time:Long=now,source:Core.Source=Core.Source.DEVICE_ADAPTER)=Core.World(5,listOf(
        Core.Observation(Core.Fact("audio.media.volume.index","4"),time,source),
        Core.Observation(Core.Fact("audio.media.volume.max","10"),time,source)))
    val candidate=Contract.Proposal(Contract.SpeechAct.COMMAND,Contract.Capability.VOLUME_UP,Contract.Decision.CANDIDATE_ONLY)
    fun inspect(w:Core.World=world(),current:Long=5,owner:Boolean=true,unlocked:Boolean=true,active:()->Boolean={true}) =
        Adapter.inspect(candidate,w,5,current,now,owner,unlocked,active)
    val result=inspect() as Adapter.Verdict.Hypothesis
    val plan=result.proposal as Core.Proposal.Plan
    expect(plan.steps.size==1 && plan.steps.first().capabilityId=="audio.media.set_volume")
    expect(plan.steps.first().expectedEffects.single().value=="5")
    expect(plan.steps.size<=4 && !result.authorityGranted && !result.deviceEffectVerified)
    expect(inspect(current=6) is Adapter.Verdict.Rejected)
    expect(inspect(owner=false) is Adapter.Verdict.Rejected)
    expect(inspect(unlocked=false) is Adapter.Verdict.Rejected)
    expect(inspect(active={false}) is Adapter.Verdict.Rejected)
    expect(inspect(w=world(1)) is Adapter.Verdict.Rejected)
    expect(inspect(w=world(now+1)) is Adapter.Verdict.Rejected)
    expect(inspect(w=world(source=Core.Source.MEMORY_OR_MODEL)) is Adapter.Verdict.Rejected)
    expect(inspect(w=Core.World(5,emptyList())) is Adapter.Verdict.Rejected)
    var activeChecks=0
    expect(inspect(active={ ++activeChecks==1 }) is Adapter.Verdict.Rejected)
    val unsupported=candidate.copy(capability=Contract.Capability.FLASHLIGHT_ON)
    expect(Adapter.inspect(unsupported,world(),5,5,now,true,true,{true}) is Adapter.Verdict.Rejected)
    // OFF does not read input activity, load any model, enqueue or affect a route.
    var read=0;var calls=0
    Observer.install(null);Observer.observe("включи свет",5) {read++;true}
    expect(read==0 && calls==0)
    Observer.install { _,_,_ ->calls++ }
    Observer.observe("",5) {true};Observer.observe("а".repeat(129),5) {true}
    expect(calls==0)
    Observer.observe("фонарь",5) {false};expect(calls==0)
    Observer.observe("фонарь",5) {true};expect(calls==1)
    var oldActive:(()->Boolean)?=null
    Observer.install { _,_,valid ->oldActive=valid }
    Observer.observe("первый",5) {true}
    val first=oldActive!!;expect(first())
    Observer.observe("второй",5) {true};expect(!first())
    val second=oldActive!!;Observer.install(null);expect(!second())
    Observer.install { _,_,_ ->error("optional backend failed") }
    expect(runCatching { Observer.observe("фонарь",5) {true} }.isSuccess)
    expect(runCatching { Observer.observe("фонарь",5) {error("cancel callback failed")} }.isSuccess)
    Observer.install(null)
    expect(Contract.Decision.entries.none { it.name in setOf("AUTHORIZED","EXECUTED","SUCCESS") })
    println("LOCAL BRAIN BOUNDARY: $checks/$checks PASS; synthetic worlds only, no Android dispatch")
}
