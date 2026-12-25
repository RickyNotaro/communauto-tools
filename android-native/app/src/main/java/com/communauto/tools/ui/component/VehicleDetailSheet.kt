package com.communauto.tools.ui.component

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.communauto.tools.data.model.VehicleWithDistance
import com.communauto.tools.data.model.idleLabel
import com.communauto.tools.data.model.promotionLabel
import com.communauto.tools.util.formatDistance

/** What the main button of the sheet should offer. */
enum class BookingAccess { BOOK, SIGN_IN, ALREADY_BOOKED }

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun VehicleDetailSheet(
    vehicle: VehicleWithDistance,
    access: BookingAccess,
    busy: Boolean,
    onDismiss: () -> Unit,
    onBook: () -> Unit,
    onSignIn: () -> Unit,
) {
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
    ) {
        VehicleDetails(vehicle, access, busy, onBook, onSignIn)
    }
}

@Composable
fun VehicleDetails(
    vehicle: VehicleWithDistance,
    access: BookingAccess,
    busy: Boolean,
    onBook: () -> Unit,
    onSignIn: () -> Unit,
) {
    val v = vehicle.vehicle
    val context = LocalContext.current

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 24.dp, end = 24.dp, bottom = 24.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            FuelIcon(v.isElectric, size = 40.dp)
            Spacer(Modifier.width(16.dp))
            Column {
                Text(v.name, style = MaterialTheme.typography.headlineMedium)
                Text(
                    "#${v.carNo}",
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }

        Spacer(Modifier.height(16.dp))

        DetailRow("Distance", formatDistance(vehicle.distanceMeters))
        v.carPlate?.let { DetailRow("Plaque", it) }
        v.carColor?.let { DetailRow("Couleur", it) }
        DetailRow("Places", "${v.carSeatNb}")
        v.energyLevel?.let { DetailRow("Batterie", "$it %") }
        v.idleLabel()?.let { DetailRow("Statut", it) }
        v.promotionLabel()?.let { DetailRow("Tarif", it) }

        Spacer(Modifier.height(20.dp))

        when (access) {
            BookingAccess.BOOK -> Button(
                onClick = onBook,
                enabled = !busy && v.isAvailable,
                modifier = Modifier.fillMaxWidth(),
            ) {
                if (busy) {
                    CircularProgressIndicator(
                        Modifier.size(18.dp), color = LocalContentColor.current, strokeWidth = 2.dp,
                    )
                    Spacer(Modifier.width(8.dp))
                }
                Text(
                    when {
                        busy -> "Réservation…"
                        v.isAvailable -> "Réserver"
                        else -> "Non disponible"
                    }
                )
            }
            BookingAccess.SIGN_IN -> Button(onClick = onSignIn, modifier = Modifier.fillMaxWidth()) {
                Text("Se connecter pour réserver")
            }
            BookingAccess.ALREADY_BOOKED -> Button(
                onClick = {}, enabled = false, modifier = Modifier.fillMaxWidth(),
            ) {
                Text("Vous avez déjà une réservation")
            }
        }
        Spacer(Modifier.height(8.dp))
        OutlinedButton(
            onClick = { context.openDirections(v) },
            modifier = Modifier.fillMaxWidth(),
        ) {
            Text("Itinéraire")
        }
    }
}

@Composable
private fun DetailRow(label: String, value: String) {
    Row(Modifier.fillMaxWidth().padding(vertical = 6.dp)) {
        Text(
            label,
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.width(104.dp),
        )
        Text(value, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium)
    }
}
