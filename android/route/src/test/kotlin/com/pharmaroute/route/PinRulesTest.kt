package com.pharmaroute.route

import com.pharmaroute.route.PinRules.PinState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PinRulesTest {
    private val stops = listOf(
        PinState("a", Pin.FIRST, Priority.NORMAL),
        PinState("b", Pin.NONE, Priority.NORMAL),
        PinState("c", Pin.LAST, Priority.NORMAL),
        PinState("e", Pin.NONE, Priority.EMERGENCY),
    )

    @Test fun settingNewFirstClearsOldFirst() {
        val r = PinRules.setPin(stops, "b", Pin.FIRST) as PinRules.Result.Ok
        assertEquals(mapOf("a" to Pin.NONE, "b" to Pin.FIRST), r.pins)
    }

    @Test fun settingNewLastClearsOldLast() {
        val r = PinRules.setPin(stops, "b", Pin.LAST) as PinRules.Result.Ok
        assertEquals(mapOf("c" to Pin.NONE, "b" to Pin.LAST), r.pins)
    }

    @Test fun onlyOneFirstAndOneLastAfterAnySequenceOfChanges() {
        var state = stops
        for ((id, pin) in listOf("b" to Pin.FIRST, "a" to Pin.LAST, "c" to Pin.FIRST, "b" to Pin.LAST)) {
            val r = PinRules.setPin(state, id, pin) as PinRules.Result.Ok
            state = state.map { s -> r.pins[s.id]?.let { s.copy(pin = it) } ?: s }
            assertEquals(1, state.count { it.pin == Pin.FIRST })
            assertEquals(1, state.count { it.pin == Pin.LAST })
        }
    }

    @Test fun emergencyCannotBePinnedLast() {
        assertTrue(PinRules.setPin(stops, "e", Pin.LAST) is PinRules.Result.Rejected)
    }

    @Test fun lastPinnedStopCannotBecomeEmergency() {
        assertTrue(PinRules.setPriority(stops, "c", Priority.EMERGENCY) is PinRules.Result.Rejected)
    }

    @Test fun emergencyCanBePinnedFirst() {
        assertTrue(PinRules.setPin(stops, "e", Pin.FIRST) is PinRules.Result.Ok)
    }

    @Test fun savingStopValidatesAndClearsOtherPins() {
        assertTrue(PinRules.save(stops, PinState("new", Pin.LAST, Priority.EMERGENCY)) is PinRules.Result.Rejected)
        val r = PinRules.save(stops, PinState("new", Pin.FIRST, Priority.NORMAL)) as PinRules.Result.Ok
        assertEquals(mapOf("a" to Pin.NONE), r.pins)
    }

    @Test fun clearingPinOnlyTouchesTarget() {
        val r = PinRules.setPin(stops, "a", Pin.NONE) as PinRules.Result.Ok
        assertEquals(mapOf("a" to Pin.NONE), r.pins)
    }
}
