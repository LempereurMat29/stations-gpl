package com.gplroute.app.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.material3.Button
import androidx.compose.material3.Scaffold
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.gplroute.app.data.StationOnRoute
import com.gplroute.app.geo.LatLon
import org.osmdroid.util.GeoPoint
import org.osmdroid.views.MapView
import org.osmdroid.views.overlay.Marker

/**
 * Plein écran pour corriger la position d'une station : vue aérienne centrée sur la position officielle,
 * on déplace la carte pour placer le viseur sur les pompes, puis « Signaler ici ».
 */
@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
fun ReportPositionDialog(s: StationOnRoute, name: String?, onCancel: () -> Unit, onConfirm: (LatLon) -> Unit) {
    val ctx = LocalContext.current
    val map = remember {
        MapView(ctx).apply {
            outlineProvider = android.view.ViewOutlineProvider.BOUNDS
            clipToOutline = true
            setMultiTouchControls(true)
            setTileSource(MapStyle.IGN_PHOTO.tilesForReport())
            zoomController.setVisibility(org.osmdroid.views.CustomZoomButtonsController.Visibility.NEVER)
            val p = GeoPoint(s.station.position.lat, s.station.position.lon)
            controller.setZoom(18.0)
            controller.setCenter(p)
            overlays.add(Marker(this).apply {
                position = p
                setAnchor(Marker.ANCHOR_CENTER, Marker.ANCHOR_BOTTOM)
                title = "Position officielle"
            })
        }
    }
    DisposableEffect(Unit) {
        map.onResume()
        onDispose { map.onPause(); map.onDetach() }
    }
    androidx.activity.compose.BackHandler(onBack = onCancel)
    fun confirm() {
        val c = map.mapCenter
        onConfirm(LatLon(c.latitude, c.longitude))
    }
    // Écran complet (pas une fenêtre de dialogue) : la Scaffold gère les barres système.
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Corriger la position") },
                navigationIcon = { TextButton(onClick = onCancel) { Text("Annuler") } },
                actions = { Button(onClick = ::confirm, modifier = Modifier.padding(end = 8.dp)) { Text("Signaler ici") } },
            )
        },
        bottomBar = {
            Surface(tonalElevation = 3.dp) {
                Row(
                    Modifier.fillMaxWidth().navigationBarsPadding().padding(12.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    OutlinedButton(onClick = onCancel, modifier = Modifier.weight(1f)) { Text("Annuler") }
                    Button(onClick = ::confirm, modifier = Modifier.weight(1f)) { Text("Signaler ici") }
                }
            }
        },
    ) { pad ->
        Column(Modifier.padding(pad).fillMaxSize()) {
            Column(Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
                Text("${name ?: "Station"} · ${s.station.address}, ${s.station.city}",
                    style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
                Text("Déplace la carte pour placer la croix sur les pompes (point rouge = position officielle). " +
                    "Correction appliquée tout de suite chez toi, puis proposée sur GitHub pour tous.",
                    style = MaterialTheme.typography.bodySmall)
            }
            Box(Modifier.fillMaxWidth().weight(1f).clipToBounds()) {
                AndroidView(factory = { map }, modifier = Modifier.fillMaxSize().clipToBounds())
                Text("✛", fontSize = 44.sp, fontWeight = FontWeight.Bold, color = Brand.Orange,
                    modifier = Modifier.align(Alignment.Center))
            }
        }
    }
}
