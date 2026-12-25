package com.communauto.tools.ui.navigation

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccountCircle
import androidx.compose.material.icons.filled.DirectionsCar
import androidx.compose.material.icons.filled.Radar
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.communauto.tools.data.LocationRepository
import com.communauto.tools.data.auth.AuthState
import com.communauto.tools.ui.component.BookingAccess
import com.communauto.tools.ui.component.BookingBanner
import com.communauto.tools.ui.component.VehicleDetailSheet
import com.communauto.tools.ui.screen.AccountScreen
import com.communauto.tools.ui.screen.LoginScreen
import com.communauto.tools.ui.screen.RadarScreen
import com.communauto.tools.ui.screen.VehicleListScreen
import com.communauto.tools.viewmodel.AuthViewModel
import com.communauto.tools.viewmodel.BookingViewModel
import com.communauto.tools.viewmodel.RadarViewModel
import com.communauto.tools.viewmodel.VehicleViewModel

private enum class Screen(val route: String, val label: String, val icon: ImageVector) {
    Vehicles("vehicles", "Véhicules", Icons.Default.DirectionsCar),
    Radar("radar", "Radar", Icons.Default.Radar),
    Account("account", "Compte", Icons.Default.AccountCircle),
}

@Composable
fun AppNavigation() {
    val authViewModel: AuthViewModel = viewModel()
    val vehicleViewModel: VehicleViewModel = viewModel()
    val radarViewModel: RadarViewModel = viewModel()
    val bookingViewModel: BookingViewModel = viewModel()

    val auth by authViewModel.state.collectAsStateWithLifecycle()
    val login by authViewModel.login.collectAsStateWithLifecycle()
    val signingOut by authViewModel.signingOut.collectAsStateWithLifecycle()
    val selected by vehicleViewModel.selected.collectAsStateWithLifecycle()
    val booking by bookingViewModel.current.collectAsStateWithLifecycle()
    val bookingBusy by bookingViewModel.busy.collectAsStateWithLifecycle()

    // Every return to the app: things may have changed while it was away.
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(lifecycle) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            authViewModel.onForeground()
            vehicleViewModel.refreshLocation()
            vehicleViewModel.refresh()
            bookingViewModel.refresh()
        }
    }
    // Vehicles depend on the account's region, and the booking on the account.
    LaunchedEffect(auth) {
        if (auth is AuthState.SignedIn) {
            vehicleViewModel.refresh()
            bookingViewModel.refresh()
        }
    }
    AskForLocation(onGranted = vehicleViewModel::refreshLocation)

    val snackbar = remember { SnackbarHostState() }
    LaunchedEffect(bookingViewModel) {
        bookingViewModel.messages.collect { snackbar.showSnackbar(it) }
    }

    login?.let { attempt ->
        LoginScreen(
            attempt = attempt,
            onNavigation = authViewModel::onNavigation,
            onWebError = authViewModel::onWebError,
            onRetry = authViewModel::startLogin,
            onClose = authViewModel::cancelLogin,
        )
        return
    }

    selected?.let { vehicle ->
        VehicleDetailSheet(
            vehicle = vehicle,
            access = when {
                auth !is AuthState.SignedIn -> BookingAccess.SIGN_IN
                booking != null -> BookingAccess.ALREADY_BOOKED
                else -> BookingAccess.BOOK
            },
            busy = bookingBusy,
            onDismiss = { vehicleViewModel.select(null) },
            onBook = {
                bookingViewModel.book(vehicle.vehicle) {
                    vehicleViewModel.select(null)
                    vehicleViewModel.refresh()
                }
            },
            onSignIn = {
                vehicleViewModel.select(null)
                authViewModel.startLogin()
            },
        )
    }

    val navController = rememberNavController()
    val currentRoute = navController.currentBackStackEntryAsState().value?.destination?.route

    Scaffold(
        contentWindowInsets = WindowInsets(0),
        snackbarHost = { SnackbarHost(snackbar) },
        bottomBar = {
            Column {
                booking?.let {
                    BookingBanner(it, bookingBusy, onCancel = bookingViewModel::cancel)
                }
                NavigationBar {
                    Screen.entries.forEach { screen ->
                        NavigationBarItem(
                            icon = {
                                BadgedBox(badge = {
                                    if (screen == Screen.Account && auth is AuthState.Expired) Badge()
                                }) { Icon(screen.icon, contentDescription = null) }
                            },
                            label = { Text(screen.label) },
                            selected = currentRoute == screen.route,
                            onClick = {
                                navController.navigate(screen.route) {
                                    popUpTo(navController.graph.findStartDestination().id) {
                                        saveState = true
                                    }
                                    launchSingleTop = true
                                    restoreState = true
                                }
                            },
                        )
                    }
                }
            }
        },
    ) { innerPadding ->
        NavHost(
            navController = navController,
            startDestination = Screen.Vehicles.route,
            modifier = Modifier.padding(innerPadding).consumeWindowInsets(innerPadding),
        ) {
            composable(Screen.Vehicles.route) { VehicleListScreen(vehicleViewModel) }
            composable(Screen.Radar.route) {
                RadarScreen(
                    viewModel = radarViewModel,
                    canBook = auth is AuthState.SignedIn,
                    onSelect = vehicleViewModel::select,
                    onSignIn = authViewModel::startLogin,
                )
            }
            composable(Screen.Account.route) {
                AccountScreen(
                    state = auth,
                    signingOut = signingOut,
                    onSignIn = authViewModel::startLogin,
                    onSignOut = authViewModel::signOut,
                )
            }
        }
    }
}

/** Asks once per launch; the app works without it, from downtown Montreal. */
@Composable
private fun AskForLocation(onGranted: () -> Unit) {
    var asked by rememberSaveable { mutableStateOf(false) }
    val launcher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { granted -> if (granted.values.any { it }) onGranted() }

    LaunchedEffect(Unit) {
        if (!asked) {
            asked = true
            launcher.launch(LocationRepository.PERMISSIONS.toTypedArray())
        }
    }
}
