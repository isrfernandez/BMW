package com.cockpitf30.nav

import android.content.Context
import com.cockpitf30.R
import com.cockpitf30.fuel.FuelRepository
import com.cockpitf30.weather.DayForecast
import com.cockpitf30.weather.Forecast
import com.cockpitf30.weather.HourForecast
import com.cockpitf30.weather.RoutePoint
import com.cockpitf30.weather.RouteWeather
import com.cockpitf30.weather.WeatherRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import java.io.File
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import kotlin.math.PI
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * 1.0.125: todo lo que enseña la demo sobre la ruta de Madrid va aquí dentro: monumentos, dónde
 * comer y dormir, radares, gasolineras y tiempo. Antes la demo movía la posición a Madrid pero
 * preguntaba a los servicios de verdad: si aún no habían contestado decía los restaurantes de donde
 * estuviera aparcado el coche, y la pantalla de Turismo se quedaba en «Buscando…».
 *
 * Los monumentos existen; los restaurantes, los alojamientos, los precios, los radares y el tiempo
 * son inventados. Lo único que se pide a Internet son las fotos de los monumentos (en la intro, y se
 * guardan): si no llegan, la demo sigue igual sin ellas.
 */
object DemoData {
    /** Prefijo de los identificadores de la demo. */
    const val PREFIX = "demo."

    /** [article]: el artículo de Wikipedia de donde sale la foto, o «File:…» de Commons si la suya es un logotipo o un mapa. */
    private class Sight(val id: String, val kind: String, val name: String, val lat: Double, val lon: Double, val article: String, val fame: Int, val text: String)

    private val SIGHTS = listOf(
        Sight("prado", "museum", "Museo del Prado", 40.41389, -3.69222, "Museo del Prado", 40,
            "El Museo del Prado es uno de los museos de pintura más importantes del mundo. Abrió en 1819 y guarda obras maestras de Velázquez, Goya, El Greco, Tiziano y El Bosco, como Las meninas o El jardín de las delicias. El edificio, de Juan de Villanueva, se pensó al principio como gabinete de ciencias naturales."),
        Sight("cibeles", "monument", "Fuente de Cibeles", 40.41933, -3.69309, "Fuente de Cibeles", 32,
            "La diosa Cibeles va en un carro tirado por dos leones. La diseñó Ventura Rodríguez en tiempos de Carlos III y es uno de los símbolos de Madrid. Aquí celebra sus títulos el Real Madrid."),
        Sight("alcala", "city_gate", "Puerta de Alcalá", 40.42002, -3.68873, "Puerta de Alcalá", 34,
            "La Puerta de Alcalá la levantó Francisco Sabatini por encargo de Carlos III y se terminó en 1778. Tiene cinco vanos, y las dos caras no son iguales: cambia la decoración de un lado al otro."),
        Sight("reina", "museum", "Museo Reina Sofía", 40.40857, -3.69400, "File:Madrid - Museo Nacional Centro de Arte Reina Sofía (MNCARS) 03.JPG", 36,
            "El Museo Reina Sofía está dedicado al arte del siglo veinte y al contemporáneo. Ocupa un antiguo hospital, y su obra más famosa es el Guernica, de Picasso."),
        Sight("cristal", "palace", "Palacio de Cristal del Retiro", 40.41356, -3.68206, "Palacio de Cristal del Retiro", 24,
            "El Palacio de Cristal está en el parque del Retiro, junto a un pequeño lago. Lo proyectó Ricardo Velázquez Bosco en 1887 como invernadero de plantas tropicales."),
        Sight("thyssen", "museum", "Museo Thyssen-Bornemisza", 40.41604, -3.69493, "Museo Thyssen-Bornemisza", 30,
            "El Museo Thyssen-Bornemisza abrió en 1992 en el palacio de Villahermosa. Repasa la pintura occidental desde los primitivos italianos hasta el arte pop."),
        Sight("neptuno", "monument", "Fuente de Neptuno", 40.41525, -3.69416, "Fuente de Neptuno (Madrid)", 18,
            "El dios del mar va sobre un carro en forma de concha tirado por caballos marinos. También es idea de Ventura Rodríguez, y es el sitio donde celebra sus títulos el Atlético de Madrid."),
        Sight("botanico", "attraction", "Real Jardín Botánico", 40.41087, -3.69140, "Real Jardín Botánico de Madrid", 20,
            "El Real Jardín Botánico está en el paseo del Prado desde 1781, por orden de Carlos III. Tiene miles de especies de plantas repartidas en terrazas."),
        Sight("biblioteca", "attraction", "Biblioteca Nacional de España", 40.42382, -3.69022, "Biblioteca Nacional de España", 22,
            "La Biblioteca Nacional la fundó Felipe V como biblioteca pública de palacio. Guarda millones de libros, manuscritos, mapas y grabados."),
        Sight("sorolla", "museum", "Museo Sorolla", 40.43540, -3.69254, "Museo Sorolla", 16,
            "El Museo Sorolla está en la casa donde vivió y pintó Joaquín Sorolla, con su estudio y un jardín que diseñó él mismo."),
        Sight("ciencias", "museum", "Museo Nacional de Ciencias Naturales", 40.44103, -3.69028, "Museo Nacional de Ciencias Naturales", 12,
            "El Museo Nacional de Ciencias Naturales es uno de los más antiguos de España. Tiene minerales, fósiles, animales y esqueletos de dinosaurio."),
        Sight("bernabeu", "attraction", "Estadio Santiago Bernabéu", 40.45306, -3.68835, "File:Estadio Santiago Bernabéu - Real Madrid-Real Sociedad.jpg", 38,
            "El Santiago Bernabéu es el estadio del Real Madrid. Se inauguró en 1947 y aquí se jugó la final del Mundial de 1982."),
        Sight("kio", "tower", "Puerta de Europa", 40.46639, -3.68778, "Puerta de Europa", 20,
            "La Puerta de Europa son dos torres inclinadas quince grados, una hacia la otra, en la plaza de Castilla. Se terminaron en 1996 y miden unos ciento quince metros."),
    )

