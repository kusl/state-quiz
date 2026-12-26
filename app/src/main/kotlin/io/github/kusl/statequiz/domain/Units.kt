package io.github.kusl.statequiz.domain

import java.util.Locale
import kotlin.math.abs

enum class UnitSystem(val areaUnit: String, private val areaPerSqMi: Double) {
    Customary("sq mi", 1.0),
    Metric("km²", 2.589988110336),
    ;

    fun area(squareMiles: Double): String {
        val value = squareMiles * areaPerSqMi
        val digits = when {
            value == 0.0 || value >= 1_000 -> 0
            value >= 10 -> 1
            else -> 2
        }
        return "${decimal(value, digits)} $areaUnit"
    }

    fun density(perSquareMile: Double): String {
        val value = perSquareMile / areaPerSqMi
        return "${decimal(value, if (value < 100) 1 else 0)} per $areaUnit"
    }
}

fun decimal(value: Double, digits: Int): String = String.format(Locale.US, "%,.${digits}f", value)

fun whole(value: Long): String = String.format(Locale.US, "%,d", value)

fun signed(value: Double, digits: Int): String {
    val text = decimal(abs(value), digits)
    return when {
        text.none { it in '1'..'9' } -> text
        value > 0 -> "+$text"
        else -> "−$text"
    }
}

fun signedPercent(value: Double): String = "${signed(value, 1)}%"

fun latitudeText(value: Double): String = "${decimal(abs(value), 2)}° ${if (value < 0) "S" else "N"}"

fun longitudeText(value: Double): String = "${decimal(abs(value), 2)}° ${if (value < 0) "W" else "E"}"
