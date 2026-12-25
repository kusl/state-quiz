package io.github.kusl.statequiz.domain

import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.ln

private val AdmissionDate = DateTimeFormatter.ofPattern("MMMM d, uuuu", Locale.US)

enum class Topic(
    private val logOffset: Double? = null,
    val lowerWins: Boolean = false,
    val citiesHaveIt: Boolean = true,
    val valueOf: (Place) -> Double?,
) {
    Population(logOffset = 0.0, valueOf = { it.population.toDouble() }),
    LandArea(logOffset = 0.0, valueOf = { it.landSqMi }),
    WaterArea(logOffset = 0.1, valueOf = { it.waterSqMi }),
    Density(logOffset = 0.0, valueOf = Place::density),
    Growth(valueOf = Place::growthPercent),
    North(valueOf = { it.latitude }),
    West(valueOf = Place::degreesWest),
    Admission(lowerWins = true, citiesHaveIt = false, valueOf = { it.civics?.admission?.date?.toEpochDay()?.toDouble() }),
    CityCount(logOffset = 1.0, citiesHaveIt = false, valueOf = { it.civics?.cityCount?.toDouble() }),
    ;

    fun position(value: Double): Double = logOffset?.let { ln((value + it).coerceAtLeast(MIN_LOG_INPUT)) } ?: value

    fun format(place: Place, units: UnitSystem): String? {
        val value = valueOf(place) ?: return null
        return when (this) {
            Population -> whole(place.population)
            LandArea, WaterArea -> units.area(value)
            Density -> units.density(value)
            Growth -> signedPercent(value)
            North -> latitudeText(place.latitude)
            West -> longitudeText(place.longitude)
            Admission -> place.civics?.admission?.let { "#${it.order} · ${it.date.format(AdmissionDate)}" }
            CityCount -> whole(value.toLong())
        }
    }

    fun winner(first: Place, second: Place): Place {
        val a = requireNotNull(valueOf(first))
        val b = requireNotNull(valueOf(second))
        require(a != b) { "${first.id} and ${second.id} tie on $name" }
        return if ((a > b) != lowerWins) first else second
    }

    companion object {
        private const val MIN_LOG_INPUT = 1e-6

        fun forPool(pool: Pool): List<Topic> = when {
            pool.isCities -> entries.filter { it.citiesHaveIt }
            pool == Pool.Territories -> entries.filter { it.citiesHaveIt && it != Growth }
            else -> entries
        }
    }
}
