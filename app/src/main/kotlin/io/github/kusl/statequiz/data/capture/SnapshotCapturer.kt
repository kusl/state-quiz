package io.github.kusl.statequiz.data.capture

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.location.Location
import android.location.LocationManager
import android.os.BatteryManager
import android.os.Build
import android.os.CancellationSignal
import android.os.SystemClock
import androidx.core.content.ContextCompat
import androidx.core.location.LocationManagerCompat
import io.github.kusl.statequiz.domain.BatteryReading
import io.github.kusl.statequiz.domain.CaptureStatus
import io.github.kusl.statequiz.domain.ContextCapturer
import io.github.kusl.statequiz.domain.ContextSnapshot
import io.github.kusl.statequiz.domain.LocationReading
import io.github.kusl.statequiz.domain.SensorKind
import io.github.kusl.statequiz.domain.SensorReading
import io.github.kusl.statequiz.domain.utcText
import io.github.kusl.statequiz.logging.Logger
import kotlin.coroutines.resume
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeoutOrNull

data class Readiness(val location: CaptureStatus, val sensors: Int, val steps: CaptureStatus)

class SnapshotCapturer(context: Context) : ContextCapturer {
    private val app = context.applicationContext
    private val sensorManager = app.getSystemService(SensorManager::class.java)
    private val locationManager = app.getSystemService(LocationManager::class.java)
    private val fixing = Mutex()
    private val log = Logger("Capture")
    private var lastFix: Location? = null
    private var lastMiss: Long? = null

    override suspend fun capture(): ContextSnapshot = coroutineScope {
        val location = async { location() }
        val sensors = async { sensors() }
        ContextSnapshot(location.await(), sensors.await(), battery()).also { snapshot ->
            val sensed = snapshot.sensors.joinToString { "${it.sensor} ${it.status}" }
            log.d("Location ${snapshot.location.status}, battery ${snapshot.battery.status}, $sensed")
        }
    }

    suspend fun prefetchLocation() {
        location()
    }

    fun readiness(): Readiness = Readiness(
        location = locationObstacle() ?: CaptureStatus.Captured,
        sensors = SensorKind.entries.count { sensorManager?.getDefaultSensor(androidType(it)) != null },
        steps = when {
            sensorManager?.getDefaultSensor(Sensor.TYPE_STEP_COUNTER) == null -> CaptureStatus.Unavailable
            mayCountSteps() -> CaptureStatus.Captured
            else -> CaptureStatus.PermissionDenied
        },
    )

    private fun granted(permission: String) = ContextCompat.checkSelfPermission(app, permission) == PackageManager.PERMISSION_GRANTED

    private fun mayCountSteps() = Build.VERSION.SDK_INT < 29 || granted(Manifest.permission.ACTIVITY_RECOGNITION)

    private fun locationObstacle(): CaptureStatus? = when {
        !granted(Manifest.permission.ACCESS_COARSE_LOCATION) && !granted(Manifest.permission.ACCESS_FINE_LOCATION) -> CaptureStatus.PermissionDenied
        locationManager == null -> CaptureStatus.Unavailable
        !LocationManagerCompat.isLocationEnabled(locationManager) -> CaptureStatus.ServicesDisabled
        else -> null
    }

    private suspend fun location(): LocationReading = fixing.withLock {
        locationObstacle()?.let { return LocationReading(it) }
        val manager = locationManager ?: return LocationReading(CaptureStatus.Unavailable)
        lastFix?.takeIf { it.ageMillis() < REUSE_MILLIS }?.let { return reading(it) }
        lastMiss?.takeIf { SystemClock.elapsedRealtime() - it < RETRY_MILLIS }?.let { return LocationReading(CaptureStatus.Timeout) }
        try {
            val providers = providers(manager)
            if (providers.isEmpty()) return LocationReading(CaptureStatus.Unavailable)
            val fix = withTimeoutOrNull(LOCATION_TIMEOUT_MILLIS) { firstFix(manager, providers) } ?: lastKnown(manager, providers)
            lastFix = fix ?: lastFix
            lastMiss = if (fix == null) SystemClock.elapsedRealtime() else null
            if (fix == null) log.w("No location from $providers, so the next try waits ${RETRY_MILLIS / 1_000} seconds")
            if (fix == null) LocationReading(CaptureStatus.Timeout) else reading(fix)
        } catch (e: CancellationException) {
            throw e
        } catch (_: SecurityException) {
            LocationReading(CaptureStatus.PermissionDenied)
        } catch (e: Exception) {
            log.w("Location failed", e)
            LocationReading(CaptureStatus.Error)
        }
    }

    private fun Location.ageMillis() = SystemClock.elapsedRealtime() - elapsedRealtimeNanos / 1_000_000

    private fun providers(manager: LocationManager): List<String> {
        val wanted = buildList {
            if (Build.VERSION.SDK_INT >= 31) add(LocationManager.FUSED_PROVIDER)
            if (granted(Manifest.permission.ACCESS_FINE_LOCATION)) add(LocationManager.GPS_PROVIDER)
            add(LocationManager.NETWORK_PROVIDER)
        }
        return wanted.filter { it in manager.allProviders && manager.isProviderEnabled(it) }
    }

    private suspend fun firstFix(manager: LocationManager, providers: List<String>): Location? = coroutineScope {
        val answers = Channel<Location?>(providers.size)
        val jobs = providers.map { provider -> launch { answers.send(currentLocation(manager, provider)) } }
        var fix: Location? = null
        for (ignored in providers) {
            fix = answers.receive()
            if (fix != null) break
        }
        jobs.forEach { it.cancel() }
        fix
    }

