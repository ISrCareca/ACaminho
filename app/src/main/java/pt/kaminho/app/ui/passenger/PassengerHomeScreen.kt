package pt.kaminho.app.ui.passenger

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import coil.compose.AsyncImage
import java.util.Locale
import pt.kaminho.app.data.model.TripStatus
import pt.kaminho.app.data.model.UserRole
import pt.kaminho.app.data.model.User
import pt.kaminho.app.ui.components.ConfirmDialog
import pt.kaminho.app.ui.components.HomeScaffold
import pt.kaminho.app.ui.components.PendingAction
import pt.kaminho.app.ui.components.TripRatingCard
import pt.kaminho.app.ui.map.TripMap
import pt.kaminho.app.viewmodel.PassengerViewModel
import pt.kaminho.app.viewmodel.TripRatingViewModel

private val PT = Locale("pt", "PT")

private fun formatEuro(value: Double): String = String.format(PT, "%.2f €", value)

@Composable
fun PassengerHomeScreen(
    user: User,
    onLogout: () -> Unit,
    viewModel: PassengerViewModel = viewModel(factory = PassengerViewModel.Factory)
) {

    val state by viewModel.state
        .collectAsStateWithLifecycle()

    val ratingViewModel: TripRatingViewModel = viewModel()

    val context = LocalContext.current
    val locationPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { result ->
        if (result.values.any { granted -> granted }) {
            viewModel.useCurrentLocation()
        } else {
            viewModel.onLocationPermissionDenied()
        }
    }

    LaunchedEffect(user.id) { viewModel.load(user.id) }
    val ratingState by ratingViewModel.state.collectAsStateWithLifecycle()

    val currentTrip = state.currentTrip
    LaunchedEffect(currentTrip?.id, currentTrip?.status, user.id) {
        if (currentTrip != null &&
            currentTrip.status == TripStatus.COMPLETED &&
            currentTrip.id.isNotBlank()
        ) {
            ratingViewModel.loadTripRating(
                tripId = currentTrip.id,
                raterId = user.id,
                raterRole = UserRole.PASSENGER
            )
        }
    }

    var pendingAction by remember { mutableStateOf<PendingAction?>(null) }
    pendingAction?.let { action ->
        ConfirmDialog(action = action, onDismiss = { pendingAction = null })
    }

    val hasActiveTrip = state.hasActiveTrip

    val formLocked = hasActiveTrip || state.busy

    val canCalculate =
        state.pickupText.isNotBlank() &&
            state.destinationText.isNotBlank() &&
            !state.calculating &&
            !formLocked

    val canRequest =
        state.estimate != null &&
            !state.calculating &&
            !formLocked

    // Com uma viagem ativa o mapa mostra essa viagem; caso contrário, o que está a ser planeado.
    val mapPickup = if (hasActiveTrip) currentTrip?.origin else state.pickup
    val mapDestination = if (hasActiveTrip) currentTrip?.destination else state.destination
    val mapPath = if (hasActiveTrip) state.tripPath else state.estimate?.path.orEmpty()

    HomeScaffold(
        title = "ACaminho",
        onLogout = onLogout
    ) {

        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {

            Column {
                Text(
                    text = "Olá, ${user.name}",
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.Bold
                )

                Text(
                    text = "Para onde vamos?",
                    style = MaterialTheme.typography.bodyMedium
                )
            }

            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(240.dp),
                shape = RoundedCornerShape(18.dp)
            ) {
                TripMap(
                    pickup = mapPickup,
                    destination = mapDestination,
                    path = mapPath,
                    modifier = Modifier.fillMaxSize()
                )
            }

            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(18.dp)
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp)
                ) {
                    Text(
                        text = "Nova viagem",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )

                    Spacer(modifier = Modifier.height(12.dp))

                    OutlinedTextField(
                        value = state.pickupText,
                        onValueChange = viewModel::onPickupTextChange,
                        label = { Text("Local de recolha") },
                        placeholder = { Text("Ex.: Rua da Constituição, Porto") },
                        singleLine = true,
                        enabled = !formLocked,
                        isError = state.pickupError != null,
                        supportingText = state.pickupError?.let { message -> { Text(message) } },
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next),
                        modifier = Modifier.fillMaxWidth()
                    )

                    TextButton(
                        onClick = {
                            val granted = listOf(
                                Manifest.permission.ACCESS_FINE_LOCATION,
                                Manifest.permission.ACCESS_COARSE_LOCATION
                            ).any { permission ->
                                ContextCompat.checkSelfPermission(context, permission) ==
                                    PackageManager.PERMISSION_GRANTED
                            }

                            if (granted) {
                                viewModel.useCurrentLocation()
                            } else {
                                locationPermissionLauncher.launch(
                                    arrayOf(
                                        Manifest.permission.ACCESS_FINE_LOCATION,
                                        Manifest.permission.ACCESS_COARSE_LOCATION
                                    )
                                )
                            }
                        },
                        enabled = !formLocked && !state.locating
                    ) {
                        Text(
                            text = if (state.locating) {
                                "A localizar..."
                            } else {
                                "Usar a minha localização"
                            }
                        )
                    }

                    Spacer(modifier = Modifier.height(4.dp))

                    OutlinedTextField(
                        value = state.destinationText,
                        onValueChange = viewModel::onDestinationTextChange,
                        label = { Text("Destino") },
                        placeholder = { Text("Ex.: Avenida da Boavista, Porto") },
                        singleLine = true,
                        enabled = !formLocked,
                        isError = state.destinationError != null,
                        supportingText = state.destinationError?.let { message -> { Text(message) } },
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                        keyboardActions = KeyboardActions(
                            onSearch = { if (canCalculate) viewModel.calculateEstimate() }
                        ),
                        modifier = Modifier.fillMaxWidth()
                    )

                    Spacer(modifier = Modifier.height(14.dp))

                    val estimate = state.estimate
                    val pickupPlace = state.pickup
                    val destinationPlace = state.destination

                    if (estimate == null || pickupPlace == null || destinationPlace == null) {
                        Button(
                            onClick = viewModel::calculateEstimate,
                            enabled = canCalculate,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = if (state.calculating) {
                                    "A calcular..."
                                } else {
                                    "Calcular estimativa"
                                }
                            )
                        }
                    } else {
                        Text(
                            text = "Preço estimado",
                            style = MaterialTheme.typography.bodySmall,
                            fontWeight = FontWeight.Bold
                        )

                        Text(
                            text = formatEuro(estimate.price),
                            style = MaterialTheme.typography.headlineMedium,
                            fontWeight = FontWeight.Bold
                        )

                        Spacer(modifier = Modifier.height(4.dp))

                        Text(
                            text = String.format(
                                PT,
                                "≈ %.1f km · ≈ %d min",
                                estimate.route.distanceKm,
                                estimate.route.durationMin
                            ),
                            style = MaterialTheme.typography.bodyMedium
                        )

                        Text(
                            text = if (estimate.byRoad) {
                                "Percurso por estrada"
                            } else {
                                "Sem serviço de rotas: distância aproximada"
                            },
                            style = MaterialTheme.typography.bodySmall
                        )

                        Spacer(modifier = Modifier.height(8.dp))

                        Text(
                            text = "De: ${pickupPlace.name}",
                            style = MaterialTheme.typography.bodySmall
                        )

                        Text(
                            text = "Para: ${destinationPlace.name}",
                            style = MaterialTheme.typography.bodySmall
                        )

                        Spacer(modifier = Modifier.height(8.dp))

                        Text(
                            text = "É uma estimativa. O preço final pode variar com o trânsito e o percurso feito.",
                            style = MaterialTheme.typography.bodySmall
                        )

                        Spacer(modifier = Modifier.height(14.dp))

                        Button(
                            onClick = {
                                pendingAction = PendingAction(
                                    title = "Pedir viagem?",
                                    message = "Vais pedir uma viagem por ${formatEuro(estimate.price)} (estimativa).",
                                    confirmLabel = "Pedir",
                                    onConfirm = { viewModel.requestTrip(user.id) }
                                )
                            },
                            enabled = canRequest,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = if (state.busy) {
                                    "A pedir viagem..."
                                } else {
                                    "Pedir viagem"
                                }
                            )
                        }
                    }
                }
            }

            state.currentTrip?.let { trip ->
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(18.dp)
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp)
                    ) {
                        val title = when (trip.status) {
                            TripStatus.REQUESTED -> "A procurar motorista"
                            TripStatus.ACCEPTED -> "Motorista encontrado"
                            TripStatus.DRIVER_ARRIVED -> "Motorista chegou"
                            TripStatus.IN_PROGRESS -> "Viagem em curso"
                            TripStatus.COMPLETED -> "Viagem concluída"
                            TripStatus.CANCELLED -> "Viagem cancelada"
                        }

                        Text(
                            text = title,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold
                        )

                        Spacer(modifier = Modifier.height(8.dp))

                        Text(
                            text = "Recolha: ${trip.origin.name}",
                            style = MaterialTheme.typography.bodyMedium
                        )

                        Spacer(modifier = Modifier.height(4.dp))

                        Text(
                            text = "Destino: ${trip.destination.name}",
                            style = MaterialTheme.typography.bodyMedium
                        )

                        if (trip.estimatedPrice > 0.0) {
                            Spacer(modifier = Modifier.height(4.dp))

                            Text(
                                text = "Preço estimado: ${formatEuro(trip.estimatedPrice)}",
                                style = MaterialTheme.typography.bodyMedium
                            )
                        }

                        Spacer(modifier = Modifier.height(12.dp))

                        when (trip.status) {
                            TripStatus.REQUESTED -> {
                                Text(
                                    text = "A procurar um motorista para a tua viagem...",
                                    style = MaterialTheme.typography.bodyMedium
                                )
                            }

                            TripStatus.ACCEPTED,
                            TripStatus.DRIVER_ARRIVED,
                            TripStatus.IN_PROGRESS,
                            TripStatus.COMPLETED -> {
                                Text(
                                    text = when (trip.status) {
                                        TripStatus.ACCEPTED -> "Um motorista aceitou a tua viagem."
                                        TripStatus.DRIVER_ARRIVED -> "O motorista chegou ao local de recolha."
                                        TripStatus.IN_PROGRESS -> "A tua viagem está em curso."
                                        TripStatus.COMPLETED -> "A viagem foi concluída."
                                        else -> ""
                                    },
                                    style = MaterialTheme.typography.bodyMedium
                                )

                                Spacer(modifier = Modifier.height(16.dp))

                                Text(
                                    text = "Motorista",
                                    style = MaterialTheme.typography.bodySmall,
                                    fontWeight = FontWeight.Bold
                                )

                                Spacer(modifier = Modifier.height(4.dp))

                                Text(
                                    text = state.driverName ?: "A carregar informação do motorista...",
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold
                                )

                                Spacer(modifier = Modifier.height(8.dp))

                                Text(
                                    text = if (state.driverRating != null && state.driverRating!! > 0.0) {
                                        "Avaliação: %.1f ★".format(state.driverRating)
                                    } else {
                                        "Sem avaliações"
                                    },
                                    style = MaterialTheme.typography.bodyMedium
                                )

                                Spacer(modifier = Modifier.height(8.dp))

                                Text(
                                    text = state.vehicleName ?: "Veículo não definido",
                                    style = MaterialTheme.typography.bodyMedium
                                )

                                Spacer(modifier = Modifier.height(4.dp))

                                Text(
                                    text = state.vehiclePlate?.let { "Matrícula: $it" }
                                        ?: "Matrícula não definida",
                                    style = MaterialTheme.typography.bodyMedium
                                )

                                Spacer(modifier = Modifier.height(12.dp))

                                val vehiclePhotoUrl = state.vehiclePhotoUrl?.trim()
                                if (!vehiclePhotoUrl.isNullOrBlank()) {
                                    AsyncImage(
                                        model = vehiclePhotoUrl,
                                        contentDescription = "Fotografia do veículo do motorista",
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height(180.dp)
                                            .clip(RoundedCornerShape(12.dp)),
                                        contentScale = ContentScale.Crop
                                    )
                                } else {
                                    Text(
                                        text = "Fotografia do veículo não definida",
                                        style = MaterialTheme.typography.bodySmall
                                    )
                                }

                                Spacer(modifier = Modifier.height(16.dp))

                                Text(
                                    text = when (trip.status) {
                                        TripStatus.ACCEPTED -> "Estado: A caminho do local de recolha"
                                        TripStatus.DRIVER_ARRIVED -> "Estado: Motorista chegou"
                                        TripStatus.IN_PROGRESS -> "Estado: Viagem em curso"
                                        TripStatus.COMPLETED -> "Estado: Viagem concluída"
                                        else -> ""
                                    },
                                    style = MaterialTheme.typography.bodySmall,
                                    fontWeight = FontWeight.Bold
                                )
                            }

                            TripStatus.CANCELLED -> {
                                Text(
                                    text = "A viagem foi cancelada.",
                                    style = MaterialTheme.typography.bodyMedium
                                )
                            }
                        }

                        if (state.canCancel) {
                            Spacer(modifier = Modifier.height(12.dp))
                            Button(
                                onClick = {
                                    pendingAction = PendingAction(
                                        title = "Cancelar viagem?",
                                        message = "O pedido deixa de estar visível para os motoristas.",
                                        confirmLabel = "Cancelar viagem",
                                        onConfirm = { viewModel.cancelCurrentTrip(user.id) }
                                    )
                                },
                                enabled = !state.busy,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text(if (state.busy) "A cancelar..." else "Cancelar viagem")
                            }
                        }
                    }
                }
            }

            if (state.currentTrip?.status == TripStatus.COMPLETED) {
                TripRatingCard(
                    title = "Avalia o motorista",
                    loading = ratingState.loading,
                    submitting = ratingState.submitting,
                    existingScore = ratingState.existingScore,
                    selectedScore = ratingState.selectedScore,
                    message = ratingState.message,
                    error = ratingState.error,
                    onSelectScore = ratingViewModel::selectScore,
                    onSubmit = ratingViewModel::submitSelectedRating
                )
            }

            state.error?.let { error ->
                Text(
                    text = error,
                    color = MaterialTheme.colorScheme.error,
                    style = MaterialTheme.typography.bodySmall
                )
            }
        }
    }
}
