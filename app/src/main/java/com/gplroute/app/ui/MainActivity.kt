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
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.*
import androidx.compose.foundation.shape.RoundedCornerShape
import com.gplroute.app.data.PriceTier
import com.gplroute.app.data.PriceTiers
import com.gplroute.app.data.BrandStyle
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.gplroute.app.data.Place
import com.gplroute.app.data.Fuel
import com.gplroute.app.data.SavedPlace
import androidx.compose.foundation.combinedClickable
import androidx.compose.ui.focus.onFocusChanged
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
            AppTheme {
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
    val aroundPermLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { granted -> if (granted.values.any { it }) vm.searchAroundMe() }
    fun hasLocation() = androidx.core.content.ContextCompat.checkSelfPermission(
        context, Manifest.permission.ACCESS_FINE_LOCATION,
    ) == android.content.pm.PackageManager.PERMISSION_GRANTED
    // Lieu à enregistrer (ouvre le choix du nom).
    var placeToSave by remember { mutableStateOf<Place?>(null) }
    placeToSave?.let { p ->
        SavePlaceDialog(p, onSave = { name -> vm.savePlace(name, p); placeToSave = null }) { placeToSave = null }
    }
    vm.reporting?.let { r ->
        ReportPositionDialog(r, vm.stationNames[r.station.id], onCancel = vm::cancelReport) { p ->
            vm.reportPosition(p)?.let { url ->
                runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) }
            }
        }
        return
    }
    // Station choisie pour la navigation (ouvre le choix Google Maps / Waze / autre).
    var navTarget by remember { mutableStateOf<StationOnRoute?>(null) }
    var preview by remember { mutableStateOf<Pair<StationOnRoute, PriceTier?>?>(null) }
    preview?.let { (t, tier) ->
        ModalBottomSheet(onDismissRequest = { preview = null }) {
            StationPreview(
                t, vm.stationNames[t.station.id], vm.logoFor(t.station.id), tier, vm.passageTime(t), vm.seenDate(t.station),
                onGo = { preview = null; navTarget = t },
                onConfirm = { vm.confirmPrice(t.station) },
                onReport = { preview = null; vm.startReport(t) },
            )
        }
    }
    navTarget?.let { t ->
        NavigationDialog(t, vm.stationNames[t.station.id], vm.destination) { navTarget = null }
    }
    val explorePermLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { vm.initExplore() }
    val tripPermLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { granted -> if (granted.values.any { it }) vm.startTrip() }
    // Permission pour la position en direct sur la carte (la carte se redessine ensuite).
    var mapPermTick by remember { mutableIntStateOf(0) }
    val mapPermLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { mapPermTick++ }

    val holiday = remember { com.gplroute.app.data.Holidays.at(java.time.LocalDate.now()) }
    Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
    holiday?.let { FestiveBackground(it) }
    Scaffold(containerColor = Color.Transparent, contentColor = MaterialTheme.colorScheme.onBackground, topBar = {
        if (formExpanded || vm.searchCount == 0) CenterAlignedTopAppBar(
            title = { Text((holiday?.symbols?.first() ?: "⛽") + " Stations ${vm.fuel.label}") },
            colors = TopAppBarDefaults.centerAlignedTopAppBarColors(
                containerColor = MaterialTheme.colorScheme.primary,
                titleContentColor = MaterialTheme.colorScheme.onPrimary,
            ),
        )
    }) { pad ->
        Column(Modifier.padding(pad).fillMaxSize()) {
            vm.update?.let { up ->
                Surface(
                    color = MaterialTheme.colorScheme.secondaryContainer,
                    contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Row(Modifier.padding(start = 16.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
                        verticalAlignment = Alignment.CenterVertically) {
                        Text("🆕 Version ${up.version} disponible", fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                        TextButton(onClick = {
                            runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(up.downloadUrl))) }
                        }) { Text("Télécharger") }
                        TextButton(onClick = vm::dismissUpdate) { Text("Plus tard") }
                    }
                }
            }
            if (!formExpanded && vm.searchCount > 0 && !vm.loading) {
                // Résumé compact de la recherche.
                Surface(
                    color = MaterialTheme.colorScheme.primary,
                    contentColor = MaterialTheme.colorScheme.onPrimary,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Row(Modifier.padding(start = 16.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
                        verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            if (vm.aroundMe) "Autour de moi · ${vm.fuel.label} · ${vm.results.size} stations" else listOfNotNull(
                                vm.from.text.substringBefore(','),
                                vm.via.text.takeIf { it.isNotBlank() }?.substringBefore(','),
                                vm.to.text.substringBefore(','),
                            ).joinToString(" → ") + " · ${vm.fuel.label} · ${vm.radiusKm.toInt()} km",
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.weight(1f),
                        )
                        if (!vm.aroundMe) IconButton(onClick = vm::toggleFavorite) {
                            Text(if (vm.isFavorite()) "★" else "☆", style = MaterialTheme.typography.titleLarge,
                                color = if (vm.isFavorite()) Brand.Orange else MaterialTheme.colorScheme.onPrimary)
                        }
                        TextButton(
                            onClick = { formExpanded = true },
                            colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.onPrimary),
                        ) { Text("Modifier") }
                    }
                }
            } else
            Column(
                Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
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
                                leadingIcon = {
                                    Text("⇄", fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.clickable { hideKeyboard(); vm.applyFavorite(f, reversed = true) }
                                            .padding(horizontal = 2.dp))
                                },
                                trailingIcon = {
                                    Icon(Icons.Filled.Clear, contentDescription = "Supprimer ce favori",
                                        modifier = Modifier.size(18.dp).clickable { vm.removeFavorite(f) })
                                },
                            )
                        }
                    }
                }
                holiday?.let {
                    Text(
                        it.symbols.take(2).joinToString("") + " " + it.greeting,
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.fillMaxWidth(),
                        textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                    )
                }
                Row(
                    Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Fuel.entries.forEach { f ->
                        FilterChip(
                            selected = vm.fuel == f,
                            onClick = { vm.changeFuel(f) },
                            label = { Text(f.label, fontWeight = if (vm.fuel == f) FontWeight.Bold else FontWeight.Normal) },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = MaterialTheme.colorScheme.primary,
                                selectedLabelColor = MaterialTheme.colorScheme.onPrimary,
                            ),
                        )
                    }
                }
                PlaceInput("Départ", vm.from, vm::onTextChanged, vm::select,
                    saved = vm.savedPlaces, onSaveRequest = { placeToSave = it }, onDeleteSaved = vm::deletePlace) {
                    IconButton(onClick = {
                        permLauncher.launch(arrayOf(
                            Manifest.permission.ACCESS_FINE_LOCATION,
                            Manifest.permission.ACCESS_COARSE_LOCATION,
                        ))
                    }) { Icon(Icons.Filled.LocationOn, contentDescription = "Ma position") }
                }
                PlaceInput(
                    "Arrivée", vm.to, vm::onTextChanged,
                    onSelect = { f, p -> vm.select(f, p); hideKeyboard() },
                    imeAction = ImeAction.Search,
                    onImeDone = ::launchSearch,
                    saved = vm.savedPlaces, onSaveRequest = { placeToSave = it }, onDeleteSaved = vm::deletePlace,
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
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Switch(checked = vm.fuelEnabled, onCheckedChange = vm::enableFuel)
                    Spacer(Modifier.width(8.dp))
                    Text("Calculer mon autonomie")
                }
                if (vm.fuelEnabled) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(
                            value = vm.tankText, onValueChange = vm::setTank,
                            label = { Text("Réservoir (L)") }, singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal, imeAction = ImeAction.Next),
                            modifier = Modifier.weight(1f),
                        )
                        OutlinedTextField(
                            value = vm.consoText, onValueChange = vm::setConso,
                            label = { Text("Conso (L/100)") }, singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal, imeAction = ImeAction.Done),
                            keyboardActions = KeyboardActions(onDone = { hideKeyboard() }),
                            modifier = Modifier.weight(1f),
                        )
                    }
                    val fs = vm.fuelSettings
                    // Jauge en huitièmes : de 0 (vide) à 1 (plein), 8 crans.
                    val eighths = Math.round(vm.levelPct / 12.5f)
                    Text("Niveau : " + when (eighths) { 0 -> "vide"; 8 -> "plein"; else -> "$eighths/8" } +
                        (fs?.let { " (${(it.startRangeM / 1000).toInt()} km)" } ?: ""),
                        style = MaterialTheme.typography.bodyMedium)
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        JerryCan(Modifier.size(30.dp).padding(bottom = 14.dp))
                        Spacer(Modifier.width(8.dp))
                        Column(Modifier.width(200.dp)) {
                            Slider(
                                value = eighths / 8f,
                                onValueChange = { vm.setLevel(Math.round(it * 8) * 12.5f) },
                                valueRange = 0f..1f,
                                steps = 7,
                            )
                            Box(Modifier.fillMaxWidth().padding(horizontal = 6.dp)) {
                                Text("0", style = MaterialTheme.typography.labelMedium, modifier = Modifier.align(Alignment.CenterStart))
                                Text("1/2", style = MaterialTheme.typography.labelMedium, modifier = Modifier.align(Alignment.Center))
                                Text("1", style = MaterialTheme.typography.labelMedium, modifier = Modifier.align(Alignment.CenterEnd))
                            }
                        }
                    }
                }
                Button(
                    onClick = ::launchSearch,
                    enabled = !vm.loading,
                    shape = MaterialTheme.shapes.medium,
                    contentPadding = PaddingValues(vertical = 14.dp),
                    modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
                ) { Text(if (vm.loading) "Recherche…" else "Chercher les stations ${vm.fuel.label}") }
                vm.status?.let {
                    Surface(Modifier.padding(top = 8.dp), shape = MaterialTheme.shapes.large, shadowElevation = 2.dp, color = androidx.compose.ui.graphics.Color.White, contentColor = androidx.compose.ui.graphics.Color(0xFF1A1A1A)) {
                        Row(Modifier.padding(horizontal = 12.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                            CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                            Spacer(Modifier.width(8.dp)); Text(it)
                        }
                    }
                }
                vm.error?.let {
                    Text(it, color = MaterialTheme.colorScheme.error, modifier = Modifier
                        .padding(top = 8.dp).clickable { vm.clearError() })
                }
            }

            if (vm.routes.isEmpty() && !vm.aroundMe) {
                // Carte libre : se déplacer puis « Actualiser cette zone ».
                LaunchedEffect(Unit) {
                    if (!hasLocation()) explorePermLauncher.launch(arrayOf(
                        Manifest.permission.ACCESS_FINE_LOCATION,
                        Manifest.permission.ACCESS_COARSE_LOCATION,
                    )) else vm.initExplore()
                }
                val start = vm.exploreStart
                if (start == null) {
                    // Au démarrage : recherche de la position avant d'afficher la carte.
                    Box(Modifier.fillMaxWidth().weight(1f), contentAlignment = Alignment.Center) {
                        Surface(shape = MaterialTheme.shapes.large, shadowElevation = 4.dp, color = androidx.compose.ui.graphics.Color.White, contentColor = androidx.compose.ui.graphics.Color(0xFF1A1A1A)) {
                            Column(Modifier.padding(horizontal = 24.dp, vertical = 16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                                CircularProgressIndicator()
                                Spacer(Modifier.height(12.dp))
                                Text("Chargement de la carte…", style = MaterialTheme.typography.bodyMedium)
                            }
                        }
                    }
                }
                if (start != null) {
                    // Même ordre que pour un trajet : Liste puis Carte (la carte reste affichée au départ).
                    var exploreTab by remember { mutableIntStateOf(1) }
                    var byPrice by remember { mutableStateOf(true) }
                    TabRow(selectedTabIndex = exploreTab) {
                        Tab(selected = exploreTab == 0, onClick = { hideKeyboard(); exploreTab = 0 },
                            text = { Text("Liste (${vm.exploreStations.size})") })
                        Tab(selected = exploreTab == 1, onClick = { exploreTab = 1 }, text = { Text("Carte") })
                    }
                    // La carte reste en place sous la liste, pour garder la zone affichée.
                    Box(Modifier.fillMaxWidth().weight(1f)) {
                        StationMap(
                            emptyList(), 0, vm.exploreStations, vm.stationNames, vm.mapStyle, { vm.mapStyle = it },
                            0, { preview = it to tierOf(vm.exploreStations, it) },
                            Modifier.fillMaxSize(),
                            explore = ExploreOptions(start.first, start.second) { n, so, e, w -> vm.exploreArea(n, so, e, w) },
                        )
                        if (vm.loading) {
                            // Chargement des stations de la zone.
                            Surface(
                                shape = MaterialTheme.shapes.large,
                                shadowElevation = 4.dp, color = androidx.compose.ui.graphics.Color.White, contentColor = androidx.compose.ui.graphics.Color(0xFF1A1A1A),
                                modifier = Modifier.align(Alignment.Center),
                            ) {
                                Row(Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically) {
                                    CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
                                    Spacer(Modifier.width(10.dp))
                                    Text("Chargement des stations…")
                                }
                            }
                        }
                        if (exploreTab == 0) {
                            val list = if (byPrice) vm.exploreStations.sortedBy { it.station.price ?: Double.MAX_VALUE }
                                else vm.exploreStations
                            val cheapest = list.mapNotNull { it.station.price }.minOrNull()
                            Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
                                Row(Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    FilterChip(byPrice, { byPrice = true }, label = { Text("Prix") })
                                    FilterChip(!byPrice, { byPrice = false },
                                        label = { Text(if (vm.exploreFromMe) "Distance de moi" else "Distance") })
                                }
                                if (list.isEmpty()) Text(
                                    "Déplace la carte puis appuie sur « Actualiser cette zone ».",
                                    style = MaterialTheme.typography.bodyMedium,
                                    modifier = Modifier.padding(16.dp),
                                )
                                LazyColumn(
                                    Modifier.fillMaxSize(),
                                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                                    verticalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    items(list, key = { it.station.id }) { s ->
                                        StationRow(s, vm.stationNames[s.station.id], null, vm.passageTime(s), true, null, null,
                                            cheapest != null && s.station.price == cheapest,
                                            vm.seenDate(s.station), { vm.confirmPrice(s.station) },
                                            tier = tierOf(list, s),
                                            logo = vm.logoFor(s.station.id),
                                            aroundWhat = if (vm.exploreFromMe) "de toi" else "du centre de la zone") { preview = s to tierOf(list, s) }
                                    }
                                }
                            }
                        }
                    }
                }
            }
            val route = vm.route
            if ((route != null || vm.aroundMe) && !vm.loading) {
                val results = vm.results
                if (vm.aroundMe) {
                    if (vm.hiddenRuptures > 0) Text(
                        "${vm.hiddenRuptures} en rupture de ${vm.fuel.label} masquée${if (vm.hiddenRuptures > 1) "s" else ""}",
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
                    )
                } else if (vm.routes.size > 1) {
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
                                                (if (n != null) " · $n station${if (n > 1) "s" else ""}" else ""),
                                            style = MaterialTheme.typography.labelSmall,
                                        )
                                    }
                                },
                            )
                        }
                    }
                } else {
                    if (route != null) Text(
                        "Trajet ${"%.0f".format(route.distanceM / 1000)} km, ${formatDuration(route.durationS)} : " +
                            "${results.size} station${if (results.size > 1) "s" else ""} ${vm.fuel.label}",
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp),
                    )
                }
                val plan = vm.fuelPlan
                val fs = vm.fuelSettings
                if (plan != null && fs != null) FuelSummary(plan, fs, vm.stationNames, vm.fuel.label)
                if (!vm.aroundMe) Row(
                    Modifier.padding(horizontal = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    val info = when {
                        vm.tripActive && vm.offRoute -> "Hors de l'itinéraire choisi"
                        vm.tripActive && vm.currentAlongM == null -> "Recherche GPS…"
                        vm.tripActive -> "Stations déjà passées masquées"
                        vm.hiddenRuptures > 0 -> "${vm.hiddenRuptures} en rupture de ${vm.fuel.label} masquée${if (vm.hiddenRuptures > 1) "s" else ""}"
                        else -> null
                    }
                    info?.let { Text(it, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(horizontal = 4.dp, vertical = 2.dp)) }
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
                            label = { Text(if (vm.aroundMe) "Distance" else "Ordre du trajet") })
                        FilterChip(vm.sortMode == SortMode.PRICE, { vm.sortMode = SortMode.PRICE },
                            label = { Text("Prix") })
                    }
                    val cheapest = results.mapNotNull { it.station.price }.minOrNull()
                    LazyColumn(
                        Modifier.fillMaxWidth().weight(1f),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        items(results, key = { it.station.id + it.distanceFromStartM }) { s ->
                            StationRow(s, vm.stationNames[s.station.id], vm.remainingM(s), vm.passageTime(s), vm.aroundMe, plan, fs,
                                cheapest != null && s.station.price == cheapest,
                                vm.seenDate(s.station), { vm.confirmPrice(s.station) }, tier = tierOf(results, s), logo = vm.logoFor(s.station.id)) { preview = s to tierOf(results, s) }
                        }
                    }
                } else {
                    key(mapPermTick) {
                    StationMap(vm.routes, vm.selectedRoute, results, vm.stationNames, vm.mapStyle, { vm.mapStyle = it },
                        vm.searchCount, { preview = it to tierOf(results, it) },
                        Modifier.fillMaxWidth().weight(1f))
                    }
                }
            }
        }
    }
    }
}

