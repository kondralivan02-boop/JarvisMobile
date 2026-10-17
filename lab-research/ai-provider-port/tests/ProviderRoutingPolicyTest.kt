package io.jarvis.research.provider

fun main() {
    var checks = 0
    fun verify(value: Boolean, reason: String) { check(value) { reason }; checks++ }
    fun unavailable(actual: ProviderChoice, expected: ProviderChoice.Cause) =
        verify(actual == ProviderChoice.Unavailable(expected), "Expected $expected; got $actual")

    val local = ProviderDescriptor("jarvis.local", ProviderLocation.LOCAL, isReady = true)
    val remote = ProviderDescriptor("other.remote", ProviderLocation.REMOTE, isReady = true)
    val notReady = ProviderDescriptor("offline.broken", ProviderLocation.LOCAL, isReady = false)

    verify(!JarvisAiProviderBoundary.LIVE_WIRING_ENABLED, "runtime must default OFF")
    var factoryCalls = 0
    verify(JarvisAiProviderBoundary.runtimeEntry {
        factoryCalls++
        error("disabled boundary must not evaluate provider factory")
    } == JarvisAiProviderBoundary.RuntimeVerdict.Disabled, "disabled runtime verdict")
    verify(factoryCalls == 0, "disabled path invoked factory")

    val policy = ProviderRoutingPolicy
    verify(policy.choose(listOf(local, remote), ProviderSelection()) ==
        ProviderChoice.Selected("jarvis.local", ProviderLocation.LOCAL), "default selects only local")
    unavailable(policy.choose(listOf(remote), ProviderSelection()), ProviderChoice.Cause.CHOICE_REQUIRED)
    unavailable(policy.choose(listOf(local, local), ProviderSelection()), ProviderChoice.Cause.INVALID_CATALOG)
    unavailable(policy.choose(listOf(local, remote), ProviderSelection(requestedId = "unknown")),
        ProviderChoice.Cause.PROVIDER_NOT_FOUND)
    unavailable(policy.choose(listOf(notReady), ProviderSelection(requestedId = notReady.id)),
        ProviderChoice.Cause.PROVIDER_NOT_READY)
    unavailable(policy.choose(listOf(local, notReady), ProviderSelection(requestedId = remote.id)),
        ProviderChoice.Cause.PROVIDER_NOT_FOUND)
    unavailable(policy.choose(listOf(local, remote), ProviderSelection(requestedId = remote.id)),
        ProviderChoice.Cause.LOCAL_ONLY)
    unavailable(policy.choose(listOf(local, remote), ProviderSelection(requestedId = remote.id, localOnly = false)),
        ProviderChoice.Cause.CONSENT_REQUIRED)
    unavailable(policy.choose(listOf(local, remote), ProviderSelection(requestedId = remote.id,
        localOnly = false, remoteConsentFromCurrentUser = true)), ProviderChoice.Cause.NETWORK_UNAVAILABLE)
    verify(policy.choose(listOf(local, remote), ProviderSelection(requestedId = remote.id,
        localOnly = false, remoteConsentFromCurrentUser = true, networkAvailable = true)) ==
        ProviderChoice.Selected(remote.id, ProviderLocation.REMOTE), "remote requires explicit selection and consent")
    verify(policy.choose(listOf(local), ProviderSelection(requestedId = local.id, networkAvailable = false)) ==
        ProviderChoice.Selected(local.id, ProviderLocation.LOCAL), "local must not require network")
    unavailable(policy.choose(listOf(local, ProviderDescriptor("second.local", ProviderLocation.LOCAL, true)),
        ProviderSelection()), ProviderChoice.Cause.CHOICE_REQUIRED)
    verify(runCatching { ProviderDescriptor("Bad ID", ProviderLocation.LOCAL, true) }.isFailure,
        "malformed provider ID accepted")
    println("AI PROVIDER ROUTING HOST: PASS; checks=$checks")
}
