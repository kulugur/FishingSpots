package com.miasoft.fishingspots

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.Bundle
import android.util.Log
import android.view.View
import android.widget.EditText
import android.widget.ImageButton
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import androidx.lifecycle.lifecycleScope
import com.google.android.material.floatingactionbutton.FloatingActionButton
import com.yandex.mapkit.Animation
import com.yandex.mapkit.MapKitFactory
import com.yandex.mapkit.geometry.Geo
import com.yandex.mapkit.geometry.Point
import com.yandex.mapkit.geometry.Polyline
import com.yandex.mapkit.map.CameraPosition
import com.yandex.mapkit.map.IconStyle
import com.yandex.mapkit.map.InputListener
import com.yandex.mapkit.map.Map
import com.yandex.mapkit.map.MapObject
import com.yandex.mapkit.map.MapObjectTapListener
import com.yandex.mapkit.map.PlacemarkMapObject
import com.yandex.mapkit.map.PolylineMapObject
import com.yandex.mapkit.mapview.MapView
import com.yandex.mapkit.user_location.UserLocationLayer
import com.yandex.runtime.image.ImageProvider
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import java.util.Locale

class MainActivity : AppCompatActivity() {

    private lateinit var mapView: MapView
    private lateinit var map: Map
    private lateinit var userLocationLayer: UserLocationLayer
    private lateinit var db: AppDatabase
    private lateinit var tvDistanceInfo: TextView
    private lateinit var panelNavigation: View
    private lateinit var btnCancelNavigation: ImageButton
    private lateinit var fabAddCurrentLocation: FloatingActionButton
    private lateinit var fabCenterOnMe: FloatingActionButton

    private var androidLocationManager: LocationManager? = null
    private var isTrackingLocation = false

    private var currentLocation: Point? = null
    private var routePolyline: PolylineMapObject? = null
    private var isCameraMovedToUser = false

    private var targetNavigationPoint: Point? = null
    private var targetSpotName: String = ""

    private val nativeLocationListener = object : LocationListener {
        override fun onLocationChanged(location: Location) {
            currentLocation = Point(location.latitude, location.longitude)

            Log.d("FishingApp", "🛰️ Системный GPS: ${location.latitude}, ${location.longitude}")

            if (!isCameraMovedToUser) {
                isCameraMovedToUser = true
                map.move(
                    CameraPosition(currentLocation!!, 15.0f, 0.0f, 0.0f),
                    Animation(Animation.Type.SMOOTH, 1.0f),
                    null
                )
            }

            redrawRouteLine()
            updateDistanceUI()
        }

        override fun onProviderDisabled(provider: String) {}
        override fun onProviderEnabled(provider: String) {}
        override fun onStatusChanged(provider: String?, status: Int, extras: Bundle?) {}
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        mapView = findViewById(R.id.mapView)
        map = mapView.map
        db = AppDatabase.getDatabase(this)
        tvDistanceInfo = findViewById(R.id.tvDistanceInfo)
        panelNavigation = findViewById(R.id.panelNavigation)
        btnCancelNavigation = findViewById(R.id.btnCancelNavigation)
        fabAddCurrentLocation = findViewById(R.id.fabAddCurrentLocation)
        fabCenterOnMe = findViewById(R.id.fabCenterOnMe)

        androidLocationManager = getSystemService(Context.LOCATION_SERVICE) as LocationManager

        btnCancelNavigation.setOnClickListener { cancelNavigation() }
        fabAddCurrentLocation.setOnClickListener { addSpotAtCurrentLocation() }
        fabCenterOnMe.setOnClickListener { centerOnMe() }

        findViewById<FloatingActionButton>(R.id.fabShowSpots)
            .setOnClickListener { showSavedSpotsDialog() }

        userLocationLayer = MapKitFactory.getInstance().createUserLocationLayer(mapView.mapWindow)
        userLocationLayer.isVisible = true
        userLocationLayer.isHeadingEnabled = true

        loadSavedSpots()
        checkLocationPermission()

        setupMapListeners()
    }

