package com.communauto.tools.data.repository

import com.communauto.tools.FakeCommunauto
import com.communauto.tools.car
import com.communauto.tools.data.model.BookingResult
import com.communauto.tools.data.model.Refusal
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class BookingRepositoryTest {
    private val fake = FakeCommunauto().apply { store.saved = storedSession() }
    private val bookings = BookingRepository(fake.api, fake.session()) { 123L }

    @After fun tearDown() = fake.close()

    @Test fun `books, then cancels`() = runBlocking {
        val result = bookings.book(car(7))
        assertTrue(result is BookingResult.Booked)
        assertEquals(7, bookings.current.value!!.carId)

        assertNull(bookings.cancel())
        assertNull(bookings.current.value)
    }

    @Test fun `refusal explains itself and books nothing`() = runBlocking {
        fake.bookingResponse = """{"d":{"Success":false,"ErrorType":17,"ErrorMessage":null}}"""
        assertEquals(
            BookingResult.Refused(Refusal.ACCOUNT, "Vous avez déjà une réservation en cours"),
            bookings.book(car(7)),
        )
        assertNull(bookings.current.value)
    }

    @Test fun `refused cancellation keeps the booking`() = runBlocking {
        bookings.book(car(7))
        fake.bookingResponse = """{"d":{"Success":false,"ErrorType":4}}"""
        assertEquals("Le véhicule est déjà en cours d'utilisation", bookings.cancel())
        assertEquals(7, bookings.current.value!!.carId)
    }

    @Test fun `refresh clears a booking that ended elsewhere`() = runBlocking {
        bookings.book(car(7))
        bookings.refresh()
        assertNull(bookings.current.value)
    }

    @Test fun `refresh keeps the details of the known booking`() = runBlocking {
        bookings.book(car(7))
        fake.currentBookingResponse = """{"d":{"Success":true,"Booking":{"CarID":7}}}"""
        bookings.refresh()
        assertEquals(123L, bookings.current.value!!.bookedAt)
    }

    @Test fun `refresh finds the car wherever the booking mentions it`() = runBlocking {
        fake.currentBookingResponse =
            """{"d":{"Success":true,"Booking":{"UtcDates":{},"Vehicle":{"CarId":9}}}}"""
        bookings.refresh()
        assertEquals(9, bookings.current.value!!.carId)
    }

    @Test fun `unclear answer changes nothing`() = runBlocking {
        bookings.book(car(7))
        fake.currentBookingResponse = """{"d":{"Success":false}}"""
        bookings.refresh()
        assertEquals(7, bookings.current.value!!.carId)
    }
}
