package com.elvano.admin

/** Small pure guard used by the unit action sheet before sending OPEN_TV_CLIENT. */
object OpenTvClientRequestPolicy {
    fun canSend(isOnline: Boolean, isPending: Boolean, elapsedSinceLastRequestMillis: Long): Boolean =
        isOnline && !isPending && elapsedSinceLastRequestMillis >= 1500L
}
