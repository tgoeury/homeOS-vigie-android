package io.github.tgoeury.vigie.ui.pairing

import android.app.Activity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.QrCodeScanner
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import com.google.android.gms.common.moduleinstall.ModuleInstall
import com.google.mlkit.vision.barcode.common.Barcode
import com.google.mlkit.vision.codescanner.GmsBarcodeScannerOptions
import com.google.mlkit.vision.codescanner.GmsBarcodeScanning
import io.github.tgoeury.vigie.data.LocalNetwork
import io.github.tgoeury.vigie.data.Session
import io.github.tgoeury.vigie.data.VigieException
import io.github.tgoeury.vigie.data.VigieRepository
import io.github.tgoeury.vigie.data.normalizeBaseUrl
import io.github.tgoeury.vigie.data.parsePairingLink
import io.github.tgoeury.vigie.ui.repositoryFactory
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class PairingState(val busy: Boolean = false, val error: String? = null)

class PairingViewModel(private val repository: VigieRepository) : ViewModel() {
    private val _state = MutableStateFlow(PairingState())
    val state: StateFlow<PairingState> = _state

    fun pair(url: String, token: String) {
        if (url.isBlank() || token.isBlank()) {
            _state.value = PairingState(error = "Renseignez l'adresse du serveur et le jeton.")
            return
        }
        connect(Session(normalizeBaseUrl(url), token.trim()))
    }

    fun pairWithLink(link: String) {
        val session = parsePairingLink(link)
        if (session == null) {
            _state.value = PairingState(error = "Ce QR code n'est pas un code d'appairage vigie.")
        } else {
            connect(session)
        }
    }

    fun fail(message: String) {
        _state.value = PairingState(error = message)
    }

    private fun connect(session: Session) {
        _state.value = PairingState(busy = true)
        viewModelScope.launch {
            try {
                repository.pair(session)
                _state.value = PairingState()
            } catch (e: VigieException) {
                _state.update { PairingState(error = e.message) }
            }
        }
    }
}

@Composable
fun PairingScreen(pendingLink: String?, onLinkConsumed: () -> Unit) {
    val model: PairingViewModel = viewModel(factory = repositoryFactory(::PairingViewModel))
    val state by model.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    var url by rememberSaveable { mutableStateOf("") }
    var token by rememberSaveable { mutableStateOf("") }
    var lanGranted by remember { mutableStateOf(LocalNetwork.granted(context)) }
    val askLan = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { lanGranted = it }

    // Lien vigie://pair ouvert depuis l'appareil photo ou un navigateur.
    LaunchedEffect(pendingLink, lanGranted) {
        if (pendingLink != null && lanGranted) {
            model.pairWithLink(pendingLink)
            onLinkConsumed()
        }
    }

    fun scan() {
        val options = GmsBarcodeScannerOptions.Builder().setBarcodeFormats(Barcode.FORMAT_QR_CODE).build()
        val scanner = GmsBarcodeScanning.getClient(context as Activity, options)
        // Le module de lecture est téléchargé par les services Google à la première utilisation.
        ModuleInstall.getClient(context)
        scanner.startScan()
            .addOnSuccessListener { code -> code.rawValue?.let(model::pairWithLink) }
            .addOnFailureListener { model.fail("Lecture du QR code impossible. Saisissez l'adresse et le jeton.") }
    }

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Text("Relier l'application", style = MaterialTheme.typography.headlineMedium)
        Text(
            "Dans la page web : Paramètres → Jetons d'accès, créez un jeton « Application ». " +
                "Un QR code s'affiche.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )

        if (!lanGranted) {
            Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer)) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Accès au réseau local", style = MaterialTheme.typography.titleMedium)
                    Text(
                        "Le serveur se trouve sur votre réseau domestique. Android demande votre accord " +
                            "avant de laisser une application y accéder ; sans lui, la connexion échoue.",
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    Button(onClick = { askLan.launch(LocalNetwork.PERMISSION) }) { Text("Autoriser") }
                }
            }
        }

        Button(onClick = ::scan, enabled = lanGranted && !state.busy, modifier = Modifier.fillMaxWidth()) {
            Icon(Icons.Outlined.QrCodeScanner, contentDescription = null)
            Text("  Scanner le QR code")
        }

        Text("Ou saisir à la main", style = MaterialTheme.typography.titleSmall)
        OutlinedTextField(
            value = url,
            onValueChange = { url = it },
            label = { Text("Adresse du serveur") },
            placeholder = { Text("192.168.1.10:8090") },
            singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
            modifier = Modifier.fillMaxWidth(),
        )
        OutlinedTextField(
            value = token,
            onValueChange = { token = it },
            label = { Text("Jeton d'accès") },
            singleLine = true,
            visualTransformation = PasswordVisualTransformation(),
            modifier = Modifier.fillMaxWidth(),
        )
        state.error?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium) }
        OutlinedButton(
            onClick = { model.pair(url, token) },
            enabled = lanGranted && !state.busy,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Text(if (state.busy) "Connexion…" else "Se connecter")
        }
    }
}
