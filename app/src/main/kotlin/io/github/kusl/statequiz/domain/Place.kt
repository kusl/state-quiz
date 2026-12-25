package io.github.kusl.statequiz.domain

import java.time.LocalDate

enum class PlaceKind { State, District, Territory, City }

data class Admission(val order: Int, val date: LocalDate)

data class Civics(
    val nickname: String,
    val region: String,
    val division: String?,
    val electoralVotes: Int?,
    val admission: Admission?,
    val capitalId: String,
    val largestCityId: String?,
    val cityCount: Int?,
)

data class Place(
    val id: String,
    val name: String,
    val kind: PlaceKind,
    val stateCode: String,
    val stateName: String,
    val population: Long,
    val basePopulation: Long?,
    val landSqMi: Double,
    val waterSqMi: Double,
    val latitude: Double,
    val longitude: Double,
    val civics: Civics? = null,
    val capital: Boolean = false,
) {
    val isCity: Boolean get() = kind == PlaceKind.City
    val label: String get() = if (isCity) "$name, $stateCode" else name
    val density: Double? get() = if (landSqMi > 0) population / landSqMi else null
    val growthPercent: Double?
        get() = basePopulation?.takeIf { it > 0 }?.let { (population - it) * 100.0 / it }
    val degreesWest: Double get() = if (longitude > 0) 360 - longitude else -longitude
}
