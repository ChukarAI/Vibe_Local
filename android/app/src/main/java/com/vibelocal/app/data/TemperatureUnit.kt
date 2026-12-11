package com.vibelocal.app.data

/**
 * Temperature display unit for the drawer live strip and the System
 * Monitor screen. Celsius is the default — the user reads "30" as
 * Celsius. Stored as the enum name in [AppPrefs.temperatureUnit].
 */
enum class TemperatureUnit {
    CELSIUS,
    FAHRENHEIT,
    KELVIN,
}

/** Convert a Celsius reading into this unit. */
fun TemperatureUnit.convert(celsius: Double): Double = when (this) {
    TemperatureUnit.CELSIUS -> celsius
    TemperatureUnit.FAHRENHEIT -> celsius * 9.0 / 5.0 + 32.0
    TemperatureUnit.KELVIN -> celsius + 273.15
}

/** Unit symbol, shown next to the value wherever the unit must be
 * unambiguous (System Monitor screen). The drawer strip shows the
 * bare number by design. */
fun TemperatureUnit.symbol(): String = when (this) {
    TemperatureUnit.CELSIUS -> "°C"
    TemperatureUnit.FAHRENHEIT -> "°F"
    TemperatureUnit.KELVIN -> "K"
}

/** Formatted value with its unit symbol, e.g. "37.0 °C". */
fun TemperatureUnit.format(celsius: Double): String =
    "%.1f %s".format(convert(celsius), symbol())
