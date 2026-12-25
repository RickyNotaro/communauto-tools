package com.communauto.tools.ui.component

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ElectricCar
import androidx.compose.material.icons.filled.LocalGasStation
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.communauto.tools.data.model.FuelFilter
import com.communauto.tools.data.model.Vehicle
import com.communauto.tools.ui.theme.ElectricBlue
import com.communauto.tools.ui.theme.GasGreen

@Composable
fun FuelIcon(isElectric: Boolean, size: Dp, modifier: Modifier = Modifier) {
    Icon(
        if (isElectric) Icons.Default.ElectricCar else Icons.Default.LocalGasStation,
        contentDescription = if (isElectric) "Électrique" else "Essence",
        tint = if (isElectric) ElectricBlue else GasGreen,
        modifier = modifier.size(size),
    )
}

@Composable
fun FuelFilterChips(
    selected: FuelFilter,
    onSelect: (FuelFilter) -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(modifier, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        FuelFilter.entries.forEach { fuel ->
            FilterChip(
                selected = selected == fuel,
                onClick = { onSelect(fuel) },
                label = { Text(fuel.label) },
            )
        }
    }
}

/** Opens the user's maps app on the car. */
fun Context.openDirections(vehicle: Vehicle) {
    val position = "${vehicle.latitude},${vehicle.longitude}"
    val label = Uri.encode("#${vehicle.carNo} ${vehicle.name}")
    openExternally(Uri.parse("geo:$position?q=$position($label)"))
}

fun Context.openExternally(uri: Uri) {
    try {
        startActivity(Intent(Intent.ACTION_VIEW, uri).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    } catch (_: ActivityNotFoundException) {
        Toast.makeText(this, "Aucune application pour ouvrir ce lien", Toast.LENGTH_SHORT).show()
    }
}
