package io.jarvis.mobile.agent

/**
 * Candidate risk decisions for routine Android actions.
 *
 * This is an advisory, side-effect-free policy. It does not grant owner access,
 * bypass Android permissions, approve photos, or dispatch an action.
 * A REVIEW_TARGET decision means inspect the current UI again; it is not
 * permission to guess or to request a generic user approval.
 *
 * Do not wire this into ActionEngine until runtime integration and
 * device safety tests are completed.
 */
object ActionTrustPolicyV2 {
    enum class Decision { AUTO, REVIEW_TARGET, CONFIRM }

    fun decide(
        action: Action,
        liveTargetDescriptor: String = "",
        targetVerified: Boolean = false
    ): Decision {
        when (action) {
            is Action.CallContact,
            is Action.CallNumber,
            is Action.DismissNotification,
            Action.SystemScreenshot -> return Decision.CONFIRM

            is Action.Tap,
            is Action.ClickText,
            is Action.ClickViewId,
            is Action.Swipe -> {
                // Camera consent and dangerous UI controls outrank convenience.
                if (ActionSafetyPolicy.isCameraCaptureAction(action, liveTargetDescriptor)) {
                    return Decision.CONFIRM
                }
                // Keep the existing horizontal-swipe consent boundary: a
                // verified label alone cannot prove the gesture is reversible.
                if (action is Action.Swipe && ActionSafetyPolicy.confirmationText(action) != null) {
                    return Decision.CONFIRM
                }
                val sensitiveLabel = when (action) {
                    is Action.ClickText -> action.text
                    is Action.ClickViewId -> action.viewId
                    else -> ""
                }
                val effectiveDescription = listOf(sensitiveLabel, liveTargetDescriptor)
                    .filter(String::isNotBlank)
                    .joinToString(" | ")
                // The existing safety policy owns the dangerous-term vocabulary.
                // ClickText is used only to classify the described UI target,
                // never dispatched as an actual action here.
                if (ActionSafetyPolicy.confirmationText(
                        Action.ClickText(effectiveDescription)
                    ) != null) {
                    return Decision.CONFIRM
                }
                // The verification flag is not a substitute for an actual
                // current accessibility observation.
                if (liveTargetDescriptor.isBlank()) return Decision.REVIEW_TARGET
                return if (targetVerified) Decision.AUTO else Decision.REVIEW_TARGET
            }

            is Action.TypeText,
            is Action.TypeViewId -> {
                // Typing into an unknown focus is not a safe routine action.
                return if (targetVerified && liveTargetDescriptor.isNotBlank()) {
                    Decision.AUTO
                } else {
                    Decision.REVIEW_TARGET
                }
            }

            else -> return Decision.AUTO
        }
    }
}
