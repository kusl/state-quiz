package io.github.kusl.statequiz.data.atlas

import io.github.kusl.statequiz.domain.Admission
import io.github.kusl.statequiz.domain.Atlas
import io.github.kusl.statequiz.domain.Civics
import io.github.kusl.statequiz.domain.DataSource
import io.github.kusl.statequiz.domain.Outline
import io.github.kusl.statequiz.domain.Place
import io.github.kusl.statequiz.domain.PlaceKind
import io.github.kusl.statequiz.domain.Provenance
import java.io.Reader
import java.time.LocalDate
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

fun interface AtlasFiles {
    fun open(name: String): Reader
}

object AtlasParser {
    const val JURISDICTIONS = "jurisdictions.csv"
    const val CITIES = "cities.csv"
    const val OUTLINES = "outlines.json"
    const val SOURCES = "sources.json"

    @Serializable
    private data class OutlineFile(
        val width: Float,
        val height: Float,
        val west: Double,
        val north: Double,
        val lonScale: Double,
        val latScale: Double,
        val rings: List<List<Int>>,
    )

    @Serializable
    private data class SourceFile(val name: String, val url: String, val vintage: String, val sha256: String? = null)

    @Serializable
    private data class SourcesFile(val checked: String, val sources: List<SourceFile>)

    fun parse(files: AtlasFiles): Atlas {
        val jurisdictions = files.rows(JURISDICTIONS, ::jurisdiction)
        val names = jurisdictions.associate { it.stateCode to it.name }
        val capitals = jurisdictions.mapNotNullTo(HashSet()) { it.civics?.capitalId }
        val cities = files.rows(CITIES) { city(it, names, capitals) }
        val outlines = Json.decodeFromString<Map<String, OutlineFile>>(files.open(OUTLINES).use(Reader::readText)).mapValues { (_, it) ->
            Outline(
                it.width,
                it.height,
                it.rings.map(::points),
                Outline.Projection(it.west, it.north, it.lonScale, it.latScale),
            )
        }
        val sources = Json.decodeFromString<SourcesFile>(files.open(SOURCES).use(Reader::readText))
        return Atlas(
            jurisdictions + cities,
            outlines,
            Provenance(sources.checked, sources.sources.map { DataSource(it.name, it.url, it.vintage, it.sha256) }),
        )
    }

    private fun <T> AtlasFiles.rows(name: String, read: (Row) -> T): List<T> = open(name).buffered().useLines { lines ->
        val iterator = lines.iterator()
        val columns = iterator.next().split(',').withIndex().associate { (index, column) -> column to index }
        iterator.asSequence().filter { it.isNotEmpty() }.map { read(Row(columns, it.split(','))) }.toList()
    }

    private class Row(private val columns: Map<String, Int>, private val cells: List<String>) {
        operator fun get(column: String): String = cells[columns.getValue(column)]
        fun optional(column: String): String? = get(column).ifEmpty { null }
    }

    private fun jurisdiction(row: Row) = Place(
        id = row["code"],
        name = row["name"],
        kind = PlaceKind.valueOf(row["kind"]),
        stateCode = row["code"],
        stateName = row["name"],
        population = row["population"].toLong(),
        basePopulation = row.optional("population_2020")?.toLong(),
        landSqMi = row["land_sqmi"].toDouble(),
        waterSqMi = row["water_sqmi"].toDouble(),
        latitude = row["lat"].toDouble(),
        longitude = row["lon"].toDouble(),
        civics = Civics(
            nickname = row["nickname"],
            region = row["region"],
            division = row.optional("division"),
            electoralVotes = row.optional("electoral_votes")?.toInt(),
            admission = row.optional("admission_order")?.let { Admission(it.toInt(), LocalDate.parse(row["admission_date"])) },
            capitalId = row["capital_id"],
            largestCityId = row.optional("largest_city_id"),
            cityCount = row.optional("city_count")?.toInt(),
        ),
    )

    private fun city(row: Row, stateNames: Map<String, String>, capitals: Set<String>): Place {
        val state = row["state"]
        return Place(
            id = row["id"],
            name = row["name"],
            kind = PlaceKind.City,
            stateCode = state,
            stateName = stateNames.getValue(state),
            population = row["population"].toLong(),
            basePopulation = row.optional("population_2020")?.toLong(),
            landSqMi = row["land_sqmi"].toDouble(),
            waterSqMi = row["water_sqmi"].toDouble(),
            latitude = row["lat"].toDouble(),
            longitude = row["lon"].toDouble(),
            capital = row["id"] in capitals,
        )
    }

    private fun points(deltas: List<Int>): FloatArray {
        val result = FloatArray(deltas.size)
        var x = 0
        var y = 0
        for (i in deltas.indices step 2) {
            x += deltas[i]
            y += deltas[i + 1]
            result[i] = x.toFloat()
            result[i + 1] = y.toFloat()
        }
        return result
    }
}
