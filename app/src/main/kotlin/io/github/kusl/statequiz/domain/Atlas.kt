package io.github.kusl.statequiz.domain

import java.text.Normalizer

class Outline(val width: Float, val height: Float, val rings: List<FloatArray>, private val projection: Projection) {
    data class Projection(val west: Double, val north: Double, val lonScale: Double, val latScale: Double)

    fun locate(place: Place): Pair<Float, Float>? {
        var longitude = place.longitude
        if (longitude - projection.west > 180) longitude -= 360
        if (longitude - projection.west < -180) longitude += 360
        val x = ((longitude - projection.west) * projection.lonScale).toFloat()
        val y = ((projection.north - place.latitude) * projection.latScale).toFloat()
        return (x to y).takeIf { x in -EDGE..width + EDGE && y in -EDGE..height + EDGE }
    }

    private companion object {
        const val EDGE = 12f
    }
}

data class DataSource(val name: String, val url: String, val vintage: String, val sha256: String?)

data class Provenance(val checked: String, val sources: List<DataSource>)

class Atlas(
    val places: List<Place>,
    private val outlines: Map<String, Outline>,
    val provenance: Provenance,
) {
    private val byId = places.associateBy { it.id }
    private val folded = places.map { fold("${it.name} ${it.stateName} ${it.stateCode} ${it.civics?.nickname.orEmpty()}") }

    val jurisdictions: List<Place> = places.filterNot { it.isCity }.sortedBy { it.name }
    val cities: List<Place> = places.filter { it.isCity }.sortedWith(compareByDescending<Place> { it.population }.thenBy { it.id })
    private val pools = HashMap<Pool, List<Place>>()

    operator fun get(id: String): Place? = byId[id]

    fun outline(place: Place): Outline? = outlines[place.stateCode]

    @Synchronized
    fun pool(pool: Pool): List<Place> = pools.getOrPut(pool) { select(pool) }

    private fun select(pool: Pool): List<Place> = when (pool) {
        Pool.States -> jurisdictions.filter { it.kind != PlaceKind.Territory }
        Pool.Everywhere -> jurisdictions
        Pool.Territories -> jurisdictions.filter { it.kind == PlaceKind.Territory }
        Pool.Capitals -> cities.filter { it.capital }
        Pool.AllCities -> cities
        else -> pool.topCount?.let(cities::take) ?: cities.filter { it.stateCode == pool.stateCode }
    }

    fun search(query: String, limit: Int = 60): List<Place> {
        val terms = fold(query).split(' ').filter { it.isNotEmpty() }
        if (terms.isEmpty()) return emptyList()
        return places.indices.asSequence()
            .filter { index -> terms.all { term -> folded[index].startsWithWord(term) } }
            .map { places[it] }
            .sortedWith(
                compareByDescending<Place> { fold(it.name) == terms.joinToString(" ") }
                    .thenByDescending { fold(it.name).startsWith(terms.first()) }
                    .thenBy { it.isCity }
                    .thenByDescending { it.population },
            )
            .take(limit)
            .toList()
    }

    companion object {
        private val Marks = Regex("\\p{M}+")
        private val Separators = Regex("[^a-z0-9]+")

        fun fold(text: String): String = Normalizer.normalize(text, Normalizer.Form.NFD)
            .replace(Marks, "")
            .lowercase()
            .replace("'", "")
            .replace("ʻ", "")
            .replace(Separators, " ")
            .trim()

        private fun String.startsWithWord(term: String): Boolean = startsWith(term) || contains(" $term")
    }
}