    private fun centerOnMe() {
        val loc = currentLocation
        if (loc != null) {
            map.move(
                CameraPosition(loc, 16.0f, 0.0f, 0.0f),
                Animation(Animation.Type.SMOOTH, 1.0f),
                null
            )
            Toast.makeText(this, "🎯 Вы здесь", Toast.LENGTH_SHORT).show()
        } else {
            Toast.makeText(this, "⚠️ Местоположение не определено", Toast.LENGTH_SHORT).show()
        }
    }

    private fun setupMapListeners() {
        map.addInputListener(object : InputListener {
            override fun onMapTap(map: Map, point: Point) {}
            override fun onMapLongTap(map: Map, point: Point) {
                showSaveSpotDialog(point)
            }
        })
    }

    private fun addSpotAtCurrentLocation() {
        val loc = currentLocation
        if (loc != null) {
            showSaveSpotDialog(loc)
        } else {
            Toast.makeText(this, "⚠️ Местоположение не определено. Подождите GPS...", Toast.LENGTH_LONG).show()
        }
    }

    private fun cancelNavigation() {
        targetNavigationPoint = null
        targetSpotName = ""
        panelNavigation.visibility = View.GONE

        routePolyline?.let {
            map.mapObjects.remove(it)
            routePolyline = null
        }

        Toast.makeText(this, "🛑 Навигация отменена", Toast.LENGTH_SHORT).show()
    }

    private fun showSaveSpotDialog(point: Point) {
        val inputName = EditText(this).apply { hint = "Название (напр. Щучья коряга)" }
        val inputNotes = EditText(this).apply { hint = "Заметки (напр. Глубина 3м, воблер)" }

        AlertDialog.Builder(this)
            .setTitle("Сохранить рыбное место")
            .setView(android.widget.LinearLayout(this).apply {
                orientation = android.widget.LinearLayout.VERTICAL
                setPadding(50, 40, 50, 10)
                addView(inputName)
                addView(inputNotes)
            })
            .setPositiveButton("Сохранить") { _, _ ->
                val name = inputName.text.toString().ifBlank { "Точка ${System.currentTimeMillis()}" }
                val notes = inputNotes.text.toString()

                val newSpot = FishingSpot(
                    name = name,
                    latitude = point.latitude,
                    longitude = point.longitude,
                    notes = notes
                )

                lifecycleScope.launch {
                    db.fishingSpotDao().insert(newSpot)
                }
                Toast.makeText(this, "✅ Точка сохранена!", Toast.LENGTH_SHORT).show()
            }
            .setNegativeButton("Отмена", null)
            .show()
    }

    private fun addMarkerToMap(spot: FishingSpot) {
        Log.d("FishingApp", "📍 РИСУЕМ МАРКЕР: ${spot.name} на ${spot.latitude}, ${spot.longitude}")

        val placemark: PlacemarkMapObject = map.mapObjects.addPlacemark().apply {
            geometry = Point(spot.latitude, spot.longitude)
            setIcon(ImageProvider.fromResource(this@MainActivity, android.R.drawable.ic_menu_mylocation))
            setIconStyle(IconStyle().apply { scale = 1.5f })
            userData = spot
        }

        placemark.addTapListener(object : MapObjectTapListener {
            override fun onMapObjectTap(mapObject: MapObject, point: Point): Boolean {
                showSpotActionsDialog(spot)
                return true
            }
        })
    }

    private fun loadSavedSpots() {
        lifecycleScope.launch {
            db.fishingSpotDao().getAllSpots().collectLatest { spots ->
                Log.d("FishingApp", "🎣 В БАЗЕ НАЙДЕНО ТОЧЕК: ${spots.size}")

                map.mapObjects.clear()
                spots.forEach { spot -> addMarkerToMap(spot) }

                redrawRouteLine()
            }
        }
    }

    private fun showSavedSpotsDialog() {
        lifecycleScope.launch {
            val spotsList = db.fishingSpotDao().getAllSpots().first()

            if (spotsList.isEmpty()) {
                Toast.makeText(this@MainActivity, "Пока нет сохраненных точек", Toast.LENGTH_SHORT).show()
                return@launch
            }

            val spotNames = spotsList.map { it.name }.toTypedArray()

            AlertDialog.Builder(this@MainActivity)
                .setTitle("Ваши рыбные места")
                .setItems(spotNames) { _, which ->
                    showSpotActionsDialog(spotsList[which])
                }
                .setNegativeButton("Закрыть", null)
                .show()
        }
    }

