package io.jarvis.research.provider

/** Research-only model selection. A selection is not Android execution authority. */
enum class ProviderLocation { LOCAL, REMOTE }

data class ProviderDescriptor(
    val id: String,
    val location: ProviderLocation,
    val isReady: Boolean
) {
    init {
        require(Regex("[a-z][a-z0-9_.-]{0,63}").matches(id)) { "INVALID_PROVIDER_ID" }
    }
}

/** The caller must obtain explicit remote consent independently; CELL cannot grant it. */
data class ProviderSelection(
    val requestedId: String? = null,
    val remoteConsentFromCurrentUser: Boolean = false,
    val localOnly: Boolean = true,
    val networkAvailable: Boolean = false
)

sealed interface ProviderChoice {
    /** A reasoning backend only. Never grants permission to run an Android action. */
    data class Selected(val providerId: String, val location: ProviderLocation) : ProviderChoice
    data class Unavailable(val cause: Cause) : ProviderChoice
    enum class Cause {
        INVALID_CATALOG, CHOICE_REQUIRED, PROVIDER_NOT_FOUND,
        PROVIDER_NOT_READY, LOCAL_ONLY, CONSENT_REQUIRED, NETWORK_UNAVAILABLE
    }
}

object ProviderRoutingPolicy {
    fun choose(
        catalog: List<ProviderDescriptor>,
        selection: ProviderSelection
    ): ProviderChoice {
        // Duplicated names make provider identity ambiguous. Fail closed.
        if (catalog.map { it.id }.distinct().size != catalog.size) {
            return ProviderChoice.Unavailable(ProviderChoice.Cause.INVALID_CATALOG)
        }
        val provider = if (selection.requestedId == null) {
            val local = catalog.filter { it.location == ProviderLocation.LOCAL && it.isReady }
            if (local.size != 1) {
                return ProviderChoice.Unavailable(ProviderChoice.Cause.CHOICE_REQUIRED)
            }
            local.single()
        } else {
            catalog.find { it.id == selection.requestedId }
                ?: return ProviderChoice.Unavailable(ProviderChoice.Cause.PROVIDER_NOT_FOUND)
        }
        if (!provider.isReady) {
            return ProviderChoice.Unavailable(ProviderChoice.Cause.PROVIDER_NOT_READY)
        }
        if (provider.location == ProviderLocation.REMOTE) {
            if (selection.localOnly) return ProviderChoice.Unavailable(ProviderChoice.Cause.LOCAL_ONLY)
            if (!selection.remoteConsentFromCurrentUser) {
                return ProviderChoice.Unavailable(ProviderChoice.Cause.CONSENT_REQUIRED)
            }
            if (!selection.networkAvailable) {
                return ProviderChoice.Unavailable(ProviderChoice.Cause.NETWORK_UNAVAILABLE)
            }
        }
        return ProviderChoice.Selected(provider.id, provider.location)
    }
}

/** No runtime call sites. Stable JarvisLab still uses its original OpenAI path. */
object JarvisAiProviderBoundary {
    const val LIVE_WIRING_ENABLED = false

    /** Never evaluate model factories or selection while integration is disabled. */
    @Suppress("UNUSED_PARAMETER")
    fun runtimeEntry(catalogFactory: () -> List<ProviderDescriptor>): RuntimeVerdict =
        RuntimeVerdict.Disabled

    sealed interface RuntimeVerdict {
        data object Disabled : RuntimeVerdict
    }
}
