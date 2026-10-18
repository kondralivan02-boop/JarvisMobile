package io.jarvis.mobile.localbrain

import io.jarvis.mobile.agent.runtime.cognitive.GoalReasoningCore as Core

/** Trusted read-only volume catalog. Other model hypotheses lack a native context adapter. */
object LocalBrainGoalAdapter {
    sealed interface Verdict {
        data class Rejected(val reason:String):Verdict
        data class Hypothesis(val proposal:Core.Proposal):Verdict {
            val authorityGranted=false
            val deviceEffectVerified=false
        }
    }
    fun inspect(p:LocalBrainContract.Proposal,world:Core.World,expectedEpoch:Long,currentEpoch:Long,
                nowMs:Long,ownerReady:Boolean=false,unlocked:Boolean=false,isActive:()->Boolean):Verdict {
        if(!isActive() || expectedEpoch<0 || expectedEpoch!=currentEpoch) return Verdict.Rejected("CANCELLED")
        if(!ownerReady || !unlocked) return Verdict.Rejected("NATIVE_REVIEW_REQUIRED")
        if(p.decision!=LocalBrainContract.Decision.CANDIDATE_ONLY) return Verdict.Rejected("NOT_CANDIDATE")
        val delta=when(p.capability) {
            LocalBrainContract.Capability.VOLUME_UP -> 1
            LocalBrainContract.Capability.VOLUME_DOWN -> -1
            else -> return Verdict.Rejected("NO_NATIVE_OBSERVATION_ADAPTER")
        }
        val fresh=world.observations.filter { it.source==Core.Source.DEVICE_ADAPTER && it.timestampMs in 0..nowMs && nowMs-it.timestampMs<=5000 }
        if(fresh.size!=world.observations.size || fresh.isEmpty()) return Verdict.Rejected("STALE_OR_UNTRUSTED")
        if(fresh.groupBy { it.fact.key }.any { (_,v)->v.map { it.fact.value }.distinct().size!=1 }) return Verdict.Rejected("CONTRADICTORY_WORLD")
        val indexKey="audio.media.volume.index";val maximumKey="audio.media.volume.max"
        val current=fresh.singleOrNull { it.fact.key==indexKey }?.fact?.value?.toIntOrNull()
        val maximum=fresh.singleOrNull { it.fact.key==maximumKey }?.fact?.value?.toIntOrNull()
        if(current==null || maximum==null || maximum<=0 || current !in 0..maximum) return Verdict.Rejected("MISSING_CONTEXT")
        val desired=Core.Fact(indexKey,(current+delta).coerceIn(0,maximum).toString())
        val capability=Core.Capability("audio.media.set_volume",setOf(Core.Fact(maximumKey,maximum.toString())),setOf(desired),setOf(indexKey))
        val result=Core.propose(Core.Goal(setOf(desired)),world,listOf(capability),nowMs,maxSteps=4)
        if(!isActive()) return Verdict.Rejected("CANCELLED")
        return Verdict.Hypothesis(result)
    }
}
