package com.communauto.tools.autobook

import com.communauto.tools.car
import com.communauto.tools.data.auth.LoginRequiredException
import com.communauto.tools.data.model.Booking
import com.communauto.tools.data.model.BookingResult
import com.communauto.tools.data.model.FuelFilter
import com.communauto.tools.data.model.Refusal
import com.communauto.tools.data.model.Vehicle
import com.communauto.tools.util.MONTREAL
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException

@OptIn(ExperimentalCoroutinesApi::class)
class AutoBookerTest {
    private val target = AutoBookTarget(MONTREAL, 1000f, FuelFilter.ALL, intervalSeconds = 15)
    private var fleet = listOf<Vehicle>()
    private val asked = mutableListOf<Int>()
    private var fetches = 0
    private var answer: suspend (Vehicle) -> BookingResult = { booked(it) }

    private val booker = AutoBooker(
        fetchVehicles = { fetches++; fleet },
        book = { asked += it.carId; answer(it) },
    )

    private fun booked(car: Vehicle) = BookingResult.Booked(Booking(car.carId, car))
    private fun refused(reason: Refusal) = BookingResult.Refused(reason, "non")
    private fun TestScope.start() = backgroundScope.launch { booker.run(target) }.also { runCurrent() }
    private val bookedId get() = (booker.state.value as AutoBookState.Booked).car.vehicle.carId

    @Test fun `books the closest car that qualifies`() = runTest {
        fleet = listOf(car(1, 900.0), car(2, 1500.0), car(3, 300.0), car(4, 50.0, status = 0))
        start()
        assertEquals(3, bookedId)
        assertEquals(listOf(3), asked)
    }

    @Test fun `waits for a car to appear`() = runTest {
        start()
        assertTrue(booker.state.value is AutoBookState.Searching)
        fleet = listOf(car(5))
        advanceTimeBy(14_000); runCurrent()
        assertTrue(asked.isEmpty())
        advanceTimeBy(2_000); runCurrent()
        assertEquals(5, bookedId)
    }

    @Test fun `respects the fuel filter`() = runTest {
        fleet = listOf(car(1, 100.0), car(2, 200.0, electric = true))
        booker.run(target.copy(fuel = FuelFilter.ELECTRIC))
        assertEquals(2, bookedId)
    }

    @Test fun `tries the next car and never asks again for a refused one`() = runTest {
        fleet = listOf(car(1, 100.0), car(2, 200.0))
        answer = { refused(Refusal.THIS_VEHICLE) }
        start()
        advanceTimeBy(60_000); runCurrent()
        assertEquals(listOf(1, 2), asked)
    }

    @Test fun `stops when the account cannot book`() = runTest {
        fleet = listOf(car(1), car(2))
        answer = { refused(Refusal.ACCOUNT) }
        booker.run(target)
        assertEquals(AutoBookState.Failed("non"), booker.state.value)
        assertEquals(1, asked.size)
    }

    @Test fun `stops when the session has expired`() = runTest {
        fleet = listOf(car(1))
        answer = { throw LoginRequiredException() }
        booker.run(target)
        assertTrue(booker.state.value is AutoBookState.Failed)
    }

    @Test fun `survives network trouble`() = runTest {
        fleet = listOf(car(1))
        answer = { throw IOException("coupure") }
        start()
        assertEquals("coupure", (booker.state.value as AutoBookState.Searching).note)
        answer = { booked(it) }
        advanceTimeBy(16_000); runCurrent()
        assertEquals(1, bookedId)
    }

    @Test fun `a booking that completes after stop is still reported`() = runTest {
        val reply = CompletableDeferred<Unit>()
        fleet = listOf(car(1), car(2))
        answer = { reply.await(); booked(it) }
        val job = start()
        job.cancel(); booker.stop(); runCurrent()
        reply.complete(Unit); runCurrent()
        assertEquals(1, bookedId)
        assertEquals("nothing else is attempted", listOf(1), asked)
    }

    @Test fun `stopping ends the search`() = runTest {
        val job = start()
        job.cancel(); booker.stop(); runCurrent()
        val before = fetches
        advanceTimeBy(60_000); runCurrent()
        assertEquals(before, fetches)
        assertEquals(AutoBookState.Idle, booker.state.value)
    }
}
