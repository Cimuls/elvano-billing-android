package com.elvano.admin

/**
 * Single source of truth for Elvano Station's six rental stations.
 * Keep this mapping aligned with the physical console inventory.
 */
data class UnitDefinition(
    val id: Int,
    val code: String,
    val deviceType: String,
    val hourlyRate: Long
) {
    val displayLabel: String get() = "$code • $deviceType"
}

object UnitCatalog {
    val defaults = listOf(
        UnitDefinition(1, "PS1", "PS3", 5_000L),
        UnitDefinition(2, "PS2", "PS3", 5_000L),
        UnitDefinition(3, "PS3", "PS3", 5_000L),
        UnitDefinition(4, "PS4", "PS3", 5_000L),
        UnitDefinition(5, "PS5", "PS4", 7_000L),
        UnitDefinition(6, "PS6", "Steam Deck", 7_000L)
    )

    fun find(id: Int): UnitDefinition? = defaults.firstOrNull { it.id == id }
}
