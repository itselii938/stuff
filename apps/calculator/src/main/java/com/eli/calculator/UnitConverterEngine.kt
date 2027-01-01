package com.eli.calculator

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

data class UnitDef(
    val id: String,
    val symbol: String,
    val name: String,
    val toBase: (Double) -> Double,
    val fromBase: (Double) -> Double
)

enum class ConverterCategory(val label: String) {
    CURRENCY("Currency"),
    LENGTH("Length"),
    MASS("Mass"),
    TEMPERATURE("Temp"),
    AREA("Area"),
    VOLUME("Volume"),
    SPEED("Speed"),
    TIME("Time"),
    DATA("Data"),
    PRESSURE("Pressure"),
    ENERGY("Energy"),
    POWER("Power"),
    FREQUENCY("Frequency"),
    ANGLE("Angle"),
    FUEL("Fuel")
}

object UnitConverterEngine {

    private const val PREFS_NAME = "stuff_currency_rates"
    private const val KEY_RATES_JSON = "rates_json"
    private const val KEY_UPDATED_AT = "updated_at"

    // Default USD-based fallback rates (updated live via Frankfurter ECB API when online)
    private val defaultUsdRates = linkedMapOf(
        "USD" to 1.0,
        "NZD" to 1.68,
        "AUD" to 1.53,
        "EUR" to 0.92,
        "GBP" to 0.79,
        "CAD" to 1.38,
        "JPY" to 153.0,
        "CNY" to 7.24,
        "HKD" to 7.78,
        "SGD" to 1.34,
        "CHF" to 0.88,
        "KRW" to 1390.0,
        "INR" to 84.4,
        "TWD" to 32.5,
        "MXN" to 20.1,
        "BRL" to 5.8,
        "SEK" to 10.7,
        "NOK" to 11.0,
        "ZAR" to 18.1,
        "THB" to 34.5
    )

    private val currencyNames = mapOf(
        "USD" to "US Dollar",
        "NZD" to "New Zealand Dollar",
        "AUD" to "Australian Dollar",
        "EUR" to "Euro",
        "GBP" to "British Pound",
        "CAD" to "Canadian Dollar",
        "JPY" to "Japanese Yen",
        "CNY" to "Chinese Yuan",
        "HKD" to "Hong Kong Dollar",
        "SGD" to "Singapore Dollar",
        "CHF" to "Swiss Franc",
        "KRW" to "South Korean Won",
        "INR" to "Indian Rupee",
        "TWD" to "Taiwan Dollar",
        "MXN" to "Mexican Peso",
        "BRL" to "Brazilian Real",
        "SEK" to "Swedish Krona",
        "NOK" to "Norwegian Krone",
        "ZAR" to "South African Rand",
        "THB" to "Thai Baht"
    )

    fun loadCachedRates(context: Context): Map<String, Double> {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val raw = prefs.getString(KEY_RATES_JSON, null) ?: return defaultUsdRates
        return runCatching {
            val obj = JSONObject(raw)
            val merged = defaultUsdRates.toMutableMap()
            val keys = obj.keys()
            while (keys.hasNext()) {
                val k = keys.next()
                val v = obj.optDouble(k, Double.NaN)
                if (!v.isNaN() && v > 0.0) merged[k] = v
            }
            merged
        }.getOrDefault(defaultUsdRates)
    }

    suspend fun refreshLiveCurrencyRates(context: Context): Map<String, Double> = withContext(Dispatchers.IO) {
        val cached = loadCachedRates(context)
        runCatching {
            val conn = (URL("https://api.frankfurter.app/latest?from=USD").openConnection() as HttpURLConnection).apply {
                connectTimeout = 5_000
                readTimeout = 5_000
            }
            val body = try {
                conn.inputStream.bufferedReader().use { it.readText() }
            } finally {
                conn.disconnect()
            }
            val ratesObj = JSONObject(body).optJSONObject("rates") ?: return@withContext cached
            val merged = defaultUsdRates.toMutableMap()
            merged["USD"] = 1.0
            val keys = ratesObj.keys()
            while (keys.hasNext()) {
                val k = keys.next()
                val v = ratesObj.optDouble(k, Double.NaN)
                if (!v.isNaN() && v > 0.0) merged[k] = v
            }
            val out = JSONObject()
            merged.forEach { (k, v) -> out.put(k, v) }
            context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .edit()
                .putString(KEY_RATES_JSON, out.toString())
                .putLong(KEY_UPDATED_AT, System.currentTimeMillis())
                .apply()
            merged
        }.getOrDefault(cached)
    }

    private fun linear(id: String, symbol: String, name: String, factorToBase: Double): UnitDef =
        UnitDef(id, symbol, name, { it * factorToBase }, { it / factorToBase })

