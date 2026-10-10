package io.jarvis.mobile.tests

import io.jarvis.mobile.voice.VoiceWakePhrase

fun main() {
    val accepted = mapOf(
        "Джарвис, включи фонарик" to "включи фонарик",
        "  джарвис: открой календарь! " to "открой календарь",
        "Jarvis open calendar" to "open calendar",
        "JARVIS, stop!" to "stop",
        "Эй, Джарвис, открой музыку" to "открой музыку",
        "Привет, Джарвис!" to "",
        "привет джарвис" to "",
        "hey Jarvis, play music" to "play music",
        "hello, jarvis. show apps" to "show apps",
        "Джарвис" to "",
        "Джарвис — фонарик" to "фонарик",
        "Джарвис? расскажи погоду" to "расскажи погоду"
    )
    val rejected = listOf(
        "суперджарвис включи фонарик",
        "superjarvis open settings",
        "Джарвисов открой календарь",
        "JarvisAI run command",
        "сейчас произнесу слово Джарвис включи фонарик",
        "слово Джарвис открой календарь",
        "приветики джарвис включи музыку",
        "я сказал привет, Джарвис, включи свет",
        "«Джарвис, сделай фото»",
        "'Jarvis, call a friend'",
        "говорит Джарвис, слушай",
        "открой календарь",
        "",
        "джарвискоманда",
        "эйджарвис включи",
        "hello hey Jarvis open maps"
    )
    accepted.forEach { (utterance, expected) ->
        check(VoiceWakePhrase.commandAfterWake(utterance) == expected) {
            "Accepted wake was parsed incorrectly: $utterance"
        }
    }
    rejected.forEach { utterance ->
        check(VoiceWakePhrase.commandAfterWake(utterance) == null) {
            "Invalid wake incorrectly accepted: $utterance"
        }
    }
    println("VOICE WAKE JVM: PASS; valid=${accepted.size}; invalid=${rejected.size}")
}
