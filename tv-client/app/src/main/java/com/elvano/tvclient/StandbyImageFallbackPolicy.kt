package com.elvano.tvclient

/** Explicit fallback order for the full-screen Standby image loader. */
object StandbyImageFallbackPolicy {
    enum class Source { CUSTOM, DEFAULT, SOLID }

    fun choose(customFilePresent: Boolean, customDecoded: Boolean, defaultAvailable: Boolean): Source =
        when {
            customFilePresent && customDecoded -> Source.CUSTOM
            defaultAvailable -> Source.DEFAULT
            else -> Source.SOLID
        }
}
