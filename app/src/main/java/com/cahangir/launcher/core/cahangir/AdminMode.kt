package com.cahangir.launcher.core.cahangir

/**
 * Admin mode (server 4.5+): the owner proves, right now, that they are really the owner (owner sign-in, then the
 * password again plus a single-use admin code made on the server, or an authenticator / recovery code when 2FA is
 * on). Only then can a device be removed. Every rule is enforced by the server; this only maps its answers.
 */
enum class AdminProblem {
    /** Password, admin code or 2FA code wrong, or the admin code was already used / ran out. */
    WRONG_PROOF,
    /** The owner sign-in on this phone ended: sign in again. */
    SIGN_IN_NEEDED,
    /** Admin mode ran out (5 minutes) or was turned off: turn it on again. */
    ADMIN_ENDED,
    /** A phone cannot remove itself here (it unpairs itself instead). */
    OWN_DEVICE,
    /** The device is already gone. */
    NOT_FOUND,
    THROTTLED, OFFLINE, NOT_PAIRED,
    /** Server older than 4.5: no admin mode. */
    OLD_SERVER,
    FAILED,
}

object AdminMode {
    fun problem(e: ApiError): AdminProblem = when {
        e is ApiError.Admin && e.error == "admin_required" -> AdminProblem.ADMIN_ENDED
        e is ApiError.Admin -> AdminProblem.WRONG_PROOF
        e is ApiError.Owner -> AdminProblem.SIGN_IN_NEEDED
        e.authLost -> AdminProblem.NOT_PAIRED
        e is ApiError.Network -> AdminProblem.OFFLINE
        e is ApiError.RateLimited -> AdminProblem.THROTTLED
        e is ApiError.Rejected && e.code == 409 && e.error == "own_device" -> AdminProblem.OWN_DEVICE
        e is ApiError.Rejected && e.code == 404 && e.error == "not_found" -> AdminProblem.NOT_FOUND
        e is ApiError.Rejected && e.code == 404 -> AdminProblem.OLD_SERVER
        else -> AdminProblem.FAILED
    }

    /** Seconds of admin mode left (0 = off). */
    fun secondsLeft(adminUntil: Long?, now: Long = System.currentTimeMillis()): Long =
        if (adminUntil == null) 0 else ((adminUntil - now) / 1000).coerceAtLeast(0)
}
