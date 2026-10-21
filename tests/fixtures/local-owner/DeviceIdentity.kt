package io.jarvis.mobile.security
class DeviceIdentity(context: android.content.Context) {
    companion object { var accesses = 0; var constructions = 0 }
    init { constructions++ }
    fun combinedFingerprint(): String { accesses++; return "a".repeat(64) }
    fun publicKeyFingerprint(): String { accesses++; return "b".repeat(64) }
}