    fun unitsFor(category: ConverterCategory, currencyRates: Map<String, Double>): List<UnitDef> = when (category) {
        ConverterCategory.CURRENCY -> currencyRates.entries.map { (code, perUsd) ->
            // Base = USD
            UnitDef(
                id = code,
                symbol = code,
                name = currencyNames[code] ?: code,
                toBase = { it / perUsd },
                fromBase = { it * perUsd }
            )
        }
        ConverterCategory.LENGTH -> listOf(
            linear("nm", "nm", "Nanometre", 1e-9),
            linear("um", "µm", "Micrometre", 1e-6),
            linear("mm", "mm", "Millimetre", 1e-3),
            linear("cm", "cm", "Centimetre", 1e-2),
            linear("m", "m", "Metre", 1.0),
            linear("km", "km", "Kilometre", 1000.0),
            linear("in", "in", "Inch", 0.0254),
            linear("ft", "ft", "Foot", 0.3048),
            linear("yd", "yd", "Yard", 0.9144),
            linear("mi", "mi", "Mile", 1609.344),
            linear("nmi", "nmi", "Nautical Mile", 1852.0),
            linear("au", "AU", "Astronomical Unit", 1.495978707e11),
            linear("ly", "ly", "Light Year", 9.46073047258e15)
        )
        ConverterCategory.MASS -> listOf(
            linear("ug", "µg", "Microgram", 1e-9),
            linear("mg", "mg", "Milligram", 1e-6),
            linear("g", "g", "Gram", 1e-3),
            linear("kg", "kg", "Kilogram", 1.0),
            linear("t", "t", "Metric Tonne", 1000.0),
            linear("oz", "oz", "Ounce", 0.028349523125),
            linear("lb", "lb", "Pound", 0.45359237),
            linear("st", "st", "Stone", 6.35029318),
            linear("uston", "US t", "Short Ton (US)", 907.18474)
        )
        ConverterCategory.TEMPERATURE -> listOf(
            UnitDef("c", "°C", "Celsius", { it }, { it }),
            UnitDef("f", "°F", "Fahrenheit", { (it - 32.0) * 5.0 / 9.0 }, { it * 9.0 / 5.0 + 32.0 }),
            UnitDef("k", "K", "Kelvin", { it - 273.15 }, { it + 273.15 }),
            UnitDef("r", "°R", "Rankine", { (it - 491.67) * 5.0 / 9.0 }, { (it + 273.15) * 9.0 / 5.0 })
        )
        ConverterCategory.AREA -> listOf(
            linear("mm2", "mm²", "Square Millimetre", 1e-6),
            linear("cm2", "cm²", "Square Centimetre", 1e-4),
            linear("m2", "m²", "Square Metre", 1.0),
            linear("ha", "ha", "Hectare", 10_000.0),
            linear("km2", "km²", "Square Kilometre", 1_000_000.0),
            linear("in2", "in²", "Square Inch", 0.00064516),
            linear("ft2", "ft²", "Square Foot", 0.09290304),
            linear("yd2", "yd²", "Square Yard", 0.83612736),
            linear("acre", "ac", "Acre", 4046.8564224),
            linear("mi2", "mi²", "Square Mile", 2_589_988.110336)
        )
        ConverterCategory.VOLUME -> listOf(
            linear("ml", "mL", "Millilitre", 1e-3),
            linear("cl", "cL", "Centilitre", 1e-2),
            linear("l", "L", "Litre", 1.0),
            linear("m3", "m³", "Cubic Metre", 1000.0),
            linear("tsp", "tsp", "Teaspoon (US)", 0.00492892159),
            linear("tbsp", "tbsp", "Tablespoon (US)", 0.01478676478),
            linear("floz", "fl oz", "Fluid Ounce (US)", 0.02957352956),
            linear("cup", "cup", "Cup (US)", 0.2365882365),
            linear("pt", "pt", "Pint (US)", 0.473176473),
            linear("qt", "qt", "Quart (US)", 0.946352946),
            linear("gal", "gal", "Gallon (US)", 3.785411784),
            linear("galuk", "gal UK", "Gallon (Imperial)", 4.54609)
        )
        ConverterCategory.SPEED -> listOf(
            linear("ms", "m/s", "Metres / sec", 1.0),
            linear("kmh", "km/h", "Kilometres / hr", 1.0 / 3.6),
            linear("mph", "mph", "Miles / hr", 0.44704),
            linear("fts", "ft/s", "Feet / sec", 0.3048),
            linear("kn", "kn", "Knot", 0.514444444),
            linear("mach", "Mach", "Mach (sea level)", 343.0)
        )
        ConverterCategory.TIME -> listOf(
            linear("ns", "ns", "Nanosecond", 1e-9),
            linear("us", "µs", "Microsecond", 1e-6),
            linear("ms", "ms", "Millisecond", 1e-3),
            linear("s", "s", "Second", 1.0),
            linear("min", "min", "Minute", 60.0),
            linear("hr", "h", "Hour", 3600.0),
            linear("day", "d", "Day", 86400.0),
            linear("wk", "wk", "Week", 604800.0),
            linear("mo", "mo", "Month (30d)", 2_592_000.0),
            linear("yr", "yr", "Year (365d)", 31_536_000.0)
        )
        ConverterCategory.DATA -> listOf(
            linear("b", "b", "Bit", 0.125),
            linear("B", "B", "Byte", 1.0),
            linear("KB", "KB", "Kilobyte (10³)", 1e3),
            linear("MB", "MB", "Megabyte (10⁶)", 1e6),
            linear("GB", "GB", "Gigabyte (10⁹)", 1e9),
            linear("TB", "TB", "Terabyte (10¹²)", 1e12),
            linear("PB", "PB", "Petabyte (10¹⁵)", 1e15),
            linear("KiB", "KiB", "Kibibyte (2¹⁰)", 1024.0),
            linear("MiB", "MiB", "Mebibyte (2²⁰)", 1048576.0),
            linear("GiB", "GiB", "Gibibyte (2³⁰)", 1073741824.0),
            linear("TiB", "TiB", "Tebibyte (2⁴⁰)", 1099511627776.0)
        )
        ConverterCategory.PRESSURE -> listOf(
            linear("pa", "Pa", "Pascal", 1.0),
            linear("kpa", "kPa", "Kilopascal", 1e3),
            linear("mpa", "MPa", "Megapascal", 1e6),
            linear("bar", "bar", "Bar", 1e5),
            linear("mbar", "mbar", "Millibar / hPa", 100.0),
            linear("atm", "atm", "Atmosphere", 101325.0),
            linear("psi", "psi", "Pound / sq in", 6894.757293),
            linear("torr", "mmHg", "Millimetre of Hg", 133.322368)
        )
        ConverterCategory.ENERGY -> listOf(
            linear("j", "J", "Joule", 1.0),
            linear("kj", "kJ", "Kilojoule", 1e3),
            linear("mj", "MJ", "Megajoule", 1e6),
            linear("cal", "cal", "Calorie", 4.184),
            linear("kcal", "kcal", "Kilocalorie", 4184.0),
            linear("wh", "Wh", "Watt-hour", 3600.0),
            linear("kwh", "kWh", "Kilowatt-hour", 3_600_000.0),
            linear("ev", "eV", "Electronvolt", 1.602176634e-19),
            linear("btu", "BTU", "British Thermal Unit", 1055.05585)
        )
        ConverterCategory.POWER -> listOf(
            linear("w", "W", "Watt", 1.0),
            linear("kw", "kW", "Kilowatt", 1e3),
            linear("mw", "MW", "Megawatt", 1e6),
            linear("hp", "hp", "Horsepower (mech)", 745.699872),
            linear("btuh", "BTU/h", "BTU / hour", 0.29307107)
        )
        ConverterCategory.FREQUENCY -> listOf(
            linear("hz", "Hz", "Hertz", 1.0),
            linear("khz", "kHz", "Kilohertz", 1e3),
            linear("mhz", "MHz", "Megahertz", 1e6),
            linear("ghz", "GHz", "Gigahertz", 1e9),
            linear("rpm", "RPM", "Revolutions / min", 1.0 / 60.0)
        )
        ConverterCategory.ANGLE -> listOf(
            linear("deg", "°", "Degree", 1.0),
            linear("rad", "rad", "Radian", 180.0 / Math.PI),
            linear("grad", "grad", "Gradian", 0.9),
            linear("arcmin", "'", "Arcminute", 1.0 / 60.0),
            linear("arcsec", "\"", "Arcsecond", 1.0 / 3600.0),
            linear("rev", "rev", "Revolution", 360.0)
        )
        ConverterCategory.FUEL -> listOf(
            // Base = km/L
            UnitDef("kml", "km/L", "Kilometres / Litre", { it }, { it }),
            UnitDef("l100", "L/100km", "Litres / 100km", { if (it == 0.0) Double.NaN else 100.0 / it }, { if (it == 0.0) Double.NaN else 100.0 / it }),
            UnitDef("mpgus", "mpg US", "Miles / Gallon (US)", { it * 0.425143707 }, { it / 0.425143707 }),
            UnitDef("mpguk", "mpg UK", "Miles / Gallon (UK)", { it * 0.35400619 }, { it / 0.35400619 })
        )
    }

    fun convert(value: Double, from: UnitDef, to: UnitDef): Double {
        val base = from.toBase(value)
        return to.fromBase(base)
    }
}
