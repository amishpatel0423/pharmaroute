package com.pharmaroute.route

/**
 * Rules for First / Last pins and Emergency priority.
 *
 * - Only one stop may be pinned FIRST and one pinned LAST: setting a new one clears the old.
 * - An EMERGENCY stop cannot be pinned LAST (emergencies are always delivered first).
 */
object PinRules {
    const val EMERGENCY_LAST_MESSAGE =
        "Emergency stops can't be pinned Last. They are always delivered first."

    data class PinState(val id: String, val pin: Pin, val priority: Priority)

    sealed interface Result {
        /** New pin and priority for every stop whose values change. */
        data class Ok(val pins: Map<String, Pin>, val priorities: Map<String, Priority> = emptyMap()) : Result
        data class Rejected(val message: String) : Result
    }

    fun setPin(stops: List<PinState>, targetId: String, pin: Pin): Result {
        val target = stops.firstOrNull { it.id == targetId } ?: return Result.Rejected("Stop not found")
        if (pin == Pin.LAST && target.priority == Priority.EMERGENCY) return Result.Rejected(EMERGENCY_LAST_MESSAGE)
        val changes = mutableMapOf<String, Pin>()
        if (pin != Pin.NONE) {
            stops.filter { it.id != targetId && it.pin == pin }.forEach { changes[it.id] = Pin.NONE }
        }
        if (target.pin != pin) changes[targetId] = pin
        return Result.Ok(changes)
    }

    fun setPriority(stops: List<PinState>, targetId: String, priority: Priority): Result {
        val target = stops.firstOrNull { it.id == targetId } ?: return Result.Rejected("Stop not found")
        if (priority == Priority.EMERGENCY && target.pin == Pin.LAST) return Result.Rejected(EMERGENCY_LAST_MESSAGE)
        return Result.Ok(emptyMap(), if (target.priority != priority) mapOf(targetId to priority) else emptyMap())
    }

    /**
     * Validates a stop being saved (new or edited) with both its pin and priority, and returns the
     * pin changes to apply to the other stops.
     */
    fun save(stops: List<PinState>, stop: PinState): Result {
        if (stop.pin == Pin.LAST && stop.priority == Priority.EMERGENCY) return Result.Rejected(EMERGENCY_LAST_MESSAGE)
        val others = stops.filter { it.id != stop.id }
        val changes = mutableMapOf<String, Pin>()
        if (stop.pin != Pin.NONE) others.filter { it.pin == stop.pin }.forEach { changes[it.id] = Pin.NONE }
        return Result.Ok(changes)
    }
}
