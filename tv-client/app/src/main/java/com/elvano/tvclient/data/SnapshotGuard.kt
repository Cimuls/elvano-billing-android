package com.elvano.tvclient.data

/**
 * Deterministic, side-effect-free gate for incoming session snapshots.
 * Wall-clock update timestamps are deliberately NOT used for ordering.
 */
enum class SnapshotDecision {
    ACCEPT,
    ACCEPT_NOOP_DUPLICATE,
    CLAMP_TO_TIME_UP,
    QUARANTINE_EXPIRED_ORPHAN,
    REJECT_TERMINAL_TOMBSTONE,
    REJECT_STALE_VERSION,
    REJECT_TIE_LOST,
    REJECT_UNIT_SUPERSEDED,
    REJECT_INVALID_PAYLOAD
}

data class SnapshotState(
    val sessionId: String,
    val unitId: String,
    val mode: String,
    val status: String,
    val startTimeMillis: Long,
    val endTimeMillis: Long?,
    val version: Long,
    val updatedAtMillis: Long = 0L,
    val tvNowMillis: Long = 0L,
    val remainingMillis: Long = 0L,
    val accumulatedPausedMillis: Long = 0L,
    val pausedAtMillis: Long? = null,
    val customerName: String = ""
) {
    fun fingerprint(): String = listOf(
        sessionId, unitId, mode.uppercase(), status.uppercase(), startTimeMillis,
        endTimeMillis ?: -1L, version, accumulatedPausedMillis,
        pausedAtMillis ?: -1L, customerName
    ).joinToString("|")
}

object SnapshotGuard {
    const val DEFAULT_ORPHAN_TTL_MILLIS = 48L * 60L * 60L * 1000L
    private const val MAX_SESSION_MILLIS = 10L * 365L * 24L * 60L * 60L * 1000L
    private const val MAX_CLOCK_SKEW_MILLIS = 5L * 60L * 1000L

    /** Pure function: caller supplies all state and time inputs; no I/O or Android APIs. */
    fun evaluate(
        incoming: SnapshotState,
        current: SnapshotState?,
        terminalTombstones: Set<String>,
        orphanTtlMillis: Long = DEFAULT_ORPHAN_TTL_MILLIS,
        trustedNowMillis: Long? = null
    ): SnapshotDecision {
        if (!isValid(incoming)) return SnapshotDecision.REJECT_INVALID_PAYLOAD
        // Only compare wall-clock deadlines when the TV clock agrees with the
        // independent receiver clock. A cold-boot TV without NTP must not decide expiry.
        val effectiveTrustedNow = trustedNowMillis?.takeIf { receiverNow ->
            incoming.tvNowMillis <= 0L ||
                kotlin.math.abs(incoming.tvNowMillis - receiverNow) <= MAX_CLOCK_SKEW_MILLIS
        }
        if (effectiveTrustedNow != null &&
            incoming.startTimeMillis - effectiveTrustedNow > MAX_CLOCK_SKEW_MILLIS) {
            return SnapshotDecision.REJECT_INVALID_PAYLOAD
        }
        if (incoming.sessionId in terminalTombstones) return SnapshotDecision.REJECT_TERMINAL_TOMBSTONE

        if (current != null && current.unitId == incoming.unitId) {
            if (current.sessionId == incoming.sessionId) {
                if (incoming.version < current.version) return SnapshotDecision.REJECT_STALE_VERSION
                if (incoming.version == current.version) {
                    return if (incoming.fingerprint() == current.fingerprint()) {
                        SnapshotDecision.ACCEPT_NOOP_DUPLICATE
                    } else if (incoming.fingerprint() > current.fingerprint()) {
                        SnapshotDecision.ACCEPT
                    } else {
                        SnapshotDecision.REJECT_TIE_LOST
                    }
                }
            } else {
                // TV revision is monotonic per unit, including across STARTs.
                if (incoming.version < current.version) return SnapshotDecision.REJECT_UNIT_SUPERSEDED
                if (incoming.version == current.version) {
                    return if (incoming.sessionId > current.sessionId) SnapshotDecision.ACCEPT
                    else SnapshotDecision.REJECT_TIE_LOST
                }
            }
        }

        val normalizedStatus = incoming.status.uppercase()
        val terminal = normalizedStatus in TERMINAL_STATUSES
        val isOrphan = current?.sessionId != incoming.sessionId
        if (isOrphan && !terminal && effectiveTrustedNow != null && orphanTtlMillis > 0L &&
            effectiveTrustedNow >= incoming.startTimeMillis &&
            effectiveTrustedNow - incoming.startTimeMillis > orphanTtlMillis) {
            return SnapshotDecision.QUARANTINE_EXPIRED_ORPHAN
        }

        val alreadyTimeUp = normalizedStatus in setOf("TIME_UP", "EXPIRED")
        val isPaused = normalizedStatus == "PAUSED"
        if (incoming.mode.equals("PAKET", true) && !terminal && !alreadyTimeUp && !isPaused &&
            effectiveTrustedNow != null && incoming.endTimeMillis != null && incoming.endTimeMillis > 0L &&
            effectiveTrustedNow >= incoming.endTimeMillis) {
            return SnapshotDecision.CLAMP_TO_TIME_UP
        }
        return SnapshotDecision.ACCEPT
    }

    private fun isValid(s: SnapshotState): Boolean {
        if (s.sessionId.isBlank() || s.unitId.isBlank() || s.unitId !in setOf("U1","U2","U3","U4","U5","U6")) return false
        if (s.mode.uppercase() !in setOf("PAKET", "OPEN")) return false
        if (s.status.uppercase() !in setOf("ACTIVE","RUNNING","PAUSED","TIME_UP","EXPIRED","COMPLETED","CANCELLED","TRANSFERRED","IDLE")) return false
        if (s.startTimeMillis <= 0L || s.version < 0L || s.updatedAtMillis < 0L || s.tvNowMillis < 0L) return false
        if (s.remainingMillis < 0L || s.accumulatedPausedMillis < 0L || (s.pausedAtMillis ?: 0L) < 0L) return false
        if (s.mode.equals("PAKET", true)) {
            val end = s.endTimeMillis ?: return false
            if (end <= 0L || end < s.startTimeMillis) return false
            if (end - s.startTimeMillis > MAX_SESSION_MILLIS) return false
        } else if (s.endTimeMillis != null && s.endTimeMillis < 0L) return false
        // Cross-device absolute clocks are not comparable. Future-skew validation is
        // performed only when evaluate() receives a trusted receiver clock.
        return true
    }

    private val TERMINAL_STATUSES = setOf("COMPLETED", "CANCELLED", "TRANSFERRED")
}