    /** Los sitios de interés (en «Wikidata» llevan su propio identificador, para la popularidad). */
    val sights: List<Poi> = SIGHTS.map {
        Poi(PREFIX + it.id, it.lat, it.lon, AlertCategory.TOURISM, it.kind, it.name, null, PREFIX + it.id)
    }
    /** El del aviso con foto de la escena «la seguridad manda». */
    val prado: Poi get() = sights.first()

    private fun eat(id: String, tag: String, name: String, detail: String, lat: Double, lon: Double, score: Int, street: String, hours: String, features: List<String>, text: String) = Stay(
        PREFIX + id, lat, lon, if (tag == "restaurant") StayKind.EAT else StayKind.DRINK, tag, name, detail,
        phone = "910 000 000 (de ejemplo)", score = score, address = "$street · Madrid", hours = hours, website = "https://www.athoox.example/$id", features = features, description = text,
    )

    private fun sleep(id: String, tag: String, name: String, detail: String?, lat: Double, lon: Double, score: Int, street: String, features: List<String>, text: String) = Stay(
        PREFIX + id, lat, lon, if (tag == "camp_site") StayKind.CAMP else StayKind.SLEEP, tag, name, detail,
        phone = "910 000 000 (de ejemplo)", score = score, address = "$street · Madrid", hours = "24/7", website = "https://www.athoox.example/$id", features = features, description = text,
    )

