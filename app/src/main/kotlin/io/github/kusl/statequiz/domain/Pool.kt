package io.github.kusl.statequiz.domain

@JvmInline
value class Pool private constructor(val id: String) {
    val isCities: Boolean get() = !id.startsWith(JURISDICTIONS)
    val stateCode: String? get() = id.removePrefix(IN_STATE).takeIf { id.startsWith(IN_STATE) }
    val topCount: Int? get() = id.removePrefix(TOP).takeIf { id.startsWith(TOP) }?.toIntOrNull()

    override fun toString(): String = id

    companion object {
        private const val JURISDICTIONS = "places:"
        private const val TOP = "cities:top-"
        private const val IN_STATE = "cities:in-"
        private val Code = Regex("[A-Z]{2}")

        val States = Pool("places:states")
        val Everywhere = Pool("places:all")
        val Territories = Pool("places:territories")
        val Capitals = Pool("cities:capitals")
        val AllCities = Pool("cities:all")
        val TopCities = listOf(100, 500, 2_000).map(::top)

        val jurisdictionPools = listOf(States, Everywhere, Territories)
        val cityPools = listOf(Capitals) + TopCities + AllCities

        fun top(count: Int) = Pool("$TOP$count")

        fun inState(code: String): Pool {
            require(Code.matches(code)) { "Not a state code: $code" }
            return Pool("$IN_STATE$code")
        }

        fun parse(id: String): Pool? = (jurisdictionPools + cityPools).firstOrNull { it.id == id }
            ?: id.removePrefix(IN_STATE).takeIf { id.startsWith(IN_STATE) && Code.matches(it) }?.let(::inState)
    }
}
