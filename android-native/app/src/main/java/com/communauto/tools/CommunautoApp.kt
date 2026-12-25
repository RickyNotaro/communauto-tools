package com.communauto.tools

import android.app.Application
import com.communauto.tools.autobook.AutoBooker
import com.communauto.tools.data.LocationRepository
import com.communauto.tools.data.SettingsStore
import com.communauto.tools.data.api.NetworkModule
import com.communauto.tools.data.auth.AndroidWebCookies
import com.communauto.tools.data.auth.AuthState
import com.communauto.tools.data.auth.EncryptedSessionStore
import com.communauto.tools.data.auth.Endpoints
import com.communauto.tools.data.auth.OidcClient
import com.communauto.tools.data.auth.SessionManager
import com.communauto.tools.data.repository.BookingRepository
import com.communauto.tools.data.repository.VehicleRepository
import com.communauto.tools.work.KeepSessionAliveWorker
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

class CommunautoApp : Application() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val cookies = AndroidWebCookies()
    private val http by lazy { NetworkModule.httpClient(cookies) }
    private val api by lazy { NetworkModule.api(http, Endpoints().legacy) }

    val session by lazy {
        SessionManager(OidcClient(http), EncryptedSessionStore(this), cookies)
    }
    val vehicles by lazy { VehicleRepository(api, branchId = { session.branch.id }) }
    val bookings by lazy { BookingRepository(api, session) }
    val location by lazy { LocationRepository(this) }
    val settings by lazy { SettingsStore(this) }
    val autoBooker by lazy { AutoBooker(vehicles::refresh, bookings::book) }

    override fun onCreate() {
        super.onCreate()
        scope.launch { session.restore() }
        scope.launch {
            session.state.collect { state ->
                when (state) {
                    AuthState.Loading -> Unit
                    is AuthState.SignedIn -> KeepSessionAliveWorker.schedule(this@CommunautoApp)
                    is AuthState.Expired -> KeepSessionAliveWorker.cancel(this@CommunautoApp)
                    AuthState.SignedOut -> {
                        KeepSessionAliveWorker.cancel(this@CommunautoApp)
                        bookings.forget()
                    }
                }
            }
        }
    }
}
