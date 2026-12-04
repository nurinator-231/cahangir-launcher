package com.cahangir.launcher.core.cahangir

/**
 * Pure rules for approving a new device from the launcher (Devices › Scan QR). The server decides everything;
 * these only translate its answers into what the screen shows. Unit-tested (PairingApprovalTest).
 */
enum class ApprovalProblem { SIGN_IN_NEEDED, EXPIRED, INVALID, ALREADY_DECIDED, FINGERPRINT_MISMATCH, OFFLINE, THROTTLED, NOT_PAIRED, OLD_SERVER, FAILED }

enum class OwnerProblem { WRONG_CREDENTIALS, MFA_REQUIRED, WRONG_CODE, THROTTLED, OFFLINE, NOT_PAIRED, OLD_SERVER, FAILED }

object PairingApproval {
    fun problem(e: ApiError): ApprovalProblem = when {
        e is ApiError.Owner -> ApprovalProblem.SIGN_IN_NEEDED
        e.authLost -> ApprovalProblem.NOT_PAIRED
        e is ApiError.Network -> ApprovalProblem.OFFLINE
        e is ApiError.RateLimited -> ApprovalProblem.THROTTLED
        e is ApiError.Rejected && e.code == 410 -> ApprovalProblem.EXPIRED
        e is ApiError.Rejected && e.code == 409 && e.error == "fingerprint_mismatch" -> ApprovalProblem.FINGERPRINT_MISMATCH
        e is ApiError.Rejected && e.code == 409 -> ApprovalProblem.ALREADY_DECIDED
        e is ApiError.Rejected && e.code == 404 && e.error == "invalid_challenge" -> ApprovalProblem.INVALID
        e is ApiError.Rejected && e.code == 404 -> ApprovalProblem.OLD_SERVER // no pairing endpoints: backend < 4.2
        else -> ApprovalProblem.FAILED
    }

    fun ownerProblem(e: ApiError): OwnerProblem = when {
        e is ApiError.Owner && e.error == "mfa_required" -> OwnerProblem.MFA_REQUIRED
        e is ApiError.Owner && e.error == "mfa_invalid" -> OwnerProblem.WRONG_CODE
        e is ApiError.Owner -> OwnerProblem.WRONG_CREDENTIALS
        e.authLost -> OwnerProblem.NOT_PAIRED
        e is ApiError.Network -> OwnerProblem.OFFLINE
        e is ApiError.RateLimited -> OwnerProblem.THROTTLED
        e is ApiError.Rejected && e.code == 404 -> OwnerProblem.OLD_SERVER
        else -> OwnerProblem.FAILED
    }

    /** Only scopes the device asked for may be granted (the server enforces the same rule). */
    fun grantable(requested: List<String>, chosen: Collection<String>): List<String> = requested.filter { it in chosen }
}
