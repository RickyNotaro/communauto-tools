package com.communauto.tools.viewmodel

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.communauto.tools.CommunautoApp
import com.communauto.tools.data.auth.AuthState
import com.communauto.tools.data.model.BookingResult
import com.communauto.tools.data.model.Vehicle
import com.communauto.tools.util.userMessage
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.launch
import kotlin.coroutines.cancellation.CancellationException

class BookingViewModel(application: Application) : AndroidViewModel(application) {

    private val app = application as CommunautoApp
    private val bookings = app.bookings

    val current = bookings.current

    private val _busy = MutableStateFlow(false)
    val busy = _busy.asStateFlow()

    private val _messages = Channel<String>(Channel.BUFFERED)
    val messages = _messages.receiveAsFlow()

    fun refresh() {
        if (app.session.state.value !is AuthState.SignedIn) return
        viewModelScope.launch {
            // Nobody asked for this one, so a failure is not worth interrupting for.
            runCatching { bookings.refresh() }
        }
    }

    fun book(vehicle: Vehicle, onDone: () -> Unit) = action {
        when (val result = bookings.book(vehicle)) {
            is BookingResult.Booked -> "Réservé : #${vehicle.carNo} ${vehicle.name}"
            is BookingResult.Refused -> result.message
        }.also { onDone() }
    }

    fun cancel() = action { bookings.cancel() ?: "Réservation annulée" }

    /** One at a time: a double tap must not book twice. */
    private fun action(block: suspend () -> String) {
        if (!_busy.compareAndSet(expect = false, update = true)) return
        viewModelScope.launch {
            val message = try {
                block()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                e.userMessage()
            } finally {
                _busy.value = false
            }
            _messages.send(message)
        }
    }
}