    private fun showSpotActionsDialog(spot: FishingSpot) {
        val actions = arrayOf("🎣 Следовать к точке", "🗑️ Удалить точку")

        AlertDialog.Builder(this)
            .setTitle(spot.name)
            .setItems(actions) { _, which ->
                when (which) {
                    0 -> followToSpot(spot)
                    1 -> confirmDeleteSpot(spot)
                }
            }
            .setNegativeButton("Отмена", null)
            .show()
    }

    private fun confirmDeleteSpot(spot: FishingSpot) {
        AlertDialog.Builder(this)
            .setTitle("Удалить точку?")
            .setMessage("Вы уверены, что хотите удалить \"${spot.name}\"?")
            .setPositiveButton("Удалить") { _, _ -> deleteSpot(spot) }
            .setNegativeButton("Отмена", null)
            .show()
    }

    private fun deleteSpot(spot: FishingSpot) {
        lifecycleScope.launch {
            db.fishingSpotDao().delete(spot)
            Toast.makeText(this@MainActivity, "🗑️ Точка \"${spot.name}\" удалена", Toast.LENGTH_SHORT).show()

            val target = targetNavigationPoint
            if (target != null && target.latitude == spot.latitude && target.longitude == spot.longitude) {
                cancelNavigation()
            }
        }
    }

    private fun followToSpot(spot: FishingSpot) {
        targetNavigationPoint = Point(spot.latitude, spot.longitude)
        targetSpotName = spot.name

        map.move(
            CameraPosition(targetNavigationPoint!!, 16.0f, 0.0f, 0.0f),
            Animation(Animation.Type.SMOOTH, 1.5f),
            null
        )

        redrawRouteLine()
        updateDistanceUI()
    }

    private fun redrawRouteLine() {
        routePolyline?.let {
            map.mapObjects.remove(it)
            routePolyline = null
        }

        val me = currentLocation ?: return
        val target = targetNavigationPoint ?: return

        routePolyline = map.mapObjects.addPolyline(Polyline(listOf(me, target))).apply {
            setStrokeColor(0xFFFF0000.toInt())
            setStrokeWidth(5.0f)
        }
    }

    private fun updateDistanceUI() {
        val target = targetNavigationPoint ?: return
        val me = currentLocation

        if (me != null) {
            val distanceText = formatDistance(Geo.distance(me, target))
            val coordsText = formatCoordinates(me)
            tvDistanceInfo.text = "🎣 $targetSpotName\n📏 $distanceText\n📍 $coordsText"
        } else {
            tvDistanceInfo.text = "🎣 $targetSpotName\n⚠️ Поиск GPS..."
        }
        panelNavigation.visibility = View.VISIBLE
    }

    private fun formatCoordinates(point: Point): String {
        return String.format(Locale.US, "%.6f, %.6f", point.latitude, point.longitude)
    }

    private fun formatDistance(meters: Double): String {
        return if (meters < 1000) {
            "${meters.toInt()} м"
        } else {
            String.format(Locale.getDefault(), "%.1f км", meters / 1000.0)
        }
    }

    override fun onStart() {
        super.onStart()
        MapKitFactory.getInstance().onStart()
        mapView.onStart()
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED) {
            startLocationTracking()
        }
    }

    override fun onStop() {
        if (isTrackingLocation) {
            androidLocationManager?.removeUpdates(nativeLocationListener)
            isTrackingLocation = false
        }
        mapView.onStop()
        MapKitFactory.getInstance().onStop()
        super.onStop()
    }

    private fun startLocationTracking() {
        if (isTrackingLocation) return
        isTrackingLocation = true

        androidLocationManager?.requestLocationUpdates(
            LocationManager.GPS_PROVIDER,
            1000L,
            1f,
            nativeLocationListener
        )
    }

    private fun checkLocationPermission() {
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION) != PackageManager.PERMISSION_GRANTED) {
            ActivityCompat.requestPermissions(
                this,
                arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION),
                101
            )
        } else {
            startLocationTracking()
        }
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == 101 && grantResults.isNotEmpty() && grantResults[0] == PackageManager.PERMISSION_GRANTED) {
            startLocationTracking()
        }
    }
}