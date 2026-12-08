package fr.meteoneigesms.ui

import android.os.Bundle
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import org.maplibre.android.MapLibre
import org.maplibre.android.camera.CameraPosition
import org.maplibre.android.camera.CameraUpdateFactory
import org.maplibre.android.geometry.LatLng
import org.maplibre.android.geometry.LatLngBounds
import org.maplibre.android.maps.MapLibreMap
import org.maplibre.android.maps.MapView
import org.maplibre.android.maps.Style
import org.maplibre.android.style.expressions.Expression
import org.maplibre.android.style.layers.CircleLayer
import org.maplibre.android.style.layers.FillLayer
import org.maplibre.android.style.layers.LineLayer
import org.maplibre.android.style.layers.PropertyFactory
import org.maplibre.android.style.layers.SymbolLayer
import org.maplibre.android.style.sources.GeoJsonSource
import org.maplibre.geojson.Feature
import org.maplibre.geojson.FeatureCollection
import org.maplibre.geojson.Point
import java.net.URI

/**
 * Carte 100 % hors ligne (tuiles Protomaps/OpenStreetMap embarquées en PMTiles).
 * France entière jusqu'au zoom 9, massifs jusqu'au zoom 11 ; au-delà la carte est agrandie (sur-zoom).
 */
@Composable
fun OfflineMap(
    modifier: Modifier,
    point: Pair<Double, Double>?,
    showMassifs: Boolean,
    selectedMassif: Int?,
    centerRequest: Int,               // incrémenter pour recentrer sur le point
    onPick: (Double, Double) -> Unit,
) {
    val ctx = LocalContext.current
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val pickCb by rememberUpdatedState(onPick)
    var map by remember { mutableStateOf<MapLibreMap?>(null) }
    var style by remember { mutableStateOf<Style?>(null) }

    val mapView = remember {
        MapLibre.getInstance(ctx)
        MapView(ctx).apply {
            onCreate(Bundle())
            getMapAsync { m ->
                m.uiSettings.isRotateGesturesEnabled = false
                m.uiSettings.isTiltGesturesEnabled = false
                m.uiSettings.isAttributionEnabled = true
                m.uiSettings.isLogoEnabled = false
                m.setMinZoomPreference(4.0)
                m.setMaxZoomPreference(16.0)
                m.setLatLngBoundsForCameraTarget(LatLngBounds.from(51.6, 10.0, 41.0, -5.8))
                val start = point?.let { LatLng(it.first, it.second) } ?: LatLng(46.3, 2.6)
                m.cameraPosition = CameraPosition.Builder().target(start).zoom(if (point != null) 9.0 else 4.6).build()
                m.setStyle(Style.Builder().fromUri("asset://map/style.json")) { s ->
                    s.addSource(GeoJsonSource("massifs", URI("asset://massifs.geojson")))
                    s.addLayer(FillLayer("massifs-fill", "massifs").withProperties(
                        PropertyFactory.fillColor("#3A7CA5"), PropertyFactory.fillOpacity(0.18f)))
                    s.addLayer(LineLayer("massifs-line", "massifs").withProperties(
                        PropertyFactory.lineColor("#1F4E79"), PropertyFactory.lineWidth(1.2f)))
                    s.addLayer(SymbolLayer("massifs-label", "massifs").withProperties(
                        PropertyFactory.textField(Expression.get("name")),
                        PropertyFactory.textFont(arrayOf("Noto Sans Medium")),
                        PropertyFactory.textSize(12f),
                        PropertyFactory.textColor("#0B2740"),
                        PropertyFactory.textHaloColor("#FFFFFF"),
                        PropertyFactory.textHaloWidth(1.5f)))
                    s.addSource(GeoJsonSource("pick", FeatureCollection.fromFeatures(emptyArray<Feature>())))
                    s.addLayer(CircleLayer("pick-dot", "pick").withProperties(
                        PropertyFactory.circleRadius(8f), PropertyFactory.circleColor("#D32F2F"),
                        PropertyFactory.circleStrokeColor("#FFFFFF"), PropertyFactory.circleStrokeWidth(2.5f)))
                    style = s
                }
                m.addOnMapClickListener { ll -> pickCb(ll.latitude, ll.longitude); true }
                map = m
            }
        }
    }

    DisposableEffect(lifecycle) {
        val obs = LifecycleEventObserver { _, e ->
            when (e) {
                Lifecycle.Event.ON_START -> mapView.onStart()
                Lifecycle.Event.ON_RESUME -> mapView.onResume()
                Lifecycle.Event.ON_PAUSE -> mapView.onPause()
                Lifecycle.Event.ON_STOP -> mapView.onStop()
                else -> {}
            }
        }
        lifecycle.addObserver(obs)
        if (lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)) mapView.onStart()
        if (lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) mapView.onResume()
        onDispose {
            lifecycle.removeObserver(obs)
            mapView.onPause(); mapView.onStop(); mapView.onDestroy()
        }
    }

    // Massifs visibles / sélection
    LaunchedEffect(style, showMassifs, selectedMassif) {
        val s = style ?: return@LaunchedEffect
        val vis = PropertyFactory.visibility(if (showMassifs) "visible" else "none")
        listOf("massifs-fill", "massifs-line", "massifs-label").forEach { s.getLayer(it)?.setProperties(vis) }
        s.getLayer("massifs-fill")?.setProperties(
            PropertyFactory.fillColor(
                Expression.switchCase(
                    Expression.eq(Expression.get("code"), Expression.literal(selectedMassif ?: -1)),
                    Expression.color(android.graphics.Color.parseColor("#E07A1F")),
                    Expression.color(android.graphics.Color.parseColor("#3A7CA5")),
                )
            ),
            PropertyFactory.fillOpacity(
                Expression.switchCase(
                    Expression.eq(Expression.get("code"), Expression.literal(selectedMassif ?: -1)),
                    Expression.literal(0.45f), Expression.literal(0.15f),
                )
            ),
        )
    }

    // Point choisi
    LaunchedEffect(style, point) {
        val s = style ?: return@LaunchedEffect
        val src = s.getSourceAs<GeoJsonSource>("pick") ?: return@LaunchedEffect
        if (point == null) src.setGeoJson(FeatureCollection.fromFeatures(emptyArray<Feature>()))
        else src.setGeoJson(Point.fromLngLat(point.second, point.first))
    }

    LaunchedEffect(map, centerRequest) {
        val m = map ?: return@LaunchedEffect
        if (centerRequest > 0 && point != null) {
            m.animateCamera(CameraUpdateFactory.newLatLngZoom(LatLng(point.first, point.second), maxOf(m.cameraPosition.zoom, 10.0)))
        }
    }

    AndroidView(factory = { mapView }, modifier = modifier)
}
