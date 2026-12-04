package pt.kaminho.app.ui.map

import android.content.Context
import android.graphics.Color as AndroidColor
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.DashPathEffect
import android.graphics.Paint
import android.graphics.Path
import android.graphics.drawable.BitmapDrawable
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
 * Mapa da viagem com OpenStreetMap (osmdroid): não precisa de chave nem de
 * conta de faturação. Mostra a recolha (verde), o destino (vermelho) e, se for
 * passada, a posição do motorista (azul). Usado no ecrã do passageiro e do motorista.
 * Com [path] desenha o percurso por estrada; sem ele, uma linha reta a tracejado.
 */
@Composable
fun TripMap(
    pickup: Place?,
    destination: Place?,
    modifier: Modifier = Modifier,
    driverPosition: Place? = null,
    path: List<Place> = emptyList(),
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
    val driver = driverPosition?.takeIf { it.hasCoordinates }

    // Só volta a desenhar (e a mexer na câmara) quando os locais mudam.
    LaunchedEffect(mapView, from, to, driver, path, lineColor) {
        render(
            map = mapView,
            from = from?.let { GeoPoint(it.lat, it.lng) },
            to = to?.let { GeoPoint(it.lat, it.lng) },
            driver = driver?.let { GeoPoint(it.lat, it.lng) },
            road = path.map { GeoPoint(it.lat, it.lng) },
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

private fun render(
    map: MapView,
    from: GeoPoint?,
    to: GeoPoint?,
    driver: GeoPoint?,
    road: List<GeoPoint>,
    lineColor: Int,
) {
    map.overlays.removeAll { it is Marker || it is Polyline }

    if (from != null && to != null && road.size >= 2) {
        map.overlays.add(
            Polyline().apply {
                setPoints(road)
                outlinePaint.color = lineColor
                outlinePaint.strokeWidth = 10f
                outlinePaint.strokeCap = Paint.Cap.ROUND
            }
        )
    } else if (from != null && to != null) {
        // Linha reta a tracejado: indica a ligação, não o percurso real por estrada.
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
    driver?.let { map.overlays.add(pin(map, it, "Motorista", AndroidColor.rgb(21, 101, 192))) }
    map.invalidate()

    moveCamera(map, listOfNotNull(from, to, driver) + road)
}

private fun pin(map: MapView, point: GeoPoint, label: String, color: Int): Marker =
    Marker(map).apply {
        position = point
        title = label
        setAnchor(Marker.ANCHOR_CENTER, Marker.ANCHOR_BOTTOM)
        // O pino por defeito do osmdroid ignora tint/colorFilter, por isso desenhamos o nosso.
        icon = pinDrawable(map, color)
    }

private fun pinDrawable(map: MapView, color: Int): BitmapDrawable {
    val density = map.resources.displayMetrics.density
    val width = (28 * density).toInt()
    val height = (40 * density).toInt()
    val radius = width / 2f
    val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(bitmap)
    val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply { this.color = color }
    val border = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        this.color = AndroidColor.WHITE
        style = Paint.Style.STROKE
        strokeWidth = 2 * density
    }

    val shape = Path().apply {
        addCircle(radius, radius, radius - 2 * density, Path.Direction.CW)
        moveTo(radius * 0.35f, radius * 1.5f)
        lineTo(radius, height.toFloat() - density)
        lineTo(radius * 1.65f, radius * 1.5f)
        close()
    }
    canvas.drawPath(shape, fill)
    canvas.drawCircle(radius, radius, radius - 2 * density, border)
    canvas.drawCircle(radius, radius, radius * 0.35f, Paint(Paint.ANTI_ALIAS_FLAG).apply { this.color = AndroidColor.WHITE })
    return BitmapDrawable(map.resources, bitmap)
}

private fun moveCamera(map: MapView, points: List<GeoPoint>) {
    if (points.isEmpty()) return

    val move: () -> Unit = {
        if (points.size > 1) {
            map.zoomToBoundingBox(BoundingBox.fromGeoPoints(points), true, 120)
        } else {
            map.controller.setZoom(15.0)
            map.controller.animateTo(points.first())
        }
    }

    // Antes de o mapa ter tamanho (primeiro layout) o enquadramento não funciona.
    if (map.width > 0 && map.height > 0) {
        move()
    } else {
        map.addOnFirstLayoutListener { _, _, _, _, _ -> move() }
    }
}
