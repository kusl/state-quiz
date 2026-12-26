package io.github.kusl.statequiz.data

import android.Manifest
import android.app.Application
import android.hardware.Sensor
import android.hardware.SensorManager
import android.location.Location
import android.location.LocationManager
import android.os.BatteryManager
import android.os.SystemClock
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.kusl.statequiz.data.capture.SnapshotCapturer
import io.github.kusl.statequiz.domain.CaptureStatus
import io.github.kusl.statequiz.domain.SensorKind
import java.time.Duration
import kotlinx.coroutines.async
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.yield
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import org.robolectric.shadows.SensorEventBuilder
import org.robolectric.shadows.ShadowSensor
import org.robolectric.shadows.ShadowSystemClock

@RunWith(AndroidJUnit4::class)
class SnapshotCapturerTest {
    private val app = ApplicationProvider.getApplicationContext<Application>()
    private val locations = shadowOf(app.getSystemService(LocationManager::class.java))
    private val sensors = shadowOf(app.getSystemService(SensorManager::class.java))
    private val capturer = SnapshotCapturer(app)

    private fun allow() {
        shadowOf(app).grantPermissions(Manifest.permission.ACCESS_COARSE_LOCATION, Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACTIVITY_RECOGNITION)
        locations.setLocationEnabled(true)
        locations.setProviderEnabled(LocationManager.GPS_PROVIDER, true)
    }

    private fun fix(minutesOld: Long = 0) = Location(LocationManager.GPS_PROVIDER).apply {
        latitude = 38.9
        longitude = -77.0
        accuracy = 5f
        altitude = 10.0
        speed = 1f
        bearing = 90f
        time = 1_790_000_000_000
        elapsedRealtimeNanos = SystemClock.elapsedRealtimeNanos() - Duration.ofMinutes(minutesOld).toNanos()
    }

    @Test
    fun nothingIsReadWithoutPermission() = runTest {
        val snapshot = capturer.capture()
        assertEquals(CaptureStatus.PermissionDenied, snapshot.location.status)
        assertEquals(SensorKind.entries, snapshot.sensors.map { it.sensor })
        assertTrue(snapshot.sensors.all { it.status == CaptureStatus.Unavailable })
        assertEquals(CaptureStatus.PermissionDenied, capturer.readiness().location)
        assertEquals(0, capturer.readiness().sensors)
    }

    @Test
    fun locationThatIsTurnedOffIsReported() = runTest {
        allow()
        locations.setLocationEnabled(false)
        assertEquals(CaptureStatus.ServicesDisabled, capturer.capture().location.status)
    }

    @Test
    fun aMissingFixIsNotWaitedForAgainRightAway() = runTest {
        allow()
        repeat(10) { assertEquals(CaptureStatus.Timeout, capturer.capture().location.status) }
        assertTrue("Waited $currentTime ms", currentTime in 5_000L..6_000L)
        ShadowSystemClock.advanceBy(Duration.ofSeconds(31))
        capturer.capture()
        assertTrue("Waited $currentTime ms", currentTime >= 10_000L)
    }

    @Test
    fun aRecentFixIsUsedWhenThereIsNoNewOne() = runTest {
        allow()
        locations.setLastKnownLocation(LocationManager.GPS_PROVIDER, fix(minutesOld = 2))
        val reading = capturer.capture().location
        assertEquals(CaptureStatus.Captured, reading.status)
        assertEquals(38.9, checkNotNull(reading.latitude), 1e-9)
        assertEquals(90.0, checkNotNull(reading.bearingDegrees), 1e-9)
        val waited = currentTime
        capturer.prefetchLocation()
        assertEquals(waited, currentTime)
        assertEquals(CaptureStatus.Captured, capturer.readiness().location)
    }

    private fun captureWith(type: Int, vararg values: Float) = runBlocking {
        val sensor = ShadowSensor.newInstance(type)
        sensors.addSensor(sensor)
        val pending = async { capturer.capture() }
        while (!pending.isCompleted) {
            sensors.sendSensorEventToListeners(SensorEventBuilder.newBuilder().setSensor(sensor).setValues(values).build())
            yield()
        }
        sensors.removeSensor(sensor)
        pending.await().sensors.filterNot { it.status == CaptureStatus.Unavailable }.associateBy { it.sensor }
    }

    @Test
    fun eachSensorIsRead() {
        allow()
        locations.setProviderEnabled(LocationManager.GPS_PROVIDER, false)
        assertEquals(CaptureStatus.Captured, capturer.readiness().location)
        assertEquals(listOf(12.5), captureWith(Sensor.TYPE_LIGHT, 12.5f).getValue(SensorKind.Light).values)
        val turned = captureWith(Sensor.TYPE_ROTATION_VECTOR, 0f, 0f, 0f, 1f)
        assertEquals(setOf(SensorKind.RotationVector, SensorKind.Orientation), turned.keys)
        assertEquals(3, turned.getValue(SensorKind.Orientation).values.size)
        assertEquals(CaptureStatus.Error, captureWith(Sensor.TYPE_ROTATION_VECTOR, 1f).getValue(SensorKind.Orientation).status)
        assertEquals(CaptureStatus.Error, captureWith(Sensor.TYPE_PRESSURE, Float.NaN).getValue(SensorKind.Pressure).status)
    }

    @Test
    fun theStepCounterNeedsPermission() {
        assertEquals(CaptureStatus.PermissionDenied, captureWith(Sensor.TYPE_STEP_COUNTER, 5f).getValue(SensorKind.StepCounter).status)
        allow()
        locations.setProviderEnabled(LocationManager.GPS_PROVIDER, false)
        assertEquals(CaptureStatus.Captured, captureWith(Sensor.TYPE_STEP_COUNTER, 5f).getValue(SensorKind.StepCounter).status)
    }

    @Test
    fun theBatteryLevelIsRead() = runTest {
        shadowOf(app.getSystemService(BatteryManager::class.java)).setIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY, 80)
        assertEquals(80, capturer.capture().battery.percent)
    }
}
