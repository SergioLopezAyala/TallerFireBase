package com.example.tallerfirebase.ui

import android.Manifest
import android.content.pm.PackageManager
import android.os.Bundle
import android.view.Menu
import android.view.MenuItem
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.app.ActivityCompat
import androidx.lifecycle.lifecycleScope
import com.example.tallerfirebase.R
import com.example.tallerfirebase.databinding.ActivityMapBinding
import com.example.tallerfirebase.modelo.TrackPoint
import com.example.tallerfirebase.modelo.User
import com.example.tallerfirebase.util.loadCircularMarker
import com.google.android.gms.location.*
import com.google.android.gms.maps.CameraUpdateFactory
import com.google.android.gms.maps.GoogleMap
import com.google.android.gms.maps.SupportMapFragment
import com.google.android.gms.maps.model.*
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.database.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import android.util.Log

class MapActivity : AppCompatActivity() {
    private lateinit var b: ActivityMapBinding
    private var map: GoogleMap? = null
    private val auth by lazy { FirebaseAuth.getInstance() }
    private val db by lazy { FirebaseDatabase.getInstance().reference }

    private val fused by lazy { LocationServices.getFusedLocationProviderClient(this) }
    private lateinit var locReq: LocationRequest
    private var locCb: LocationCallback? = null

    private var myMarker: Marker? = null
    private var myPolyline: Polyline? = null
    private val myPath = mutableListOf<LatLng>()

    private val otherMarkers = mutableMapOf<String, Marker>()
    private val otherPolylines = mutableMapOf<String, Polyline>()
    private val tracksListeners = mutableMapOf<String, ChildEventListener>()
    private val userListeners = mutableMapOf<String, ValueEventListener>()
    private var usersListener: ChildEventListener? = null

