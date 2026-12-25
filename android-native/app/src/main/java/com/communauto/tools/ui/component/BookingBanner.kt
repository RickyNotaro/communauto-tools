package com.communauto.tools.ui.component

import android.text.format.DateFormat
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.communauto.tools.data.model.Booking
import java.util.Date

/** The current booking, visible from every screen. */
@Composable
fun BookingBanner(booking: Booking, busy: Boolean, onCancel: () -> Unit) {
    val context = LocalContext.current
    var confirming by rememberSaveable { mutableStateOf(false) }

    Surface(color = MaterialTheme.colorScheme.primaryContainer) {
        Row(
            Modifier.fillMaxWidth().padding(start = 16.dp, end = 8.dp, top = 8.dp, bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Text(
                    booking.bookedAt?.let {
                        "Réservé à ${DateFormat.getTimeFormat(context).format(Date(it))}"
                    } ?: "Réservation en cours",
                    style = MaterialTheme.typography.labelLarge,
                )
                Text(
                    booking.vehicle?.let { "#${it.carNo} ${it.name}" } ?: "Véhicule réservé",
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            booking.vehicle?.let { vehicle ->
                TextButton(onClick = { context.openDirections(vehicle) }) { Text("Itinéraire") }
            }
            TextButton(onClick = { confirming = true }, enabled = !busy) { Text("Annuler") }
        }
    }

    if (confirming) {
        AlertDialog(
            onDismissRequest = { confirming = false },
            title = { Text("Annuler la réservation ?") },
            text = { Text("Le véhicule redeviendra disponible pour les autres abonnés.") },
            confirmButton = {
                TextButton(onClick = { confirming = false; onCancel() }) {
                    Text("Annuler la réservation")
                }
            },
            dismissButton = {
                TextButton(onClick = { confirming = false }) { Text("Garder") }
            },
        )
    }
}
