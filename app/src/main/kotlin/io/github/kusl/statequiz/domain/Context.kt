package io.github.kusl.statequiz.domain

import kotlinx.serialization.Serializable

@Serializable
enum class CaptureStatus { Captured, PermissionDenied, ServicesDisabled, Unavailable, Timeout, Error }

private fun requireFinite(vararg values: Double?) = require(values.all { it == null || it.isFinite() }) { "Readings must be finite" }

@Serializable
data class LocationReading(
    val status: CaptureStatus,
    val latitude: Double? = null,
    val longitude: Double? = null,
    val accuracyMeters: Double? = null,
    val altitudeMeters: Double? = null,
    val speedMetersPerSecond: Double? = null,
    val bearingDegrees: Double? = null,
    val fixedAt: String? = null,
    val provider: String? = null,
) {
    init {
        requireFinite(latitude, longitude, accuracyMeters, altitudeMeters, speedMetersPerSecond, bearingDegrees)
        if (status == CaptureStatus.Captured) {
            require(latitude != null && latitude in -90.0..90.0) { "A captured location needs a valid latitude" }
            require(longitude != null && longitude in -180.0..180.0) { "A captured location needs a valid longitude" }
        } else {
            require(
                listOf(latitude, longitude, accuracyMeters, altitudeMeters, speedMetersPerSecond, bearingDegrees, fixedAt, provider)
                    .all { it == null },
            ) { "Only a captured location has values" }
        }
    }
}

@Serializable
enum class SensorKind(val unit: String, val axes: Int) {
    Accelerometer("m/s²", 3),
    Gyroscope("rad/s", 3),
    Magnetometer("µT", 3),
    Light("lx", 1),
    RotationVector("", 4),
    Orientation("°", 3),
    Pressure("hPa", 1),
    StepCounter("steps", 1),
    AmbientTemperature("°C", 1),
    RelativeHumidity("%", 1),
}

@Serializable
data class SensorReading(
    val sensor: SensorKind,
    val status: CaptureStatus,
    val values: List<Double> = emptyList(),
    val accuracy: Int? = null,
) {
    init {
        require(values.all(Double::isFinite)) { "Readings must be finite" }
        require((status == CaptureStatus.Captured) == values.isNotEmpty()) { "A sensor has values exactly when captured" }
    }
}

@Serializable
data class BatteryReading(val status: CaptureStatus, val percent: Int? = null, val charging: Boolean? = null) {
    init {
        require((status == CaptureStatus.Captured) == (percent != null)) { "A battery has a level exactly when captured" }
        require(percent == null || percent in 0..100) { "Battery level out of range" }
    }
}

@Serializable
data class ContextSnapshot(val location: LocationReading, val sensors: List<SensorReading>, val battery: BatteryReading)