    private val permLoc = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { granted ->
        val ok = granted[Manifest.permission.ACCESS_FINE_LOCATION] == true ||
                granted[Manifest.permission.ACCESS_COARSE_LOCATION] == true
        if (!ok) {
            Toast.makeText(this, "Se requiere permiso de ubicación", Toast.LENGTH_LONG).show()
            b.switchOnline.isChecked = false
        } else {
            enableMyLocationLayerIfAllowed()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        try {
            Log.d("MapActivity", "========== INICIANDO MapActivity ==========")
            val myUid = auth.currentUser?.uid
            Log.d("MapActivity", "Mi UID: $myUid")

            b = ActivityMapBinding.inflate(layoutInflater)
            setContentView(b.root)

            setSupportActionBar(b.actionBar)

            val mapFragment =
                supportFragmentManager.findFragmentById(R.id.mapFragment) as? SupportMapFragment
            if (mapFragment == null) {
                Log.e("MapActivity", "Map fragment not found!")
                Toast.makeText(this, "Error: Map fragment not found", Toast.LENGTH_LONG).show()
                return
            }

            mapFragment.getMapAsync { g ->
                Log.d("MapActivity", "✅ Map is ready!")
                map = g
                g.uiSettings.isZoomControlsEnabled = true
                g.uiSettings.isMyLocationButtonEnabled = true
                enableMyLocationLayerIfAllowed()
            }

            b.switchOnline.setOnCheckedChangeListener { _, isChecked ->
                Log.d("MapActivity", "🔄 Switch changed to: $isChecked")
                if (isChecked) {
                    if (map == null) {
                        Toast.makeText(
                            this,
                            "Esperando que el mapa se cargue...",
                            Toast.LENGTH_SHORT
                        ).show()
                        b.switchOnline.isChecked = false
                        return@setOnCheckedChangeListener
                    }
                    startSharing()
                } else {
                    stopSharing()
                }
            }

            locReq = LocationRequest.Builder(Priority.PRIORITY_HIGH_ACCURACY, 5000L)
                .setMinUpdateIntervalMillis(2000L)
                .build()

            // Suscribirse inmediatamente a usuarios
            subscribeOnlineUsers()

        } catch (e: Exception) {
            Log.e("MapActivity", "❌ Error in onCreate", e)
            Toast.makeText(this, "Error: ${e.message}", Toast.LENGTH_LONG).show()
        }
    }

    override fun onCreateOptionsMenu(menu: Menu): Boolean {
        menuInflater.inflate(R.menu.main_menu, menu)
        return true
    }

    override fun onOptionsItemSelected(item: MenuItem): Boolean {
        when (item.itemId) {
            R.id.action_profile -> {
                startActivity(android.content.Intent(this, ProfileActivity::class.java))
                return true
            }

            R.id.action_logout -> {
                stopSharing()
                setOnline(false)
                FirebaseAuth.getInstance().signOut()
                startActivity(android.content.Intent(this, LoginActivity::class.java))
                finish()
                return true
            }
        }
        return super.onOptionsItemSelected(item)
    }

    private fun hasLocationPermission(): Boolean {
        val fine = ActivityCompat.checkSelfPermission(
            this,
            Manifest.permission.ACCESS_FINE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED
        val coarse = ActivityCompat.checkSelfPermission(
            this,
            Manifest.permission.ACCESS_COARSE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED
        return fine || coarse
    }

    private fun requestLocationPermission() {
        permLoc.launch(
            arrayOf(
                Manifest.permission.ACCESS_FINE_LOCATION,
                Manifest.permission.ACCESS_COARSE_LOCATION
            )
        )
    }

    private fun enableMyLocationLayerIfAllowed() {
        val currentMap = map ?: return
        if (hasLocationPermission()) {
            try {
                currentMap.isMyLocationEnabled = true
                Log.d("MapActivity", "✅ My location layer enabled")
            } catch (se: SecurityException) {
                currentMap.isMyLocationEnabled = false
                Log.e("MapActivity", "❌ SecurityException enabling location", se)
            }
        } else {
            requestLocationPermission()
        }
    }

    private fun startSharing() {
        Log.d("MapActivity", "🟢 startSharing() called")
        val uid = auth.currentUser?.uid
        val currentMap = map

        if (uid == null) {
            Toast.makeText(this, "Usuario no autenticado", Toast.LENGTH_SHORT).show()
            b.switchOnline.isChecked = false
            return
        }

        if (currentMap == null) {
            Toast.makeText(this, "Mapa no está listo", Toast.LENGTH_SHORT).show()
            b.switchOnline.isChecked = false
            return
        }

        if (!hasLocationPermission()) {
            requestLocationPermission()
            Toast.makeText(
                this,
                "Otorga permisos de ubicación para iniciar el rastreo",
                Toast.LENGTH_SHORT
            ).show()
            b.switchOnline.isChecked = false
            return
        }

        setOnline(true)
        myPath.clear()
        myPolyline?.remove()
        myPolyline = currentMap.addPolyline(
            PolylineOptions().width(8f).color(0xFF2196F3.toInt()).geodesic(true)
        )

        locCb = object : LocationCallback() {
            override fun onLocationResult(res: LocationResult) {
                val loc = res.lastLocation ?: return
                val p = LatLng(loc.latitude, loc.longitude)
                myPath.add(p)
                myPolyline?.points = myPath

                Log.d("MapActivity", "📍 Mi posición: $p")

                lifecycleScope.launch {
                    val bmp = withContext(Dispatchers.IO) {
                        loadCircularMarker(this@MapActivity, currentUserPhotoUrl())
                    }
                    if (myMarker == null) {
                        myMarker = currentMap.addMarker(
                            MarkerOptions()
                                .position(p)
                                .title("Yo")
                                .icon(BitmapDescriptorFactory.fromBitmap(bmp))
                        )
                        currentMap.animateCamera(CameraUpdateFactory.newLatLngZoom(p, 16f))
                    } else {
                        myMarker!!.position = p
                    }
                }

                db.child("users").child(uid).updateChildren(
                    mapOf(
                        "lat" to loc.latitude,
                        "lng" to loc.longitude
                    )
                )
                val tp = TrackPoint(loc.latitude, loc.longitude, System.currentTimeMillis())
                db.child("tracks").child(uid).push().setValue(tp)
            }
        }

        try {
            fused.requestLocationUpdates(locReq, locCb as LocationCallback, mainLooper)
            Toast.makeText(this, "Compartiendo ubicación", Toast.LENGTH_SHORT).show()
            Log.d("MapActivity", "✅ Location updates started")
        } catch (se: SecurityException) {
            Toast.makeText(this, "Permiso denegado", Toast.LENGTH_LONG).show()
            setOnline(false)
            b.switchOnline.isChecked = false
        }
    }

    private fun stopSharing() {
        Log.d("MapActivity", "🔴 stopSharing() called")
        try {
            locCb?.let {
                fused.removeLocationUpdates(it)
            }
        } catch (e: SecurityException) {
            Log.e("MapActivity", "Error stopping location updates", e)
        }

        locCb = null
        setOnline(false)

        myMarker?.remove()
        myMarker = null

        myPolyline?.remove()
        myPolyline = null

        myPath.clear()

        Toast.makeText(this, "Ubicación dejó de compartirse", Toast.LENGTH_SHORT).show()
    }

    private fun setOnline(v: Boolean) {
        val uid = auth.currentUser?.uid ?: return
        Log.d("MapActivity", "⚡ Setting online=$v for uid=$uid")
        db.child("users").child(uid).child("online").setValue(v)
            .addOnSuccessListener {
                Log.d("MapActivity", "✅ Online status updated successfully")
            }
            .addOnFailureListener { e ->
                Log.e("MapActivity", "❌ Error updating online status", e)
            }

        if (!v) {
            db.child("tracks").child(uid).removeValue()
        }
    }

    // ====== OTROS USUARIOS ======
    private fun subscribeOnlineUsers() {
        val me = auth.currentUser?.uid
        Log.d("MapActivity", "👥 Suscribiendo a usuarios. Mi UID: $me")

        usersListener = object : ChildEventListener {
            override fun onChildAdded(snapshot: DataSnapshot, previousChildName: String?) {
                val user = snapshot.getValue(User::class.java)
                Log.d(
                    "MapActivity",
                    "👤 onChildAdded: ${snapshot.key} -> ${user?.name}, online=${user?.online}"
                )

                if (user == null) {
                    Log.w("MapActivity", "⚠️ Usuario nulo en onChildAdded")
                    return
                }

                if (user.uid == me) {
                    Log.d("MapActivity", "⏭️ Skipping myself")
                    return
                }

                if (!user.online) {
                    Log.d("MapActivity", "⏭️ Usuario ${user.name} no está online")
                    return
                }

                Log.d("MapActivity", "✅ Usuario VÁLIDO conectado: ${user.name} (${user.uid})")
                addOrUpdateUserMarker(user)
                attachTrackListener(user.uid)
                listenToUserPosition(user.uid)
            }

            override fun onChildChanged(snapshot: DataSnapshot, previousChildName: String?) {
                val user = snapshot.getValue(User::class.java)
                Log.d(
                    "MapActivity",
                    "🔄 onChildChanged: ${snapshot.key} -> ${user?.name}, online=${user?.online}"
                )

                if (user == null || user.uid == me) return

                if (user.online) {
                    addOrUpdateUserMarker(user)
                    if (!tracksListeners.containsKey(user.uid)) {
                        attachTrackListener(user.uid)
                    }
                    if (!userListeners.containsKey(user.uid)) {
                        listenToUserPosition(user.uid)
                    }
                } else {
                    Log.d("MapActivity", "❌ Usuario ${user.name} se desconectó")
                    removeUser(user.uid)
                }
            }

            override fun onChildRemoved(snapshot: DataSnapshot) {
                val user = snapshot.getValue(User::class.java)
                Log.d("MapActivity", "🗑️ onChildRemoved: ${user?.name}")
                if (user != null) {
                    removeUser(user.uid)
                }
            }

            override fun onChildMoved(snapshot: DataSnapshot, previousChildName: String?) {}

            override fun onCancelled(error: DatabaseError) {
                Log.e("MapActivity", "❌ Error en subscribeOnlineUsers", error.toException())
                Toast.makeText(this@MapActivity, "Error de conexión", Toast.LENGTH_SHORT).show()
            }
        }

        db.child("users").addChildEventListener(usersListener as ChildEventListener)
        Log.d("MapActivity", "✅ Listener de usuarios agregado")
    }

    private fun listenToUserPosition(uid: String) {
        if (userListeners.containsKey(uid)) {
            Log.d("MapActivity", "⏭️ Ya escuchando posición de $uid")
            return
        }

        Log.d("MapActivity", "👂 Escuchando posición de $uid")

        val listener = object : ValueEventListener {
            override fun onDataChange(snapshot: DataSnapshot) {
                val user = snapshot.getValue(User::class.java)
                if (user == null) {
                    Log.w("MapActivity", "⚠️ Usuario nulo en listenToUserPosition para $uid")
                    return
                }

                if (!user.online) {
                    Log.d("MapActivity", "❌ Usuario $uid ya no está online")
                    removeUser(uid)
                    return
                }

                Log.d(
                    "MapActivity",
                    "📍 Posición actualizada: ${user.name} -> (${user.lat}, ${user.lng})"
                )
                addOrUpdateUserMarker(user)
            }

            override fun onCancelled(error: DatabaseError) {
                Log.e("MapActivity", "❌ Error escuchando posición de $uid", error.toException())
            }
        }

        userListeners[uid] = listener
        db.child("users").child(uid).addValueEventListener(listener)
    }

    private fun removeUser(uid: String) {
        Log.d("MapActivity", "🗑️ Removiendo usuario: $uid")

        otherMarkers.remove(uid)?.remove()
        otherPolylines.remove(uid)?.remove()

        tracksListeners.remove(uid)?.let { listener ->
            db.child("tracks").child(uid).removeEventListener(listener)
        }

        userListeners.remove(uid)?.let { listener ->
            db.child("users").child(uid).removeEventListener(listener)
        }
    }

    private fun addOrUpdateUserMarker(u: User) {
        val currentMap = map
        if (currentMap == null) {
            Log.w("MapActivity", "⚠️ Mapa no listo para agregar marcador de ${u.name}")
            return
        }

        val pos = LatLng(u.lat, u.lng)
        Log.d("MapActivity", "📍 addOrUpdateUserMarker: ${u.name} en $pos")

        lifecycleScope.launch {
            try {
                val bmp = withContext(Dispatchers.IO) {
                    loadCircularMarker(this@MapActivity, u.photoUrl)
                }

                val existing = otherMarkers[u.uid]
                if (existing == null) {
                    val m = currentMap.addMarker(
                        MarkerOptions()
                            .position(pos)
                            .title(u.name)
                            .icon(BitmapDescriptorFactory.fromBitmap(bmp))
                    )
                    if (m != null) {
                        otherMarkers[u.uid] = m
                        Log.d("MapActivity", "✅ Marcador CREADO para: ${u.name}")
                        Toast.makeText(
                            this@MapActivity,
                            "Usuario conectado: ${u.name}",
                            Toast.LENGTH_SHORT
                        ).show()
                    }
                } else {
                    existing.setIcon(BitmapDescriptorFactory.fromBitmap(bmp))
                    existing.position = pos
                    existing.title = u.name
                    Log.d("MapActivity", "🔄 Marcador ACTUALIZADO para: ${u.name}")
                }
            } catch (e: Exception) {
                Log.e("MapActivity", "❌ Error cargando marcador para ${u.name}", e)
            }
        }
    }

    private fun attachTrackListener(uid: String) {
        val currentMap = map ?: return
        if (tracksListeners.containsKey(uid)) {
            Log.d("MapActivity", "⏭Ya escuchando trayectoria de $uid")
            return
        }

        Log.d("MapActivity", "Agregando listener de trayectoria para: $uid")

        // Crear polyline para este usuario con color diferente
        val colors = listOf(
            0xFFFF5722.toInt(), // Naranja
            0xFF4CAF50.toInt(), // Verde
            0xFFFFEB3B.toInt(), // Amarillo
            0xFF9C27B0.toInt(), // Púrpura
            0xFF00BCD4.toInt(), // Cyan
            0xFFFF9800.toInt()  // Naranja oscuro
        )
        val colorIndex = (uid.hashCode() % colors.size).let { if (it < 0) it + colors.size else it }

        val poly = currentMap.addPolyline(
            PolylineOptions()
                .width(6f)
                .color(colors[colorIndex])
                .geodesic(true)
        )
        otherPolylines[uid] = poly
        val points = mutableListOf<LatLng>()

        val l = object: ChildEventListener {
            override fun onChildAdded(s: DataSnapshot, prev: String?) {
                s.getValue(TrackPoint::class.java)?.let { tp ->
                    val point = LatLng(tp.lat, tp.lng)
                    points.add(point)
                    poly.points = ArrayList(points) // Crear nueva lista para forzar actualización
                    Log.d("MapActivity", "➕ Punto agregado a trayectoria de $uid: $point (Total: ${points.size})")
                }
            }

            override fun onChildChanged(s: DataSnapshot, prev: String?) {
                // Por si acaso se actualiza un punto
                s.getValue(TrackPoint::class.java)?.let { tp ->
                    Log.d("MapActivity", "🔄 Punto modificado en trayectoria de $uid")
                }
            }

            override fun onChildRemoved(s: DataSnapshot) {
                // Si se borra la trayectoria completa
                points.clear()
                poly.points = emptyList()
                Log.d("MapActivity", "🧹 Trayectoria limpiada para $uid")
            }

            override fun onChildMoved(s: DataSnapshot, prev: String?) {}

            override fun onCancelled(error: DatabaseError) {
                Log.e("MapActivity", "Error en trayectoria de $uid", error.toException())
            }
        }

        db.child("tracks").child(uid).addChildEventListener(l)
        tracksListeners[uid] = l

        Log.d("MapActivity", "Listener de trayectoria agregado para $uid")
    }
    private suspend fun currentUserPhotoUrl(): String {
        val uid = auth.currentUser?.uid ?: return ""
        return withContext(Dispatchers.IO) {
            try {
                val snap = db.child("users").child(uid).get().await()
                snap.child("photoUrl").getValue(String::class.java) ?: ""
            } catch (e: Exception) {
                Log.e("MapActivity", "Error obteniendo foto", e)
                ""
            }
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        Log.d("MapActivity", "🛑 onDestroy - Limpiando listeners")
        stopSharing()

        usersListener?.let { db.child("users").removeEventListener(it) }

        tracksListeners.forEach { (uid, l) ->
            db.child("tracks").child(uid).removeEventListener(l)
        }

        userListeners.forEach { (uid, l) ->
            db.child("users").child(uid).removeEventListener(l)
        }

        Log.d("MapActivity", "✅ Todos los listeners removidos")
    }
}