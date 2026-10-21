package io.jarvis.mobile.lab.speech

/**
 * Pure offline-Russian voice admission. Android TTS compares languages with ISO 639-2/T
 * (`rus`), while [java.util.Locale.getLanguage] is ISO 639-1 (`ru`) only for a proper Locale.
 * [android.speech.tts.TextToSpeech.getLanguage] documents that its language field is the
 * 3-letter code. Engines that put that same locale on [android.speech.tts.Voice] fail a
 * literal `language == "ru"` check even when `setLanguage(ru-RU)` already succeeded.
 *
 * Network-required and not-installed voices stay rejected. `notInstalled` is rejected
 * because Android may synthesize with a different voice until the download finishes.
 * `networkTts` without `embeddedTts` is network synthesis even if the boolean flag is false.
 * These feature strings are the Android 14 framework constants
 * `TextToSpeech.Engine.KEY_FEATURE_NOT_INSTALLED`, `KEY_FEATURE_NETWORK_SYNTHESIS`,
 * and `KEY_FEATURE_EMBEDDED_SYNTHESIS`.
 */
internal data class VoiceSnapshot(
    val name: String,
    val language: String,
    val country: String,
    val languageTag: String,
    val iso3Language: String?,
    val networkRequired: Boolean,
    val features: Set<String>,
    val quality: Int,
    val latency: Int,
)

internal data class VoiceAudit(
    val listed: Int?,
    val russian: Int,
    val network: Int,
    val notInstalled: Int,
    val notRussian: Int,
    val accepted: Int,
)

internal data class OfflineVoiceChoice(
    val voiceName: String?,
    val audit: VoiceAudit,
)

internal enum class RussianVoiceBlock {
    NOT_RUSSIAN,
    NOT_INSTALLED,
    NETWORK_REQUIRED,
}

private const val FEATURE_NOT_INSTALLED = "notinstalled"
private const val FEATURE_NETWORK = "networktts"
private const val FEATURE_EMBEDDED = "embeddedtts"

internal fun isRussianVoiceLocale(
    language: String,
    country: String,
    languageTag: String,
    iso3Language: String?,
): Boolean {
    val lang = language.trim().lowercase()
    if (lang == "ru" || lang == "rus") return true
    if (lang.startsWith("ru_") || lang.startsWith("ru-")) return true
    if (iso3Language?.trim()?.equals("rus", ignoreCase = true) == true) return true
    val tag = languageTag.trim().lowercase()
    val primary = tag.substringBefore('-').substringBefore('_')
    if (primary == "ru" || primary == "rus") return true
    val countryCode = country.trim().lowercase()
    if ((countryCode == "ru" || countryCode == "rus") && (lang.isEmpty() || lang == "und")) {
        return tag.startsWith("ru") || iso3Language?.equals("rus", ignoreCase = true) == true
    }
    return false
}

internal fun russianVoiceBlock(voice: VoiceSnapshot): RussianVoiceBlock? {
    if (!isRussianVoiceLocale(voice.language, voice.country, voice.languageTag, voice.iso3Language)) {
        return RussianVoiceBlock.NOT_RUSSIAN
    }
    val features = voice.features.map { it.trim().lowercase() }.toSet()
    if (FEATURE_NOT_INSTALLED in features) return RussianVoiceBlock.NOT_INSTALLED
    if (voice.networkRequired) return RussianVoiceBlock.NETWORK_REQUIRED
    if (FEATURE_NETWORK in features && FEATURE_EMBEDDED !in features) return RussianVoiceBlock.NETWORK_REQUIRED
    return null
}

internal fun selectOfflineRussianVoice(current: VoiceSnapshot?, listed: List<VoiceSnapshot>?): OfflineVoiceChoice {
    val samples = ArrayList<VoiceSnapshot>()
    val seen = HashSet<String>()
    listed?.forEach { voice ->
        if (seen.add(voice.name)) samples += voice
    }
    if (current != null && current.name !in seen) samples += current
    var russian = 0
    var network = 0
    var notInstalled = 0
    var notRussian = 0
    var accepted = 0
    for (voice in samples) {
        when (russianVoiceBlock(voice)) {
            null -> {
                russian++
                accepted++
            }
            RussianVoiceBlock.NOT_RUSSIAN -> notRussian++
            RussianVoiceBlock.NOT_INSTALLED -> {
                russian++
                notInstalled++
            }
            RussianVoiceBlock.NETWORK_REQUIRED -> {
                russian++
                network++
            }
        }
    }
    val audit = VoiceAudit(listed?.size, russian, network, notInstalled, notRussian, accepted)
    val currentAccepted = current?.takeIf { russianVoiceBlock(it) == null }
    if (currentAccepted != null) return OfflineVoiceChoice(currentAccepted.name, audit)
    val best = samples.filter { russianVoiceBlock(it) == null }.minWithOrNull(
        compareByDescending<VoiceSnapshot> { it.quality }.thenBy { it.latency }.thenBy { it.name }
    )
    return OfflineVoiceChoice(best?.name, audit)
}

internal fun orderedEnginePackages(defaultEngine: String?, installed: List<String>): List<String> {
    val available = installed.map { it.trim() }.filter { it.isNotEmpty() }.toSet()
    val ordered = LinkedHashSet<String>()
    val preferred = defaultEngine?.trim().orEmpty()
    if (preferred.isNotEmpty()) ordered += preferred
    listOf("com.samsung.SMT", "com.google.android.tts").forEach { if (it in available) ordered += it }
    available.sorted().forEach { ordered += it }
    return ordered.toList()
}

internal fun engineAuditLabel(packageName: String?): String = when (packageName?.trim()) {
    null, "" -> "default"
    "com.samsung.SMT" -> "samsung"
    "com.google.android.tts" -> "google"
    else -> "other"
}

internal fun voiceAuditFragment(enginePackage: String?, audit: VoiceAudit): String {
    val voices = audit.listed?.toString() ?: "na"
    return "${engineAuditLabel(enginePackage)}:v=$voices,ru=${audit.russian},net=${audit.network}," +
        "uninst=${audit.notInstalled},notru=${audit.notRussian},ok=${audit.accepted}"
}

internal fun voiceAuditIssue(fragments: List<String>): String =
    "TTS_VOICE_AUDIT " + fragments.filter { it.isNotBlank() }.take(4).joinToString(" ")

internal fun aggregateOfflineVoiceFailure(audits: List<VoiceAudit>, languageUnavailable: Boolean): String {
    if (audits.isEmpty()) {
        return if (languageUnavailable) "TTS_RU_LANGUAGE_UNAVAILABLE" else "TTS_RU_OFFLINE_NOT_EXPOSED"
    }
    val russian = audits.sumOf { it.russian }
    val network = audits.sumOf { it.network }
    val notInstalled = audits.sumOf { it.notInstalled }
    val knownLists = audits.mapNotNull { it.listed }
    if (russian > 0 && notInstalled == 0 && network == russian) return "TTS_RU_NETWORK_ONLY"
    if (russian > 0 && network == 0 && notInstalled == russian) return "TTS_RU_NOT_INSTALLED"
    if (knownLists.isEmpty()) return "TTS_VOICE_LIST_UNAVAILABLE"
    if (knownLists.sum() == 0 && russian == 0) {
        return if (languageUnavailable) "TTS_RU_LANGUAGE_UNAVAILABLE" else "TTS_VOICE_LIST_EMPTY"
    }
    return "TTS_RU_OFFLINE_NOT_EXPOSED"
}