    @SuppressLint("MissingPermission")
    private suspend fun currentLocation(manager: LocationManager, provider: String): Location? = suspendCancellableCoroutine { continuation ->
        val signal = CancellationSignal()
        continuation.invokeOnCancellation { signal.cancel() }
        LocationManagerCompat.getCurrentLocation(manager, provider, signal, ContextCompat.getMainExecutor(app)) { location ->
            if (continuation.isActive) continuation.resume(location)
        }
    }

    @SuppressLint("MissingPermission")
    private fun lastKnown(manager: LocationManager, providers: List<String>): Location? = providers
        .mapNotNull(manager::getLastKnownLocation)
        .filter { it.ageMillis() < LAST_KNOWN_MILLIS }
        .minByOrNull { it.ageMillis() }

    private fun reading(fix: Location) = LocationReading(
        status = CaptureStatus.Captured,
        latitude = fix.latitude,
        longitude = fix.longitude,
        accuracyMeters = if (fix.hasAccuracy()) fix.accuracy.toDouble() else null,
        altitudeMeters = if (fix.hasAltitude()) fix.altitude else null,
        speedMetersPerSecond = if (fix.hasSpeed()) fix.speed.toDouble() else null,
        bearingDegrees = if (fix.hasBearing()) fix.bearing.toDouble() else null,
        fixedAt = utcText(fix.time),
        provider = fix.provider,
    )

    private suspend fun sensors(): List<SensorReading> = coroutineScope {
        val direct = (SensorKind.entries - SensorKind.Orientation).map { async { sample(it) } }.awaitAll()
        (direct + orientation(direct.first { it.sensor == SensorKind.RotationVector })).sortedBy { it.sensor }
    }

    private suspend fun sample(kind: SensorKind): SensorReading {
        val manager = sensorManager ?: return SensorReading(kind, CaptureStatus.Unavailable)
        val sensor = manager.getDefaultSensor(androidType(kind)) ?: return SensorReading(kind, CaptureStatus.Unavailable)
        if (kind == SensorKind.StepCounter && !mayCountSteps()) return SensorReading(kind, CaptureStatus.PermissionDenied)
        return try {
            val (values, accuracy) = withTimeoutOrNull(SENSOR_TIMEOUT_MILLIS) { firstEvent(manager, sensor) }
                ?: return SensorReading(kind, CaptureStatus.Timeout)
            val readings = values.take(kind.axes).map(Float::toDouble)
            if (readings.isEmpty() || !readings.all(Double::isFinite)) {
                SensorReading(kind, CaptureStatus.Error)
            } else {
                SensorReading(kind, CaptureStatus.Captured, readings, accuracy)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            log.w("$kind failed", e)
            SensorReading(kind, CaptureStatus.Error)
        }
    }

    private suspend fun firstEvent(manager: SensorManager, sensor: Sensor): Pair<FloatArray, Int> = suspendCancellableCoroutine { continuation ->
        val listener = object : SensorEventListener {
            override fun onSensorChanged(event: SensorEvent) {
                manager.unregisterListener(this)
                if (continuation.isActive) continuation.resume(event.values.copyOf() to event.accuracy)
            }

            override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit
        }
        continuation.invokeOnCancellation { manager.unregisterListener(listener) }
        check(manager.registerListener(listener, sensor, SensorManager.SENSOR_DELAY_GAME)) { "The sensor refused to start" }
    }

    private fun orientation(rotation: SensorReading): SensorReading {
        if (rotation.status != CaptureStatus.Captured) return SensorReading(SensorKind.Orientation, rotation.status)
        if (rotation.values.size < 3) return SensorReading(SensorKind.Orientation, CaptureStatus.Error)
        val matrix = FloatArray(9)
        SensorManager.getRotationMatrixFromVector(matrix, rotation.values.map(Double::toFloat).toFloatArray())
        val angles = SensorManager.getOrientation(matrix, FloatArray(3)).map { Math.toDegrees(it.toDouble()) }
        return SensorReading(SensorKind.Orientation, CaptureStatus.Captured, angles, rotation.accuracy)
    }

    private fun androidType(kind: SensorKind): Int = when (kind) {
        SensorKind.Accelerometer -> Sensor.TYPE_ACCELEROMETER
        SensorKind.Gyroscope -> Sensor.TYPE_GYROSCOPE
        SensorKind.Magnetometer -> Sensor.TYPE_MAGNETIC_FIELD
        SensorKind.Light -> Sensor.TYPE_LIGHT
        SensorKind.RotationVector, SensorKind.Orientation -> Sensor.TYPE_ROTATION_VECTOR
        SensorKind.Pressure -> Sensor.TYPE_PRESSURE
        SensorKind.StepCounter -> Sensor.TYPE_STEP_COUNTER
        SensorKind.AmbientTemperature -> Sensor.TYPE_AMBIENT_TEMPERATURE
        SensorKind.RelativeHumidity -> Sensor.TYPE_RELATIVE_HUMIDITY
    }

    private fun battery(): BatteryReading {
        val manager = app.getSystemService(BatteryManager::class.java) ?: return BatteryReading(CaptureStatus.Unavailable)
        val percent = manager.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY)
        return if (percent in 0..100) {
            BatteryReading(CaptureStatus.Captured, percent, manager.isCharging)
        } else {
            BatteryReading(CaptureStatus.Unavailable)
        }
    }

    private companion object {
        const val REUSE_MILLIS = 5 * 60_000L
        const val RETRY_MILLIS = 30_000L
        const val LAST_KNOWN_MILLIS = 10 * 60_000L
        const val LOCATION_TIMEOUT_MILLIS = 5_000L
        const val SENSOR_TIMEOUT_MILLIS = 800L
    }
}