@Composable
@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
private fun PlaceInput(
    label: String,
    field: PlaceField,
    onText: (PlaceField, String) -> Unit,
    onSelect: (PlaceField, Place) -> Unit,
    imeAction: ImeAction = ImeAction.Next,
    onImeDone: () -> Unit = {},
    saved: List<SavedPlace> = emptyList(),
    onSaveRequest: (Place) -> Unit = {},
    onDeleteSaved: (SavedPlace) -> Unit = {},
    trailing: @Composable () -> Unit,
) {
    var focused by remember { mutableStateOf(false) }
    val context = LocalContext.current
    Column {
        OutlinedTextField(
            value = field.text,
            onValueChange = { onText(field, it) },
            label = { Text(label) },
            singleLine = true,
            trailingIcon = trailing,
            keyboardOptions = KeyboardOptions(imeAction = imeAction),
            keyboardActions = KeyboardActions(onSearch = { onImeDone() }, onDone = { onImeDone() }),
            shape = MaterialTheme.shapes.medium,
            colors = OutlinedTextFieldDefaults.colors(
                unfocusedContainerColor = MaterialTheme.colorScheme.surface,
                focusedContainerColor = MaterialTheme.colorScheme.surface,
            ),
            modifier = Modifier.fillMaxWidth().onFocusChanged { focused = it.isFocused },
        )
        // Liste déroulante quand le champ est actif : lieux enregistrés, puis suggestions d'adresses.
        val sel = field.selected
        val canSave = sel != null && sel.label != "Ma position" && saved.none { it.place == sel }
        val q = field.text.trim()
        val savedShown = if (!focused || sel != null) emptyList() else if (q.isEmpty()) saved else saved.filter {
            it.name.contains(q, ignoreCase = true) || it.place.label.contains(q, ignoreCase = true)
        }
        val showSave = focused && canSave
        if (savedShown.isNotEmpty() || field.suggestions.isNotEmpty() || showSave) {
            ElevatedCard(Modifier.fillMaxWidth().padding(top = 2.dp)) {
                savedShown.forEach { sp ->
                    Column(
                        Modifier.fillMaxWidth().combinedClickable(
                            onClick = { onSelect(field, sp.place) },
                            onLongClick = {
                                onDeleteSaved(sp)
                                android.widget.Toast.makeText(context, "« ${sp.name} » supprimé", android.widget.Toast.LENGTH_SHORT).show()
                            },
                        ).padding(horizontal = 12.dp, vertical = 8.dp),
                    ) {
                        Text("${sp.emoji} ${sp.name}", fontWeight = FontWeight.SemiBold)
                        Text(sp.place.label, style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
                if (savedShown.isNotEmpty() && field.suggestions.isNotEmpty()) HorizontalDivider()
                field.suggestions.forEach { p ->
                    Text(p.label, Modifier.fillMaxWidth().clickable { onSelect(field, p) }.padding(12.dp))
                }
                if (showSave && sel != null) {
                    if (savedShown.isNotEmpty() || field.suggestions.isNotEmpty()) HorizontalDivider()
                    Text("＋ Enregistrer ce lieu", color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.fillMaxWidth().clickable { onSaveRequest(sel) }.padding(12.dp))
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
    around: Boolean,
    plan: com.gplroute.app.data.FuelPlan?,
    fs: com.gplroute.app.data.FuelSettings?,
    isCheapest: Boolean,
    seenDate: String?,
    onConfirm: () -> Unit,
    tier: PriceTier? = null,
    logo: androidx.compose.ui.graphics.ImageBitmap? = null,
    aroundWhat: String = "de toi",
    onNavigate: () -> Unit,
) {
    val st = s.station
    val priceStatus = PriceAge.status(st.priceUpdated, st.lastActivity)
    val stale = priceStatus == com.gplroute.app.data.PriceStatus.STALE
    val hhmm = passage.format(DateTimeFormatter.ofPattern("HH'h'mm"))
    val open = if (st.automate24) null else st.hours?.isOpenAt(passage)
    val stop = plan != null && plan.stops.any { it.station.id == st.id }
    ElevatedCard(
        onClick = onNavigate,
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.elevatedCardColors(containerColor = MaterialTheme.colorScheme.surface),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                BrandLogo(name, st.city, logo)
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    val where = when {
                        around -> "à ${formatKm(s.distanceFromStartM)} $aroundWhat"
                        remainingM != null -> "dans ${formatKm(remainingM.coerceAtLeast(0.0))}"
                        else -> "km ${"%.0f".format(s.distanceFromStartM / 1000)}"
                    }
                    Text(
                        where + (if (!around) " · à ${formatKm(s.distanceToRouteM)} du trajet" else "") +
                            (if (st.onHighway) " · autoroute" else ""),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary,
                    )
                    Text(
                        name ?: st.address,
                        style = MaterialTheme.typography.titleMedium,
                        maxLines = 1, overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        (if (name != null) st.address + ", " else "") + "${st.postalCode} ${st.city}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2, overflow = TextOverflow.Ellipsis,
                    )
                }
                Spacer(Modifier.width(10.dp))
                PricePill(st.price, stale, tier)
            }
            // Badges d'état
            Row(
                Modifier.padding(top = 12.dp).horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                if (stop) StatusBadge("⛽ Plein conseillé", Brand.Orange, Color.White)
                when {
                    st.automate24 -> StatusBadge("24h/24 · passage $hhmm", Brand.OpenGreen.copy(alpha = 0.14f), Brand.OpenGreen)
                    open == true -> StatusBadge("Ouvert à $hhmm", Brand.OpenGreen.copy(alpha = 0.14f), Brand.OpenGreen)
                    open == false -> StatusBadge("Fermé à $hhmm", MaterialTheme.colorScheme.errorContainer,
                        MaterialTheme.colorScheme.onErrorContainer)
                    else -> StatusBadge("Horaires inconnus · $hhmm", MaterialTheme.colorScheme.surfaceVariant,
                        MaterialTheme.colorScheme.onSurfaceVariant)
                }
                if (isCheapest && !stale) StatusBadge("Le moins cher", MaterialTheme.colorScheme.secondaryContainer,
                    MaterialTheme.colorScheme.onSecondaryContainer)
            }
            val left = plan?.rangeAtStation?.get(st.id)
            if (left != null && fs != null) {
                if (left < 0) {
                    Text("Hors de portée avec ton niveau actuel", style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error, modifier = Modifier.padding(top = 6.dp))
                } else {
                    val liters = (fs.tankL - fs.litersForM(left)).coerceIn(0.0, fs.tankL)
                    Text(
                        "En arrivant : ~${(left / 1000).toInt()} km d'autonomie" +
                            (st.price?.let { " · plein ≈ %.0f € (%.0f L)".format(Locale.FRANCE, liters * it, liters) } ?: ""),
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.padding(top = 6.dp),
                    )
                }
            }
            Row(Modifier.padding(top = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    st.priceUpdated?.let {
                        Text(
                            when (priceStatus) {
                                com.gplroute.app.data.PriceStatus.FRESH -> "Prix du " + formatDate(it)
                                com.gplroute.app.data.PriceStatus.UNCHANGED -> "Inchangé depuis le " + formatDay(it) +
                                    (st.lastActivity?.let { a -> " · station à jour le " + formatDay(a) } ?: "")
                                com.gplroute.app.data.PriceStatus.STALE -> "Dernier prix transmis le " + formatDate(it)
                            },
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    seenDate?.let {
                        Text("✓ Vu par toi le " + formatDate(it), style = MaterialTheme.typography.labelSmall,
                            color = Brand.OpenGreen, fontWeight = FontWeight.SemiBold)
                    }
                }
                if (st.price != null) {
                    TextButton(onClick = onConfirm, contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp)) {
                        Text(if (seenDate != null) "Revu aujourd'hui" else "J'ai vu ce prix", style = MaterialTheme.typography.labelMedium)
                    }
                }
            }
        }
    }
}

@Composable
private fun PricePill(price: Double?, stale: Boolean, tier: PriceTier?) {
    val (bg, fg) = when {
        stale || price == null -> MaterialTheme.colorScheme.surfaceVariant to MaterialTheme.colorScheme.onSurfaceVariant
        tier == PriceTier.MEDIUM -> PriceOrange to Color(0xFF1A1206)
        tier == PriceTier.EXPENSIVE -> PriceRed to Color.White
        else -> PriceGreen to Color.White
    }
    Surface(color = bg, contentColor = fg, shape = RoundedCornerShape(14.dp)) {
        Column(Modifier.padding(horizontal = 12.dp, vertical = 8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(price?.let { "%.3f".format(Locale.FRANCE, it) } ?: "?",
                style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.ExtraBold)
            Text("€ / L", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.SemiBold)
        }
    }
}

private val PriceGreen = Color(0xFF138A4A)
private val PriceOrange = Color(0xFFF08A00)
private val PriceRed = Color(0xFFC62828)

/** Niveau de prix d'une station parmi celles affichées (null : prix ancien ou inconnu). */
private fun tierOf(list: List<StationOnRoute>, s: StationOnRoute): PriceTier? {
    fun fresh(st: com.gplroute.app.data.Station) =
        PriceAge.status(st.priceUpdated, st.lastActivity) != com.gplroute.app.data.PriceStatus.STALE
    if (!fresh(s.station)) return null
    val price = s.station.price ?: return null
    return PriceTiers.of(list.map { it.station }.filter { fresh(it) }.mapNotNull { it.price }).tier(price)
}

/** Logo de l'enseigne (sinon pastille à ses initiales et à sa couleur). */
@Composable
private fun BrandLogo(name: String?, city: String, logo: androidx.compose.ui.graphics.ImageBitmap?) {
    if (logo != null) {
        Box(
            Modifier.size(44.dp).background(Color.White, RoundedCornerShape(12.dp))
                .border(1.dp, Color(0xFFDCE2DD), RoundedCornerShape(12.dp)).padding(5.dp),
            contentAlignment = Alignment.Center,
        ) {
            androidx.compose.foundation.Image(logo, contentDescription = name, modifier = Modifier.fillMaxSize(),
                contentScale = androidx.compose.ui.layout.ContentScale.Fit)
        }
        return
    }
    val c = BrandStyle.color(name)?.let { Color(it) } ?: MaterialTheme.colorScheme.primary
    Box(
        Modifier.size(44.dp).background(c, RoundedCornerShape(12.dp)),
        contentAlignment = Alignment.Center,
    ) {
        Text(BrandStyle.initials(name, city), color = Color.White, fontWeight = FontWeight.ExtraBold,
            style = MaterialTheme.typography.labelLarge)
    }
}

/** Aperçu d'une station, affiché en bas de l'écran quand on la touche sur la carte. */
@Composable
private fun StationPreview(
    t: StationOnRoute, name: String?, logo: androidx.compose.ui.graphics.ImageBitmap?, tier: PriceTier?, passage: java.time.LocalDateTime, seenDate: String?,
    onGo: () -> Unit, onConfirm: () -> Unit, onReport: () -> Unit,
) {
    val st = t.station
    val priceStatus = PriceAge.status(st.priceUpdated, st.lastActivity)
    val hhmm = passage.format(DateTimeFormatter.ofPattern("HH'h'mm"))
    val open = if (st.automate24) null else st.hours?.isOpenAt(passage)
    Column(Modifier.fillMaxWidth().padding(start = 18.dp, end = 18.dp, bottom = 24.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            BrandLogo(name, st.city, logo)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(name ?: st.address, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold,
                    maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text("${if (name != null) st.address + ", " else ""}${st.city} · à ${formatKm(t.distanceToRouteM)} du trajet",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
            Spacer(Modifier.width(10.dp))
            PricePill(st.price, priceStatus == com.gplroute.app.data.PriceStatus.STALE, tier)
        }
        Row(
            Modifier.padding(top = 12.dp).horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            when {
                st.automate24 -> StatusBadge("Ouvert · 24h/24", Brand.OpenGreen.copy(alpha = 0.14f), Brand.OpenGreen)
                open == true -> StatusBadge("Ouvert à $hhmm", Brand.OpenGreen.copy(alpha = 0.14f), Brand.OpenGreen)
                open == false -> StatusBadge("Fermé à $hhmm", MaterialTheme.colorScheme.errorContainer,
                    MaterialTheme.colorScheme.onErrorContainer)
                else -> StatusBadge("Horaires inconnus", MaterialTheme.colorScheme.surfaceVariant,
                    MaterialTheme.colorScheme.onSurfaceVariant)
            }
            st.priceUpdated?.let {
                StatusBadge(
                    when (priceStatus) {
                        com.gplroute.app.data.PriceStatus.FRESH -> "Prix du " + formatDay(it)
                        com.gplroute.app.data.PriceStatus.UNCHANGED -> "Inchangé depuis le " + formatDay(it)
                        com.gplroute.app.data.PriceStatus.STALE -> "Prix ancien : " + formatDay(it)
                    },
                    MaterialTheme.colorScheme.surfaceVariant, MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            seenDate?.let { StatusBadge("✓ Vu par toi le " + formatDay(it), Brand.OpenGreen.copy(alpha = 0.14f), Brand.OpenGreen) }
        }
        Row(Modifier.padding(top = 16.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Button(
                onClick = onGo,
                modifier = Modifier.weight(1f).height(56.dp),
                shape = RoundedCornerShape(16.dp),
                colors = ButtonDefaults.buttonColors(containerColor = PriceOrange, contentColor = Color(0xFF1A1206)),
            ) { Text("Y aller", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold) }
            if (st.price != null) {
                OutlinedButton(
                    onClick = onConfirm,
                    modifier = Modifier.height(56.dp),
                    shape = RoundedCornerShape(16.dp),
                ) { Text(if (seenDate != null) "Revu aujourd'hui" else "J'ai vu ce prix") }
            }
        }
        TextButton(onClick = onReport, modifier = Modifier.padding(top = 4.dp)) { Text("📍 Position incorrecte ? La corriger") }
    }
}

@Composable
private fun StatusBadge(text: String, bg: Color, fg: Color) {
    Surface(color = bg, contentColor = fg, shape = MaterialTheme.shapes.extraSmall) {
        Text(text, style = MaterialTheme.typography.labelMedium, modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp))
    }
}

private val OpenGreen = Brand.OpenGreen

@Composable
private fun FuelSummary(plan: com.gplroute.app.data.FuelPlan, fs: com.gplroute.app.data.FuelSettings, names: Map<String, String>, fuelLabel: String) {
    val warn = plan.arrivalRangeM == null
    Surface(
        color = if (warn) MaterialTheme.colorScheme.errorContainer else MaterialTheme.colorScheme.secondaryContainer,
        shape = MaterialTheme.shapes.small,
        modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp),
    ) {
        Column(Modifier.padding(horizontal = 12.dp, vertical = 6.dp)) {
            val stops = plan.stops
            Text(
                when {
                    stops.isEmpty() && !warn -> "⛽ Pas de plein nécessaire"
                    stops.isEmpty() -> "⚠ Aucune station $fuelLabel atteignable à temps"
                    else -> "⛽ ${stops.size} plein${if (stops.size > 1) "s" else ""} conseillé${if (stops.size > 1) "s" else ""} : " +
                        stops.joinToString(", ") { (names[it.station.id] ?: it.station.city) + " (km ${(it.distanceFromStartM / 1000).toInt()})" }
                },
                fontWeight = FontWeight.Bold,
                style = MaterialTheme.typography.bodyMedium,
            )
            Text(
                if (warn) "Au-delà du km ${((plan.shortfallFromM ?: 0.0) / 1000).toInt()}, plus de station $fuelLabel à portée : " +
                    (if (fuelLabel == "GPL") "fin du trajet à l'essence." else "risque de panne, élargis la distance au trajet.")
                else "Il te restera ~${((plan.arrivalRangeM ?: 0.0) / 1000).toInt()} km d'autonomie à l'arrivée " +
                    "(réserve de ${fs.reserveKm.toInt()} km gardée, plein = ${(fs.fullRangeM / 1000).toInt()} km).",
                style = MaterialTheme.typography.bodySmall,
            )
        }
    }
}

@Composable
private fun SavePlaceDialog(place: Place, onSave: (String) -> Unit, onDismiss: () -> Unit) {
    var custom by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Enregistrer ce lieu") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(place.label, style = MaterialTheme.typography.bodySmall)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilledTonalButton(onClick = { onSave("Domicile") }) { Text("🏠 Domicile") }
                    FilledTonalButton(onClick = { onSave("Travail") }) { Text("💼 Travail") }
                }
                OutlinedTextField(
                    value = custom, onValueChange = { custom = it },
                    label = { Text("Autre nom (ex. Parents)") }, singleLine = true,
                    shape = MaterialTheme.shapes.medium,
                )
            }
        },
        confirmButton = {
            TextButton(onClick = { onSave(custom) }, enabled = custom.isNotBlank()) { Text("Enregistrer") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Annuler") } },
    )
}

@Composable
private fun NavigationDialog(
    t: StationOnRoute, name: String?, destination: Place?, onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val p = t.station.position
    val title = name ?: t.station.address
    fun open(uri: String, pkg: String? = null, chooser: Boolean = false) {
        val i = Intent(Intent.ACTION_VIEW, Uri.parse(uri)).apply { if (pkg != null) setPackage(pkg) }
        try {
            context.startActivity(if (chooser) Intent.createChooser(i, "Aller à la station") else i)
        } catch (e: android.content.ActivityNotFoundException) {
            if (pkg != null) runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(uri))) }
                .onFailure { android.widget.Toast.makeText(context, "Appli introuvable", android.widget.Toast.LENGTH_SHORT).show() }
        }
        onDismiss()
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Aller à $title") },
        text = {
            Column {
                if (destination != null) {
                    TextButton(onClick = {
                        val d = destination.position
                        open("https://www.google.com/maps/dir/?api=1&travelmode=driving" +
                            "&destination=${d.lat},${d.lon}&waypoints=${p.lat},${p.lon}", "com.google.android.apps.maps")
                    }) { Text("Google Maps : station puis ${destination.label.substringBefore(',')}") }
                }
                TextButton(onClick = {
                    open("https://www.google.com/maps/dir/?api=1&travelmode=driving&destination=${p.lat},${p.lon}",
                        "com.google.android.apps.maps")
                }) { Text("Google Maps : vers la station") }
                TextButton(onClick = {
                    open("https://waze.com/ul?ll=${p.lat},${p.lon}&navigate=yes", "com.waze")
                }) { Text("Waze : vers la station") }
                TextButton(onClick = {
                    open("geo:${p.lat},${p.lon}?q=${p.lat},${p.lon}(${Uri.encode(title)})", chooser = true)
                }) { Text("Autre application…") }
            }
        },
        confirmButton = {},
        dismissButton = { TextButton(onClick = onDismiss) { Text("Annuler") } },
    )
}

private fun formatKm(m: Double) = if (m < 1000) "${(m / 10).toInt() * 10} m" else "%.1f km".format(Locale.FRANCE, m / 1000)

private fun formatDuration(s: Double): String {
    val min = (s / 60).toInt()
    return if (min < 60) "$min min" else "${min / 60} h ${"%02d".format(min % 60)}"
}

private fun formatDay(iso: String): String =
    PriceAge.parse(iso)?.format(DateTimeFormatter.ofPattern("dd/MM/yyyy")) ?: iso.take(10)

private fun formatDate(iso: String): String =
    PriceAge.parse(iso)?.format(DateTimeFormatter.ofPattern("dd/MM/yyyy à HH'h'mm")) ?: iso.take(10)

/** Petit bidon d'essence dessiné (corps, poignée et bec verseur). */
@Composable
private fun JerryCan(modifier: Modifier) {
    val c = MaterialTheme.colorScheme.primary
    androidx.compose.foundation.Canvas(modifier) {
        val w = size.width; val h = size.height
        val body = androidx.compose.ui.graphics.Path().apply {
            moveTo(w * 0.15f, h * 0.30f)
            lineTo(w * 0.45f, h * 0.12f)
            lineTo(w * 0.85f, h * 0.12f)
            quadraticTo(w * 0.92f, h * 0.12f, w * 0.92f, h * 0.20f)
            lineTo(w * 0.92f, h * 0.92f)
            quadraticTo(w * 0.92f, h, w * 0.84f, h)
            lineTo(w * 0.23f, h)
            quadraticTo(w * 0.15f, h, w * 0.15f, h * 0.92f)
            close()
        }
        drawPath(body, c)
        // Poignée (trou) et bec verseur.
        drawRoundRect(
            androidx.compose.ui.graphics.Color.White,
            topLeft = androidx.compose.ui.geometry.Offset(w * 0.52f, h * 0.20f),
            size = androidx.compose.ui.geometry.Size(w * 0.30f, h * 0.10f),
            cornerRadius = androidx.compose.ui.geometry.CornerRadius(h * 0.05f),
        )
        drawLine(c, androidx.compose.ui.geometry.Offset(w * 0.22f, h * 0.24f),
            androidx.compose.ui.geometry.Offset(w * 0.05f, h * 0.05f), strokeWidth = w * 0.10f,
            cap = androidx.compose.ui.graphics.StrokeCap.Round)
        // Croix en relief sur le côté.
        val stroke = w * 0.05f
        val white = androidx.compose.ui.graphics.Color.White.copy(alpha = 0.7f)
        drawLine(white, androidx.compose.ui.geometry.Offset(w * 0.30f, h * 0.45f), androidx.compose.ui.geometry.Offset(w * 0.78f, h * 0.88f), stroke)
        drawLine(white, androidx.compose.ui.geometry.Offset(w * 0.78f, h * 0.45f), androidx.compose.ui.geometry.Offset(w * 0.30f, h * 0.88f), stroke)
    }
}
