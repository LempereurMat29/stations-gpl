package com.gplroute.app.ui

import android.Manifest
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.gplroute.app.data.Place
import com.gplroute.app.data.PriceAge
import androidx.compose.ui.graphics.Color
import com.gplroute.app.data.StationOnRoute
import org.osmdroid.config.Configuration
import java.time.OffsetDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Configuration.getInstance().userAgentValue = packageName
        enableEdgeToEdge()
        setContent {
            MaterialTheme(colorScheme = if (androidx.compose.foundation.isSystemInDarkTheme()) darkColorScheme() else lightColorScheme()) {
                MainScreen()
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MainScreen(vm: MainViewModel = viewModel()) {
    val context = LocalContext.current
    var tab by remember { mutableIntStateOf(0) }
    val keyboard = LocalSoftwareKeyboardController.current
    val focus = LocalFocusManager.current
    fun hideKeyboard() { keyboard?.hide(); focus.clearFocus() }
    fun launchSearch() { hideKeyboard(); vm.search() }
    // Formulaire replié après une recherche réussie, pour laisser la place à la liste / carte.
    var formExpanded by remember { mutableStateOf(true) }
    LaunchedEffect(vm.searchCount) { if (vm.searchCount > 0) formExpanded = false }
    val permLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { granted -> if (granted.values.any { it }) vm.useMyPosition() }
    val tripPermLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { granted -> if (granted.values.any { it }) vm.startTrip() }
    // Permission pour la position en direct sur la carte (la carte se redessine ensuite).
    var mapPermTick by remember { mutableIntStateOf(0) }
    val mapPermLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { mapPermTick++ }

    Scaffold(topBar = {
        if (formExpanded || vm.routes.isEmpty()) TopAppBar(title = { Text("Stations GPL sur mon trajet") })
    }) { pad ->
        Column(Modifier.padding(pad).fillMaxSize()) {
            if (!formExpanded && vm.routes.isNotEmpty() && !vm.loading) {
                // Résumé compact de la recherche.
                Surface(tonalElevation = 2.dp, modifier = Modifier.fillMaxWidth()) {
                    Row(Modifier.padding(start = 16.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
                        verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            listOfNotNull(
                                vm.from.text.substringBefore(','),
                                vm.via.text.takeIf { it.isNotBlank() }?.substringBefore(','),
                                vm.to.text.substringBefore(','),
                            ).joinToString(" → ") + " · ${vm.radiusKm.toInt()} km",
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.weight(1f),
                        )
                        IconButton(onClick = vm::toggleFavorite) {
                            Text(if (vm.isFavorite()) "★" else "☆", style = MaterialTheme.typography.titleLarge,
                                color = MaterialTheme.colorScheme.primary)
                        }
                        TextButton(onClick = { formExpanded = true }) { Text("Modifier") }
                    }
                }
            } else
            Column(Modifier.padding(horizontal = 16.dp)) {
                if (vm.favorites.isNotEmpty()) {
                    Row(
                        Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        vm.favorites.forEach { f ->
                            InputChip(
                                selected = false,
                                onClick = { hideKeyboard(); vm.applyFavorite(f) },
                                label = { Text("★ " + f.label) },
                                trailingIcon = {
                                    Icon(Icons.Filled.Clear, contentDescription = "Supprimer ce favori",
                                        modifier = Modifier.size(18.dp).clickable { vm.removeFavorite(f) })
                                },
                            )
                        }
                    }
                }
                PlaceInput("Départ", vm.from, vm::onTextChanged, vm::select) {
                    IconButton(onClick = {
                        permLauncher.launch(arrayOf(
                            Manifest.permission.ACCESS_FINE_LOCATION,
                            Manifest.permission.ACCESS_COARSE_LOCATION,
                        ))
                    }) { Icon(Icons.Filled.LocationOn, contentDescription = "Ma position") }
                }
                PlaceInput("Étape (facultatif)", vm.via, vm::onTextChanged, vm::select) {
                    if (vm.via.text.isNotEmpty()) {
                        IconButton(onClick = vm::clearVia) {
                            Icon(Icons.Filled.Clear, contentDescription = "Retirer l'étape")
                        }
                    }
                }
                PlaceInput(
                    "Arrivée", vm.to, vm::onTextChanged,
                    onSelect = { f, p -> vm.select(f, p); hideKeyboard() },
                    imeAction = ImeAction.Search,
                    onImeDone = ::launchSearch,
                ) {
                    IconButton(onClick = vm::swap) {
                        Icon(Icons.Filled.Refresh, contentDescription = "Inverser départ et arrivée")
                    }
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("À moins de ${vm.radiusKm.toInt()} km du trajet", Modifier.width(170.dp))
                    Slider(
                        value = vm.radiusKm,
                        onValueChange = { vm.radiusKm = it },
                        onValueChangeFinished = vm::refilter,
                        valueRange = 1f..20f,
                        steps = 18,
                    )
                }
                Button(
                    onClick = ::launchSearch,
                    enabled = !vm.loading,
                    modifier = Modifier.fillMaxWidth(),
                ) { Text(if (vm.loading) "Recherche…" else "Chercher les stations GPL") }

                vm.status?.let {
                    Row(Modifier.padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                        CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                        Spacer(Modifier.width(8.dp)); Text(it)
                    }
                }
                vm.error?.let {
                    Text(it, color = MaterialTheme.colorScheme.error, modifier = Modifier
                        .padding(top = 8.dp).clickable { vm.clearError() })
                }
            }

            val route = vm.route
            if (route != null && !vm.loading) {
                val results = vm.results
                if (vm.routes.size > 1) {
                    Row(
                        Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 12.dp),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        vm.routes.forEachIndexed { i, r ->
                            val n = vm.foundPerRoute.getOrNull(i)?.size
                            FilterChip(
                                selected = i == vm.selectedRoute,
                                onClick = { vm.selectRoute(i) },
                                label = {
                                    Column(Modifier.padding(vertical = 2.dp)) {
                                        Text(r.label.ifEmpty { "Itinéraire ${i + 1}" }, fontWeight = FontWeight.Bold,
                                            style = MaterialTheme.typography.labelMedium)
                                        Text(
                                            "${"%.0f".format(r.distanceM / 1000)} km · ${formatDuration(r.durationS)}" +
                                                (if (n != null) " · $n GPL" else ""),
                                            style = MaterialTheme.typography.labelSmall,
                                        )
                                    }
                                },
                            )
                        }
                    }
                } else {
                    Text(
                        "Trajet ${"%.0f".format(route.distanceM / 1000)} km, ${formatDuration(route.durationS)} : " +
                            "${results.size} station${if (results.size > 1) "s" else ""} GPL",
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp),
                    )
                }
                Row(
                    Modifier.padding(horizontal = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    FilterChip(
                        selected = vm.tripActive,
                        onClick = {
                            if (vm.tripActive) vm.stopTrip() else {
                                val granted = androidx.core.content.ContextCompat.checkSelfPermission(
                                    context, Manifest.permission.ACCESS_FINE_LOCATION,
                                ) == android.content.pm.PackageManager.PERMISSION_GRANTED
                                if (granted) vm.startTrip() else tripPermLauncher.launch(arrayOf(
                                    Manifest.permission.ACCESS_FINE_LOCATION,
                                    Manifest.permission.ACCESS_COARSE_LOCATION,
                                ))
                            }
                        },
                        label = { Text(if (vm.tripActive) "En route ✓" else "Je suis en route") },
                    )
                    val info = when {
                        vm.tripActive && vm.offRoute -> "Hors de l'itinéraire choisi"
                        vm.tripActive && vm.currentAlongM == null -> "Recherche GPS…"
                        vm.tripActive -> "Stations déjà passées masquées"
                        vm.hiddenRuptures > 0 -> "${vm.hiddenRuptures} en rupture de GPL masquée${if (vm.hiddenRuptures > 1) "s" else ""}"
                        else -> null
                    }
                    info?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
                }
                TabRow(selectedTabIndex = tab) {
                    Tab(selected = tab == 0, onClick = { tab = 0 }, text = { Text("Liste") })
                    Tab(selected = tab == 1, onClick = {
                        tab = 1
                        val granted = androidx.core.content.ContextCompat.checkSelfPermission(
                            context, Manifest.permission.ACCESS_FINE_LOCATION,
                        ) == android.content.pm.PackageManager.PERMISSION_GRANTED
                        if (!granted) mapPermLauncher.launch(arrayOf(
                            Manifest.permission.ACCESS_FINE_LOCATION,
                            Manifest.permission.ACCESS_COARSE_LOCATION,
                        ))
                    }, text = { Text("Carte") })
                }
                if (tab == 0) {
                    Row(Modifier.padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(vm.sortMode == SortMode.ROUTE_ORDER, { vm.sortMode = SortMode.ROUTE_ORDER },
                            label = { Text("Ordre du trajet") })
                        FilterChip(vm.sortMode == SortMode.PRICE, { vm.sortMode = SortMode.PRICE },
                            label = { Text("Prix") })
                    }
                    LazyColumn(Modifier.fillMaxWidth().weight(1f)) {
                        items(results, key = { it.station.id + it.distanceFromStartM }) { s ->
                            StationRow(s, vm.stationNames[s.station.id], vm.remainingM(s), vm.passageTime(s)) { openNavigation(context, s, vm.stationNames[s.station.id]) }
                            HorizontalDivider()
                        }
                    }
                } else {
                    key(mapPermTick) {
                    StationMap(vm.routes, vm.selectedRoute, results, vm.stationNames, vm.mapStyle, { vm.mapStyle = it },
                        Modifier.fillMaxWidth().weight(1f))
                    }
                }
            }
        }
    }
}

@Composable
private fun PlaceInput(
    label: String,
    field: PlaceField,
    onText: (PlaceField, String) -> Unit,
    onSelect: (PlaceField, Place) -> Unit,
    imeAction: ImeAction = ImeAction.Next,
    onImeDone: () -> Unit = {},
    trailing: @Composable () -> Unit,
) {
    Column {
        OutlinedTextField(
            value = field.text,
            onValueChange = { onText(field, it) },
            label = { Text(label) },
            singleLine = true,
            trailingIcon = trailing,
            keyboardOptions = KeyboardOptions(imeAction = imeAction),
            keyboardActions = KeyboardActions(onSearch = { onImeDone() }, onDone = { onImeDone() }),
            modifier = Modifier.fillMaxWidth(),
        )
        if (field.suggestions.isNotEmpty()) {
            Card(Modifier.fillMaxWidth()) {
                field.suggestions.forEach { p ->
                    Text(p.label, Modifier.fillMaxWidth().clickable { onSelect(field, p) }.padding(12.dp))
                }
            }
        }
    }
}

@Composable
private fun StationRow(
    s: StationOnRoute,
    name: String?,
    remainingM: Double?,
    passage: java.time.LocalDateTime,
    onNavigate: () -> Unit,
) {
    val st = s.station
    val stale = PriceAge.isStale(st.gplUpdated)
    val hhmm = passage.format(DateTimeFormatter.ofPattern("HH'h'mm"))
    val open = if (st.automate24) null else st.hours?.isOpenAt(passage)
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onNavigate).padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            val where = if (remainingM != null) "dans ${formatKm(remainingM.coerceAtLeast(0.0))}"
                else "km ${"%.0f".format(s.distanceFromStartM / 1000)}"
            Text("$where · à ${formatKm(s.distanceToRouteM)} du trajet" + if (st.onHighway) " · autoroute" else "",
                style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
            name?.let { Text(it, fontWeight = FontWeight.Bold) }
            Text(st.address, fontWeight = if (name == null) FontWeight.SemiBold else FontWeight.Normal)
            Text("${st.postalCode} ${st.city}", style = MaterialTheme.typography.bodySmall)
            when {
                st.automate24 -> Text("Automate 24h/24 · passage vers $hhmm",
                    style = MaterialTheme.typography.bodySmall, color = OpenGreen)
                open == true -> Text("Ouvert à ton passage vers $hhmm",
                    style = MaterialTheme.typography.bodySmall, color = OpenGreen)
                open == false -> Text("Fermé à ton passage vers $hhmm",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error,
                    fontWeight = FontWeight.Bold)
                else -> Text("Horaires inconnus · passage vers $hhmm", style = MaterialTheme.typography.bodySmall)
            }
            st.gplUpdated?.let {
                Text(
                    (if (stale) "Prix ancien, du " else "Prix mis à jour le ") + formatDate(it),
                    style = MaterialTheme.typography.bodySmall,
                    color = if (stale) MaterialTheme.colorScheme.error else Color.Unspecified,
                )
            }
        }
        Text(
            st.gplPrice?.let { "%.3f €".format(Locale.FRANCE, it) } ?: "prix ?",
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold,
            color = if (stale) Color.Gray else Color.Unspecified,
        )
    }
}

private val OpenGreen = Color(0xFF2E7D32)

private fun openNavigation(context: android.content.Context, s: StationOnRoute, name: String?) {
    val p = s.station.position
    val uri = Uri.parse("geo:${p.lat},${p.lon}?q=${p.lat},${p.lon}(${Uri.encode("GPL " + (name ?: s.station.address))})")
    context.startActivity(Intent.createChooser(Intent(Intent.ACTION_VIEW, uri), "Aller à la station"))
}

private fun formatKm(m: Double) = if (m < 1000) "${(m / 10).toInt() * 10} m" else "%.1f km".format(Locale.FRANCE, m / 1000)

private fun formatDuration(s: Double): String {
    val min = (s / 60).toInt()
    return if (min < 60) "$min min" else "${min / 60} h ${"%02d".format(min % 60)}"
}

private fun formatDate(iso: String): String = runCatching {
    OffsetDateTime.parse(iso).format(DateTimeFormatter.ofPattern("dd/MM/yyyy à HH'h'mm"))
}.getOrElse { iso.take(10) }
