package com.communauto.tools.ui.screen

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.communauto.tools.BuildConfig
import com.communauto.tools.data.auth.AuthState

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AccountScreen(
    state: AuthState,
    signingOut: Boolean,
    onSignIn: () -> Unit,
    onSignOut: () -> Unit,
) {
    Scaffold(topBar = { TopAppBar(title = { Text("Compte") }) }) { padding ->
        Column(
            Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
        ) {
            when (state) {
                AuthState.Loading -> Unit
                is AuthState.SignedIn -> {
                    Status(
                        "Connecté",
                        "Client n° ${state.customerId}, région ${state.branch.label}. " +
                            "L'application renouvelle votre session toute seule.",
                    )
                    OutlinedButton(
                        onClick = onSignOut,
                        enabled = !signingOut,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(if (signingOut) "Déconnexion…" else "Se déconnecter")
                    }
                }
                is AuthState.Expired -> {
                    Status(
                        "Session expirée",
                        "Communauto demande de vous identifier de nouveau pour réserver.",
                    )
                    Button(onClick = onSignIn, modifier = Modifier.fillMaxWidth()) {
                        Text("Se reconnecter")
                    }
                    Spacer(Modifier.height(8.dp))
                    OutlinedButton(
                        onClick = onSignOut,
                        enabled = !signingOut,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text("Oublier ce compte")
                    }
                }
                AuthState.SignedOut -> {
                    Status(
                        "Non connecté",
                        "Vous pouvez consulter les véhicules sans compte. " +
                            "Connectez-vous pour réserver et utiliser l'auto-réservation.",
                    )
                    Button(onClick = onSignIn, modifier = Modifier.fillMaxWidth()) {
                        Text("Se connecter")
                    }
                }
            }
            Spacer(Modifier.height(32.dp))
            Text(
                "Communauto Tools ${BuildConfig.VERSION_NAME}. Application non officielle, " +
                    "sans lien avec Communauto. Votre mot de passe est saisi sur leur site " +
                    "et n'est jamais lu ni conservé ici.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun Status(title: String, text: String) {
    Text(title, style = MaterialTheme.typography.headlineMedium)
    Spacer(Modifier.height(4.dp))
    Text(
        text,
        style = MaterialTheme.typography.bodyLarge,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    Spacer(Modifier.height(24.dp))
}
