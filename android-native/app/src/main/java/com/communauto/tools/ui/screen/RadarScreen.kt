package com.communauto.tools.ui.screen

import android.Manifest
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.MyLocation
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.BottomSheetScaffold
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import com.communauto.tools.autobook.AutoBookState
import com.communauto.tools.data.UserLocation
import com.communauto.tools.data.Settings
import com.communauto.tools.data.model.FuelFilter
import com.communauto.tools.data.model.VehicleWithDistance
import com.communauto.tools.ui.component.FuelFilterChips
import com.communauto.tools.ui.component.FuelIcon
import com.communauto.tools.ui.map.VehicleMap
import com.communauto.tools.util.formatDistance
import com.communauto.tools.viewmodel.RadarViewModel
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RadarScreen(
    viewModel: RadarViewModel,
    canBook: Boolean,
    onSelect: (VehicleWithDistance) -> Unit,
    onSignIn: () -> Unit,
) {
    val location by viewModel.location.collectAsStateWithLifecycle()
    val radius by viewModel.radius.collectAsStateWithLifecycle()
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val vehicles by viewModel.vehicles.collectAsStateWithLifecycle()
    val inRadius by viewModel.vehiclesInRadius.collectAsStateWithLifecycle()
    val loading by viewModel.loading.collectAsStateWithLifecycle()
    val error by viewModel.error.collectAsStateWithLifecycle()
    val countdown by viewModel.countdown.collectAsStateWithLifecycle()
    val zones by viewModel.zones.collectAsStateWithLifecycle()
    val autoBook by viewModel.autoBook.collectAsStateWithLifecycle()
    var recenter by rememberSaveable { mutableIntStateOf(0) }

    val lifecycle = LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(lifecycle) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) { viewModel.autoRefresh() }
    }
    LaunchedEffect(settings.showZones) { if (settings.showZones) viewModel.loadZones() }

    // Refusing notifications only hides the result while the app is closed.
    val askNotifications = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { viewModel.startAutoBook() }

    BottomSheetScaffold(
        topBar = {
            TopAppBar(
                title = { Text("Radar") },
                actions = {
                    if (loading) {
                        CircularProgressIndicator(Modifier.padding(12.dp).size(24.dp), strokeWidth = 2.dp)
                    } else {
                        IconButton(onClick = { viewModel.refreshLocation(); viewModel.refresh() }) {
                            Icon(Icons.Default.Refresh, contentDescription = "Rafraîchir")
                        }
                    }
                },
            )
        },
        sheetPeekHeight = 232.dp,
        sheetContent = {
            RadarSheet(
                radius = radius,
                onRadiusChange = viewModel::setRadius,
                onRadiusChangeFinished = viewModel::saveRadius,
                settings = settings,
                onFuelChange = viewModel::setFuel,
                onRefreshSecondsChange = viewModel::setRefreshSeconds,
                onShowZonesChange = viewModel::setShowZones,
                countdown = countdown,
                error = error,
                location = location,
                vehicles = inRadius,
                onSelect = onSelect,
                autoBook = autoBook,
                canBook = canBook,
                onSignIn = onSignIn,
                onStartAutoBook = {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                        askNotifications.launch(Manifest.permission.POST_NOTIFICATIONS)
                    } else {
                        viewModel.startAutoBook()
                    }
                },
                onStopAutoBook = viewModel::stopAutoBook,
                onDismissResult = viewModel::dismissAutoBookResult,
            )
        },
    ) { padding ->
        Box(Modifier.fillMaxSize().padding(padding)) {
            VehicleMap(
                center = location.point,
                radiusMeters = radius,
                vehicles = vehicles,
                zonesGeoJson = zones.takeIf { settings.showZones },
                // Also moves by itself once the real position is known.
                recenter = location.isReal to recenter,
                onVehicleClick = onSelect,
                modifier = Modifier.fillMaxSize(),
            )
            FloatingActionButton(
                onClick = { viewModel.refreshLocation(); recenter++ },
                modifier = Modifier.align(Alignment.TopEnd).padding(16.dp),
            ) {
                Icon(Icons.Default.MyLocation, contentDescription = "Ma position")
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun RadarSheet(
    radius: Float,
    onRadiusChange: (Float) -> Unit,
    onRadiusChangeFinished: () -> Unit,
    settings: Settings,
    onFuelChange: (FuelFilter) -> Unit,
    onRefreshSecondsChange: (Int) -> Unit,
    onShowZonesChange: (Boolean) -> Unit,
    countdown: Int?,
    error: String?,
    location: UserLocation,
    vehicles: List<VehicleWithDistance>,
    onSelect: (VehicleWithDistance) -> Unit,
    autoBook: AutoBookState,
    canBook: Boolean,
    onSignIn: () -> Unit,
    onStartAutoBook: () -> Unit,
    onStopAutoBook: () -> Unit,
    onDismissResult: () -> Unit,
) {
    LazyColumn(contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 16.dp)) {
        item {
            Text(
                "${vehicles.size} véhicule${if (vehicles.size > 1) "s" else ""} " +
                    "à moins de ${formatDistance(radius.toDouble())}",
                style = MaterialTheme.typography.titleLarge,
            )
            Slider(
                value = radius,
                onValueChange = { onRadiusChange((it / 100).roundToInt() * 100f) },
                onValueChangeFinished = onRadiusChangeFinished,
                valueRange = 100f..5000f,
            )
            AutoBookPanel(
                state = autoBook,
                radius = radius,
                canBook = canBook,
                hasLocation = location.isReal,
                onSignIn = onSignIn,
                onStart = onStartAutoBook,
                onStop = onStopAutoBook,
                onDismiss = onDismissResult,
            )
            error?.let {
                Text(
                    it,
                    color = MaterialTheme.colorScheme.error,
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.padding(top = 8.dp),
                )
            }
            Spacer(Modifier.padding(top = 8.dp))
            FuelFilterChips(settings.fuel, onFuelChange)

            Text(
                "Actualisation automatique" + (countdown?.let { " dans $it s" } ?: ""),
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.padding(top = 16.dp),
            )
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(0, 15, 30, 60, 90).forEach { seconds ->
                    FilterChip(
                        selected = settings.refreshSeconds == seconds,
                        onClick = { onRefreshSecondsChange(seconds) },
                        label = { Text(if (seconds == 0) "Non" else "$seconds s") },
                    )
                }
            }
            Row(
                Modifier
                    .fillMaxWidth()
                    .toggleable(settings.showZones, role = Role.Switch, onValueChange = onShowZonesChange)
                    .padding(vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    "Afficher les zones FLEX",
                    style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.weight(1f),
                )
                Switch(checked = settings.showZones, onCheckedChange = null)
            }
        }
        items(vehicles, key = { it.vehicle.carId }) { car ->
            Row(
                Modifier.fillMaxWidth().clickable { onSelect(car) }.padding(vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                FuelIcon(car.vehicle.isElectric, size = 24.dp)
                Spacer(Modifier.width(16.dp))
                Text(
                    car.vehicle.name,
                    style = MaterialTheme.typography.bodyLarge,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                Text(
                    formatDistance(car.distanceMeters),
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.primary,
                )
            }
        }
    }
}

@Composable
private fun AutoBookPanel(
    state: AutoBookState,
    radius: Float,
    canBook: Boolean,
    hasLocation: Boolean,
    onSignIn: () -> Unit,
    onStart: () -> Unit,
    onStop: () -> Unit,
    onDismiss: () -> Unit,
) {
    when (state) {
        is AutoBookState.Searching -> {
            Button(
                onClick = onStop,
                modifier = Modifier.fillMaxWidth(),
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.error,
                    contentColor = MaterialTheme.colorScheme.onError,
                ),
            ) { Text("Arrêter l'auto-réservation") }
            Hint(
                state.note ?: ("Recherche dans un rayon de " +
                    "${formatDistance(state.target.radiusMeters.toDouble())}, même écran éteint.")
            )
        }
        is AutoBookState.Booked -> Result(
            "Réservé : #${state.car.vehicle.carNo} ${state.car.vehicle.name}, " +
                "à ${formatDistance(state.car.distanceMeters)}",
            isError = false, onDismiss,
        )
        is AutoBookState.Failed -> Result(state.message, isError = true, onDismiss)
        AutoBookState.Idle -> if (canBook) {
            // Without a position the search would run around downtown Montreal.
            Button(onClick = onStart, enabled = hasLocation, modifier = Modifier.fillMaxWidth()) {
                Text("Réserver le premier véhicule trouvé")
            }
            Hint(
                if (hasLocation) "Autour de votre position actuelle, à moins de " +
                    "${formatDistance(radius.toDouble())}."
                else "Autorisez la localisation pour utiliser l'auto-réservation."
            )
        } else {
            Button(onClick = onSignIn, modifier = Modifier.fillMaxWidth()) {
                Text("Se connecter pour l'auto-réservation")
            }
        }
    }
}

@Composable
private fun Hint(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(top = 4.dp),
    )
}

@Composable
private fun Result(text: String, isError: Boolean, onDismiss: () -> Unit) {
    Card(
        colors = CardDefaults.cardColors(
            containerColor = if (isError) MaterialTheme.colorScheme.errorContainer
            else MaterialTheme.colorScheme.primaryContainer,
        ),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(Modifier.padding(start = 16.dp, top = 12.dp, end = 8.dp)) {
            Text(text, style = MaterialTheme.typography.bodyLarge)
            TextButton(onClick = onDismiss, modifier = Modifier.align(Alignment.End)) { Text("OK") }
        }
    }
}
