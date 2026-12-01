package pt.kaminho.app.ui.map

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import pt.kaminho.app.data.model.Place

private val MapBg = Color(0xFFE8EEF2)
private val Block = Color(0xFFD5DEE6)
private val Park = Color(0xFFC9DCC9)
private val Street = Color(0xFFF7F9FB)
private val Route = Color(0xFF2F6BFF)
private val Origin = Color(0xFFE53935)
private val Dest = Color(0xFF0F2A44)
private val Car = Color(0xFF121C27)

@Composable
fun StylizedTripMap(
    origin: Place?,
    destination: Place?,
    progress: Float = 0.35f,
    showCar: Boolean = true,
    modifier: Modifier = Modifier,
) {
    Box(modifier.background(MapBg)) {
        Canvas(Modifier.fillMaxSize()) {
            val w = size.width
            val h = size.height

            // Street grid
            for (i in 0..8) {
                val y = h * (0.08f + i * 0.11f)
                drawRect(Street, Offset(0f, y), Size(w, 18f))
            }
            for (i in 0..5) {
                val x = w * (0.08f + i * 0.18f)
                drawRect(Street, Offset(x, 0f), Size(16f, h))
            }

            // Blocks and parks
            drawRoundRect(Block, Offset(w * 0.12f, h * 0.14f), Size(w * 0.22f, h * 0.12f), cornerRadius = androidx.compose.ui.geometry.CornerRadius(18f, 18f))
            drawRoundRect(Park, Offset(w * 0.58f, h * 0.18f), Size(w * 0.28f, h * 0.16f), cornerRadius = androidx.compose.ui.geometry.CornerRadius(22f, 22f))
            drawRoundRect(Block, Offset(w * 0.18f, h * 0.48f), Size(w * 0.30f, h * 0.14f), cornerRadius = androidx.compose.ui.geometry.CornerRadius(18f, 18f))
            drawRoundRect(Block, Offset(w * 0.62f, h * 0.58f), Size(w * 0.24f, h * 0.18f), cornerRadius = androidx.compose.ui.geometry.CornerRadius(18f, 18f))
            drawRoundRect(Park, Offset(w * 0.08f, h * 0.72f), Size(w * 0.20f, h * 0.12f), cornerRadius = androidx.compose.ui.geometry.CornerRadius(20f, 20f))

            val start = project(origin, w, h, fallback = Offset(w * 0.22f, h * 0.62f))
            val end = project(destination, w, h, fallback = Offset(w * 0.78f, h * 0.28f))
            val c1 = Offset(start.x + (end.x - start.x) * 0.25f, start.y - h * 0.12f)
            val c2 = Offset(start.x + (end.x - start.x) * 0.72f, end.y + h * 0.10f)

            val route = Path().apply {
                moveTo(start.x, start.y)
                cubicTo(c1.x, c1.y, c2.x, c2.y, end.x, end.y)
            }
            drawPath(route, Route.copy(alpha = 0.25f), style = Stroke(width = 22f, cap = StrokeCap.Round))
            drawPath(route, Route, style = Stroke(width = 10f, cap = StrokeCap.Round))

            drawCircle(Color.White, 18f, start)
            drawCircle(Origin, 12f, start)
            drawCircle(Color.White, 18f, end)
            drawCircle(Dest, 12f, end)

            if (showCar) {
                val t = progress.coerceIn(0.08f, 0.92f)
                val car = cubicPoint(start, c1, c2, end, t)
                val next = cubicPoint(start, c1, c2, end, (t + 0.02f).coerceAtMost(1f))
                val angle = Math.toDegrees(
                    kotlin.math.atan2(
                        (next.y - car.y).toDouble(),
                        (next.x - car.x).toDouble()
                    )
                ).toFloat()
                rotate(angle, car) {
                    drawRoundRect(
                        Car,
                        Offset(car.x - 16f, car.y - 8f),
                        Size(32f, 16f),
                        cornerRadius = androidx.compose.ui.geometry.CornerRadius(5f, 5f)
                    )
                }
            }
        }
    }
}

private fun project(place: Place?, w: Float, h: Float, fallback: Offset): Offset {
    if (place == null || (place.lat == 0.0 && place.lng == 0.0)) return fallback
    val minLat = 41.13
    val maxLat = 41.26
    val minLng = -8.70
    val maxLng = -8.56
    val nx = ((place.lng - minLng) / (maxLng - minLng)).toFloat().coerceIn(0.12f, 0.88f)
    val ny = (1.0 - (place.lat - minLat) / (maxLat - minLat)).toFloat().coerceIn(0.14f, 0.86f)
    return Offset(nx * w, ny * h)
}

private fun cubicPoint(p0: Offset, p1: Offset, p2: Offset, p3: Offset, t: Float): Offset {
    val u = 1 - t
    val x = u * u * u * p0.x + 3 * u * u * t * p1.x + 3 * u * t * t * p2.x + t * t * t * p3.x
    val y = u * u * u * p0.y + 3 * u * u * t * p1.y + 3 * u * t * t * p2.y + t * t * t * p3.y
    return Offset(x, y)
}