    /** Dónde comer y dormir: nombres inventados, repartidos por el recorrido para que siempre haya alguno delante. */
    val stays: List<Stay> = listOf(
        eat("sexta", "restaurant", "La Sexta Marcha", "cocina española", 40.4152, -3.6929, 7, "Paseo del Prado", "Mo-Su 13:00-16:00, 20:00-23:30", listOf("Terraza", "Aparcamiento"), "Cocido, croquetas y sobremesa larga. Sitio inventado para la demo."),
        eat("volante", "restaurant", "El Volante", "tapas", 40.4218, -3.6917, 6, "Paseo de Recoletos", "Mo-Su 12:00-24:00", listOf("Terraza", "Para llevar"), "Tapas y raciones con mucha dirección. Sitio inventado para la demo."),
        eat("rinones", "restaurant", "Los Dos Riñones", "asador", 40.4272, -3.6893, 7, "Paseo de la Castellana", "Tu-Su 13:00-16:30, 20:30-23:30", listOf("Se puede reservar", "Aire acondicionado"), "Carnes a la brasa con parrilla doble, como manda la marca. Sitio inventado para la demo."),
        eat("curva", "restaurant", "Curva Rápida", "pizzería", 40.4329, -3.6888, 5, "Paseo de la Castellana", "Mo-Su 13:00-24:00", listOf("Para llevar", "Opciones vegetarianas"), "Masa fina y horno de leña. Sitio inventado para la demo."),
        eat("ralenti", "cafe", "Café Ralentí", "cafetería", 40.4362, -3.6901, 4, "Glorieta de Emilio Castelar", "Mo-Fr 08:00-20:00; Sa 09:00-14:00", listOf("Wifi", "Terraza"), "Café tranquilo y tarta de queso. Sitio inventado para la demo."),
        eat("marea", "restaurant", "Barlovento", "marisquería", 40.4420, -3.6911, 6, "Paseo de la Castellana", "Tu-Su 13:00-16:00, 20:30-23:30", listOf("Se puede reservar"), "Pescado del día y arroces. Sitio inventado para la demo."),
        eat("caja", "bar", "La Caja de Cambios", "bocadillos", 40.4494, -3.6912, 4, "Calle de Orense", "Mo-Sa 08:00-23:00", listOf("Para llevar"), "Bocadillos de calamares en seis velocidades. Sitio inventado para la demo."),
        eat("turbo", "restaurant", "Turbo Sushi", "sushi", 40.4561, -3.6901, 5, "Paseo de la Castellana", "Mo-Su 13:00-16:00, 20:00-24:00", listOf("A domicilio", "Sin gluten"), "Barra japonesa que sirve muy deprisa. Sitio inventado para la demo."),
        eat("meta", "restaurant", "La Meta", "cocina mediterránea", 40.4642, -3.6884, 6, "Plaza de Castilla", "Mo-Su 13:00-23:30", listOf("Terraza", "Accesible"), "Con vistas a las torres. Sitio inventado para la demo."),
        sleep("luces", "hotel", "Hotel Luces Largas", "4 estrellas", 40.4181, -3.6938, 7, "Paseo del Prado", listOf("Wifi", "Aparcamiento", "96 habitaciones"), "Habitaciones silenciosas y desayuno hasta mediodía. Sitio inventado para la demo."),
        sleep("ultima", "hotel", "Gran Hotel Última Curva", "5 estrellas", 40.4306, -3.6890, 8, "Paseo de la Castellana", listOf("Wifi", "Piscina", "Aparcamiento", "Aire acondicionado"), "Azotea con piscina sobre la Castellana. Sitio inventado para la demo."),
        sleep("intermitente", "guest_house", "Hostal El Intermitente", null, 40.4392, -3.6917, 4, "Calle de Ríos Rosas", listOf("Wifi", "Admite perros"), "Sencillo, céntrico y con garaje. Sitio inventado para la demo."),
        sleep("copiloto", "hotel", "Hotel Copiloto", "3 estrellas", 40.4478, -3.6904, 5, "Paseo de la Castellana", listOf("Wifi", "Aparcamiento"), "A un paso de Nuevos Ministerios. Sitio inventado para la demo."),
        sleep("norte", "hotel", "Hotel Norte Verdadero", "4 estrellas", 40.4606, -3.6889, 6, "Paseo de la Castellana", listOf("Wifi", "Aire acondicionado"), "Habitaciones altas con vistas a la sierra. Sitio inventado para la demo."),
        sleep("retrovisor", "camp_site", "Camping El Retrovisor", null, 40.4560, -3.7420, 4, "Carretera de la Dehesa", listOf("Piscina", "Admite perros", "Aparcamiento"), "Parcelas con sombra a las afueras. Sitio inventado para la demo."),
    )

    /**
     * Radares inventados: uno en la Castellana, donde va el coche en la escena de radares y ruta, y los
     * demás en calles de alrededor (delante teñirían de rojo la luz de ambiente en las otras escenas).
     */
    val cameras: List<SpeedCamera> = listOf(
        SpeedCamera(-1, 40.4510, -3.6913, 50), SpeedCamera(-2, 40.4600, -3.7060, 50), SpeedCamera(-3, 40.4255, -3.6789, 50),
        SpeedCamera(-4, 40.4398, -3.7050, 50, "Semáforo"), SpeedCamera(-5, 40.4482, -3.6720, 70), SpeedCamera(-6, 40.4705, -3.6990, 70, "Tramo"),
    )

    /** Gasolineras de ejemplo del recorrido. */
    val fuel by lazy { FuelRepository.demoStations(GeoPoint(40.4300, -3.6900)) }

    private val HIGH = listOf(23, 24, 21, 19, 20, 22, 25)
    private val LOW = listOf(12, 13, 12, 10, 9, 11, 13)
    private val CODES = listOf(1, 0, 2, 61, 3, 1, 0)
    private val RAIN = listOf(5, 0, 10, 70, 25, 5, 0)

