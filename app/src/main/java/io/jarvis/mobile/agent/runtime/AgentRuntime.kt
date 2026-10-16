package io.jarvis.mobile.agent.runtime

import io.jarvis.mobile.agent.Action
import io.jarvis.mobile.agent.AgentOrchestrator
import io.jarvis.mobile.agent.LocalCommandRouter
import io.jarvis.mobile.diagnostics.OpenAiCommandMetrics
import io.jarvis.mobile.openai.OpenAiSession
import io.jarvis.mobile.storage.ConversationStore
import java.util.concurrent.atomic.AtomicReference

/**
 * Shared command path for UI and voice. Stage 1 does not persist tasks;
 * lifecycle, cancellation, and Android execution gates remain in the callers.
 */
object AgentRuntime {
    data class LocalOutcome(
        val result: Result<String>,
        val reply: String,
        val evidence: io.jarvis.mobile.diagnostics.VoiceTaskTrace.Evidence
    )

    private val state = AtomicReference(AgentState())

    fun snapshot(): AgentState = state.get()

    fun matchLocal(command: String, hasAttachment: Boolean = false): LocalCommandRouter.Match? =
        if (hasAttachment) null else LocalCommandRouter.match(command)

    fun confirm(
        orchestrator: AgentOrchestrator,
        action: Action,
        allowAndroidActions: Boolean,
        confirmationTicket: io.jarvis.mobile.agent.ConfirmationTicketGate.Ticket
    ): Result<String> {
        val result = orchestrator.executeConfirmed(
            action, allowAndroidActions,
            cameraCaptureConfirmed = confirmationTicket.cameraCaptureAuthorized,
            confirmationTicket = confirmationTicket,
            expectedEpoch = confirmationTicket.cancellationEpoch
        )
        if (io.jarvis.mobile.agent.AgentCommandCancellation.isActive(confirmationTicket.cancellationEpoch)) {
            val verdict = CompletionVerifier.local(action, result, result.getOrDefault("Результат подтверждён"))
            io.jarvis.mobile.ui.RuntimePresentation.result(verdict.evidence, verdict.reply, confirmationTicket.cancellationEpoch)
        }
        publish(AgentEvent(AgentEvent.Kind.CONFIRM_ATTEMPTED, 0))
        return result
    }

    fun executeLocal(
        orchestrator: AgentOrchestrator,
        store: ConversationStore,
        command: String,
        match: LocalCommandRouter.Match,
        allowAndroidActions: Boolean,
        shouldContinue: () -> Boolean
    ): LocalOutcome {
        val presentationEpoch = io.jarvis.mobile.agent.AgentCommandCancellation.snapshot()
        // Check cancellation before dispatch, not only before publishing the result.
        if (!shouldContinue()) {
            val cancelled = Result.failure<String>(
                java.util.concurrent.CancellationException("Local command cancelled before dispatch")
            )
            val verdict = CompletionVerifier.local(match.action, cancelled, match.successReply)
            return LocalOutcome(cancelled, verdict.reply, verdict.evidence)
        }
        io.jarvis.mobile.ui.RuntimePresentation.command(command, presentationEpoch, shouldContinue)
        val result = orchestrator.executeConfirmed(match.action, allowAndroidActions, expectedEpoch=presentationEpoch)
        val verdict = CompletionVerifier.local(match.action, result, match.successReply)
        val reply = verdict.reply
        if (shouldContinue()) {
            io.jarvis.mobile.ui.RuntimePresentation.result(verdict.evidence, verdict.reply, presentationEpoch)
            OpenAiCommandMetrics.record(requestCount = 0, rateLimited = false)
            store.append("user", command)
            store.append("assistant", reply)
            publish(AgentEvent(AgentEvent.Kind.LOCAL_RETURNED, 0))
        }
        return LocalOutcome(result, reply, verdict.evidence)
    }

    fun plan(
        orchestrator: AgentOrchestrator,
        store: ConversationStore,
        session: OpenAiSession,
        model: String,
        command: String,
        allowAndroidActions: Boolean,
        attachmentName: String? = null,
        attachmentText: String? = null,
        attachmentImageDataUrls: List<String> = emptyList(),
        diagnosticVoiceTaskId: Long? = null,
        shouldContinue: () -> Boolean
    ): AgentOrchestrator.Outcome {
        val presentationEpoch = io.jarvis.mobile.agent.AgentCommandCancellation.snapshot()
        io.jarvis.mobile.ui.RuntimePresentation.command(command, presentationEpoch, shouldContinue)
        val outcome = orchestrator.run(
            session = session,
            model = model,
            userText = command,
            conversation = store.asPairs(16),
            allowAndroidActions = allowAndroidActions,
            attachmentName = attachmentName,
            attachmentText = attachmentText,
            attachmentImageDataUrls = attachmentImageDataUrls,
            shouldContinue = shouldContinue,
            diagnosticVoiceTaskId = diagnosticVoiceTaskId
        )
        if (shouldContinue()) {
            if (outcome.pendingConfirmation != null) {
                io.jarvis.mobile.ui.RuntimePresentation.response(outcome.confirmationText ?: "Нужно подтверждение", presentationEpoch)
            } else if (outcome.results.isEmpty()) {
                io.jarvis.mobile.ui.RuntimePresentation.response(outcome.reply, presentationEpoch)
            } else {
                // Planner text is never evidence of Android success. Preserve typed local receipts;
                // aggregate cloud execution conservatively until every step has a verifier.
                io.jarvis.mobile.ui.RuntimePresentation.cloudResult(outcome.reply, outcome.results, presentationEpoch)
            }
            OpenAiCommandMetrics.record(
                requestCount = outcome.openAiRequestCount,
                rateLimited = outcome.results.any { it.startsWith("OPENAI_RATE_LIMIT:") }
            )
            val storedUser = if (attachmentName.isNullOrBlank()) {
                command
            } else {
                command + "\n[Вложение: " + attachmentName + "]"
            }
            store.append("user", storedUser)
            if (outcome.reply.isNotBlank()) store.append("assistant", outcome.reply)
            publish(AgentEvent(AgentEvent.Kind.PLANNER_RETURNED, outcome.openAiRequestCount))
        }
        return outcome
    }

    private fun publish(event: AgentEvent) {
        state.updateAndGet { current ->
            current.copy(sequence = current.sequence + 1L, lastEvent = event)
        }
    }
}
