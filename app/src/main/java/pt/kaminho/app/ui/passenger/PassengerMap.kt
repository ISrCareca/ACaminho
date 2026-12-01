package pt.kaminho.app.ui.passenger

import android.content.Context
import android.graphics.Color as AndroidColor
import android.graphics.DashPathEffect
import android.view.MotionEvent
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import java.io.File
import org.osmdroid.config.Configuration
import org.osmdroid.tileprovider.tilesource.TileSourceFactory
import org.osmdroid.util.BoundingBox
import org.osmdroid.util.GeoPoint
import org.osmdroid.views.CustomZoomButtonsController
import org.osmdroid.views.MapView
import org.osmdroid.views.overlay.CopyrightOverlay
import org.osmdroid.views.overlay.Marker
import org.osmdroid.views.overlay.Polyline
import pt.kaminho.app.data.model.Place
import pt.kaminho.app.data.model.hasCoordinates

private val PORTO = GeoPoint(41.1579, -8.6291)

/**
 * Mapa do passageiro com OpenStreetMap (osmdroid): não precisa de chave nem de
 * conta de faturação. Mostra a recolha (verde) e o destino (vermelho) e enquadra
 * os dois pontos. Está isolado neste ficheiro para ser fácil trocar de fornecedor.
 */
@Composable
fun PassengerMap(
    pickup: Place?,
    destination: Place?,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val lineColor = MaterialTheme.colorScheme.primary.toArgb()

    val mapView = remember { createMapView(context) }

    // O osmdroid precisa de saber quando a app vai para segundo plano e quando sai do ecrã.
    DisposableEffect(lifecycleOwner, mapView) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_RESUME -> mapView.onResume()
                Lifecycle.Event.ON_PAUSE -> mapView.onPause()
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            mapView.onPause()
            mapView.onDetach()
        }
    }

    val from = pickup?.takeIf { it.hasCoordinates }
    val to = destination?.takeIf { it.hasCoordinates }

    // Só volta a desenhar (e a mexer na câmara) quando os locais mudam.
    LaunchedEffect(mapView, from, to, lineColor) {
        render(
            map = mapView,
            from = from?.let { GeoPoint(it.lat, it.lng) },
            to = to?.let { GeoPoint(it.lat, it.lng) },
            lineColor = lineColor,
        )
    }

    AndroidView(
        factory = { mapView },
        modifier = modifier,
    )
}

private fun createMapView(context: Context): MapView {
    val appContext = context.applicationContext

    // Os servidores de mosaicos do OpenStreetMap exigem um User-Agent identificável.
    // A cache fica na pasta de cache da app (não precisa de permissões de armazenamento).
    Configuration.getInstance().apply {
        load(appContext, appContext.getSharedPreferences("osmdroid", Context.MODE_PRIVATE))
        userAgentValue = appContext.packageName
        osmdroidBasePath = File(appContext.cacheDir, "osmdroid")
        osmdroidTileCache = File(appContext.cacheDir, "osmdroid/tiles")
    }

    return MapView(context).apply {
        setTileSource(TileSourceFactory.MAPNIK)
        setMultiTouchControls(true)
        zoomController.setVisibility(CustomZoomButtonsController.Visibility.SHOW_AND_FADEOUT)
        controller.setZoom(12.0)
        controller.setCenter(PORTO)

        // Atribuição obrigatória dos dados do OpenStreetMap.
        overlays.add(CopyrightOverlay(context))

        // O mapa vive dentro de um ecrã com scroll vertical: enquanto o dedo está
        // no mapa, o scroll da página não lhe rouba os gestos.
        setOnTouchListener { view, event ->
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN,
                MotionEvent.ACTION_MOVE -> view.parent?.requestDisallowInterceptTouchEvent(true)

                MotionEvent.ACTION_UP,
                MotionEvent.ACTION_CANCEL -> view.parent?.requestDisallowInterceptTouchEvent(false)
            }
            false
        }
    }
}

private fun render(map: MapView, from: GeoPoint?, to: GeoPoint?, lineColor: Int) {
    map.overlays.removeAll { it is Marker || it is Polyline }

    // Linha reta a tracejado: indica a ligação, não o percurso real por estrada.
    if (from != null && to != null) {
        map.overlays.add(
            Polyline().apply {
                setPoints(listOf(from, to))
                outlinePaint.color = lineColor
                outlinePaint.strokeWidth = 6f
                outlinePaint.pathEffect = DashPathEffect(floatArrayOf(24f, 16f), 0f)
            }
        )
    }
    from?.let { map.overlays.add(pin(map, it, "Recolha", AndroidColor.rgb(46, 125, 50))) }
    to?.let { map.overlays.add(pin(map, it, "Destino", AndroidColor.rgb(198, 40, 40))) }
    map.invalidate()

    moveCamera(map, from, to)
}

private fun pin(map: MapView, point: GeoPoint, label: String, color: Int): Marker =
    Marker(map).apply {
        position = point
        title = label
        setAnchor(Marker.ANCHOR_CENTER, Marker.ANCHOR_BOTTOM)
        icon = icon.mutate().also { it.setTint(color) }
    }

private fun moveCamera(map: MapView, from: GeoPoint?, to: GeoPoint?) {
    if (from == null && to == null) return

    val move: () -> Unit = {
        if (from != null && to != null) {
            map.zoomToBoundingBox(BoundingBox.fromGeoPoints(listOf(from, to)), true, 120)
        } else {
            val single = from ?: to
            if (single != null) {
                map.controller.setZoom(15.0)
                map.controller.animateTo(single)
            }
        }
    }

    // Antes de o mapa ter tamanho (primeiro layout) o enquadramento não funciona.
    if (map.width > 0 && map.height > 0) {
        move()
    } else {
        map.addOnFirstLayoutListener { _, _, _, _, _ -> move() }
    }
}