    /** Siete días de primavera en Madrid desde [now], con levante flojo que rola a poniente por la tarde. */
    fun forecast(now: LocalDateTime = LocalDateTime.now()): Forecast {
        val today = now.toLocalDate()
        val hours = (0 until 7).flatMap { d -> (0..23).map { h -> hour(today.plusDays(d.toLong()), d, h) } }
        val cur = hours[now.hour]
        return Forecast(
            tempC = cur.tempC, code = cur.code, isDay = cur.isDay,
            days = (0 until 7).map { d ->
                DayForecast(
                    today.plusDays(d.toLong()), CODES[d], LOW[d], HIGH[d], LocalTime.of(7, 20), LocalTime.of(20, 50),
                    if (RAIN[d] >= 50) 4f else 0f, RAIN[d], hours.subList(d * 24, d * 24 + 24).maxOf { it.windKmh },
                )
            },
            hours = hours, windKmh = cur.windKmh, windDir = cur.windDir, gustKmh = cur.gustKmh,
        )
    }

    private fun hour(date: LocalDate, d: Int, h: Int): HourForecast {
        // Mínima hacia las 5 y máxima hacia las 17.
        val f = (1 + sin((h - 11) / 12.0 * PI)) / 2
        val t = (LOW[d] + (HIGH[d] - LOW[d]) * f).roundToInt()
        val wind = (9 + 7 * f).roundToInt()
        return HourForecast(
            date.atTime(h, 0), t, CODES[d], h in 7..20, RAIN[d], if (RAIN[d] >= 50) 0.4f else 0f, wind,
            if (h < 14) 90 else (90 + (h - 13) * 45).coerceAtMost(270), t, wind + 8, (70 - 30 * f).roundToInt(),
        )
    }

    /** El tiempo por el camino hasta la plaza de Castilla. */
    val routePoints: List<RoutePoint> = listOf(
        RoutePoint(2, 4, GeoPoint(40.42530, -3.69050), 1, 22, 5, 0f, 24_000f),
        RoutePoint(4, 8, GeoPoint(40.44560, -3.69180), 1, 22, 5, 0f, 24_000f),
        RoutePoint(7, 13, GeoPoint(40.46660, -3.68870), 2, 21, 10, 0f, 24_000f, "Plaza de Castilla"),
    )

    @Volatile private var ready = false

    /** Dibujo del plato, la taza, la cama o la tienda de campaña de cada sitio inventado. */
    private fun drawing(s: Stay) = when {
        s.kind == StayKind.CAMP -> R.raw.demo_camping
        s.kind == StayKind.SLEEP -> R.raw.demo_hotel
        s.tag == "cafe" -> R.raw.demo_cafe
        else -> R.raw.demo_comer
    }

    /** Deja a mano textos y dibujos (rápido, sin red) y luego, en [scope], las fotos de los monumentos. */
    fun prepare(context: Context, scope: CoroutineScope) {
        if (ready) return
        ready = true
        val app = context.applicationContext
        SIGHTS.forEach { Wiki.seed(PREFIX + it.id, WikiSummary(it.name, it.text), it.fame) }
        val drawings = HashMap<Int, ByteArray?>()
        stays.forEach { s ->
            val res = drawing(s)
            val b = drawings.getOrPut(res) { runCatching { app.resources.openRawResource(res).use { it.readBytes() } }.getOrNull() }
            b?.let { FoodLodging.seedPhoto(s.id, it) }
        }
        scope.launch(Dispatchers.IO) {
            val dir = File(app.filesDir, "demo").apply { mkdirs() }
            var missing = false
            for (s in SIGHTS) {
                val f = File(dir, s.id + ".img")
                val bytes = runCatching { f.takeIf { it.length() > 0 }?.readBytes() }.getOrNull()
                    ?: runCatching { photo(s.article) }.getOrNull()?.also { b -> runCatching { f.writeBytes(b) } }
                if (bytes != null) Wiki.seed(PREFIX + s.id, WikiSummary(s.name, s.text, bytes), s.fame) else missing = true
            }
            // Sin conexión esta vez: en la próxima demo se vuelve a intentar.
            if (missing) ready = false
        }
    }

    private fun photo(article: String): ByteArray? =
        if (article.startsWith("File:")) Wiki.download(Wiki.commonsThumb(article.substringAfter(':'))) else Wiki.articleImage(article)

    /** Pone (o quita) los datos de la demo en todos los sitios de donde lee la app; los de verdad se guardan y vuelven. */
    fun install(on: Boolean) {
        RoutePois.setDemo(on)
        FoodLodging.setDemo(on)
        SpeedCameras.setDemo(on)
        WeatherRepository.setDemo(on)
        RouteWeather.setDemo(on)
    }
}
