package com.haseen.guard.policy

sealed interface ChangeResult {
    data object NoChange : ChangeResult
    data object Applied : ChangeResult
    /** Settings are locked; loosening needs an unlock first. */
    data object NeedsUnlock : ChangeResult
    /** A core layer of protection: once protection has started it can never be weakened. */
    data object Permanent : ChangeResult
    data class Locked(val remainingMs: Long) : ChangeResult
}

/**
 * Pure state transitions for the settings lock, unlock requests and lockdown.
 *
 * Once protection is committed, settings are locked: anything stricter still applies at once, but
 * loosening needs an unlock. An unlock waits out the cool-off, then opens a short edit window.
 * Core layers (DNS, image scan, gaze, tamper protection…) can never be weakened once protection starts.
 */
object PolicyEngine {

    fun request(state: GuardState, transform: (Policy) -> Policy): Pair<GuardState, ChangeResult> {
        val current = state.policy
        val proposed = transform(current)
        if (proposed == current) return state to ChangeResult.NoChange
        if (state.criticalEditable || proposed.isAtLeastAsStrictAs(current)) {
            return state.copy(policy = proposed) to ChangeResult.Applied
        }
        if (proposed.lockedForeverWeakeningsFrom(current).isNotEmpty()) return state to ChangeResult.Permanent
        if (state.settingsEditable) return state.copy(policy = proposed) to ChangeResult.Applied
        if (state.lockdownRemainingMs > 0) return state to ChangeResult.Locked(state.lockdownRemainingMs)
        return state to ChangeResult.NeedsUnlock
    }

    /** Starts waiting out the cool-off. Refused during lockdown; a no-op if a request already exists. */
    fun requestUnlock(state: GuardState): GuardState? {
        if (!state.committed || state.lockdownRemainingMs > 0) return null
        if (state.unlock != null) return state
        return state.copy(unlock = UnlockRequest(requiredMs = state.policy.coolOffMinutes * 60_000L))
    }

    /** Opens the edit window once the cool-off is over. */
    fun openUnlock(state: GuardState): GuardState? {
        val u = state.unlock ?: return null
        if (!u.isReady || state.lockdownRemainingMs > 0) return null
        return state.copy(unlock = u.copy(openedAtMs = u.elapsedMs))
    }

    /** Cancels a waiting request or closes an open window early. */
    fun relock(state: GuardState) = state.copy(unlock = null)

    /** Credits [deltaMs] of verified real time to the unlock requests and lockdown. */
    fun advance(state: GuardState, deltaMs: Long): GuardState {
        if (deltaMs <= 0) return state
        val unlock = state.unlock
            ?.let { it.copy(elapsedMs = it.elapsedMs + deltaMs) }
            ?.takeUnless { it.isExpired }
        val exit = state.fortressExit
            ?.let { it.copy(elapsedMs = it.elapsedMs + deltaMs) }
            ?.takeUnless { it.isExpired }
        return state.copy(
            unlock = unlock,
            fortressExit = exit,
            lockdownRemainingMs = (state.lockdownRemainingMs - deltaMs).coerceAtLeast(0),
        )
    }

    /**
     * Starts the long wait to leave fortress mode. Refused before protection starts (it can be left at once then)
     * and during lockdown; a no-op if a request already exists.
     */
    fun requestFortressExit(state: GuardState): GuardState? {
        if (!state.committed || state.lockdownRemainingMs > 0) return null
        if (state.fortressExit != null) return state
        return state.copy(fortressExit = FortressExitRequest())
    }

    /** Whether fortress mode may be left right now: during setup, or once an exit request has waited its time. */
    fun fortressExitAllowed(state: GuardState) =
        !state.committed || (state.fortressExit?.isReady == true && state.lockdownRemainingMs == 0L)

    /** Cancels a pending exit request. */
    fun cancelFortressExit(state: GuardState) = state.copy(fortressExit = null)

    /** Ends the setup phase. From here on, settings are locked. */
    fun commit(state: GuardState) = state.copy(committed = true, unlock = null)

    /** Lockdown can be started or extended at any time, never shortened. It cancels any unlock. */
    fun startLockdown(state: GuardState, durationMs: Long) =
        state.copy(lockdownRemainingMs = maxOf(state.lockdownRemainingMs, durationMs), unlock = null, fortressExit = null)

    /** Records the finished streak as the best if it was longer, then starts a new one. */
    fun resetStreak(state: GuardState, nowWallMs: Long) = state.copy(
        bestStreakMs = maxOf(state.bestStreakMs, nowWallMs - state.streakStartWallMs),
        streakStartWallMs = nowWallMs,
    )
}