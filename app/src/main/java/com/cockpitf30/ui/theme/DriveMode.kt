package com.cockpitf30.ui.theme

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color

/**
 * Modos de conducción virtuales. La caja CAN no manda el modo del coche (Comfort/Sport/Eco Pro),
 * así que se eligen a mano; cambian toda la paleta del lanzador al instante.
 * Normal es el aspecto de siempre (azul, cobre y acero).
 */
enum class DriveMode(val label: String, val subtitle: String) {
    NORMAL("Normal", "Azul eléctrico"),
    SPORT("Sport", "Rojo infierno"),
    NIGHT("Night", "Ámbar clásico"),
}

/** Colores que cambian con el modo. El resto (verde de OK, rojo de alerta) es igual en todos. */
data class ModePalette(
    val blue: Color,
    val blueLight: Color,
    val copperDark: Color,
    val copper: Color,
    val copperLight: Color,
    val steelDark: Color,
    val steel: Color,
    val steelLight: Color,
    val text: Color,
    val textDim: Color,
    /** Matiz con el que se tiñen las fotos de fondo (null = sin teñir). */
    val tint: Color?,
    /** Oscurecimiento extra de los fondos (de noche deslumbra menos). */
    val dim: Float,
    /** Tema diurno: fondos claros y letra oscura, para leer a pleno sol. */
    val light: Boolean = false,
    // Gris carbón y no negro: en el IPS de la radio el negro puro se ve gris azulado por la fuga de
    // luz; un carbón muy oscuro con letra blanca engaña al ojo y da más profundidad.
    val background: Color = Color(0xFF121316),
    val surface: Color = Color(0xFF181A1F),
    val surfaceHigh: Color = Color(0xFF22252C),
    val track: Color = Color(0xFF262B33),
    /** Color base de líneas, rayas y bordes finos (se usa con transparencia). */
    val ink: Color = Color.White,
    /** Color de las veladuras que separan el texto del fondo (se usa con transparencia). */
    val shade: Color = Color.Black,
)

/** Tema diurno (fondos claros): apagado, automático (de día, si no está oscuro) o siempre. */
enum class DayTheme(val label: String) {
    OFF("Desactivado"),
    AUTO("Automático"),
    ON("Siempre"),
}

/**
 * Estilo visual de toda la app. Athoox es el de siempre (metal y cristal biselado). iDrive Lux
 * (1.0.68, antes «iDrive limpio»; el nombre interno IDRIVE se conserva para no perder la
 * preferencia guardada) es la propuesta «Dark Lux» del usuario: obsidiana con fibra de carbono y
 * resplandores bronce/azul, cristal translúcido con bordes metálicos en degradado, acentos oro y
 * azul eléctrico y Plus Jakarta Sans (también en las cifras grandes). Ver Lux.kt.
 */
enum class UiStyle(val label: String, val subtitle: String) {
    ATHOOX("Athoox", "Metal y cristal"),
    IDRIVE("iDrive", "Obsidiana, cristal y oro"),
}

/**
 * Vídeo de la intro, de la vista Athoox y logo del botón Home. 1.0.109: se elige aparte del estilo, y
 * vale cualquiera con los dos (antes iDrive llevaba siempre el suyo). Athoox Original: la presentación de siempre (cristal en bucle y el
 * «cinematic boom») y el cristal con órbitas en la vista Athoox. Athoox Avanzado: la intro en
 * que la luz descubre el emblema en 3D, con su propio sonido, y ese mismo emblema en bucle. iDrive: el rótulo ATHOOX y el poliedro de cristal.
 */
enum class VideoScene(val label: String) {
    ORIGINAL("Athoox Original"),
    ADVANCED("Athoox Avanzado"),
    IDRIVE("iDrive"),
}

/**
 * Diseño del Inicio. Clásico: cuadro arriba y fila de tarjetas abajo. Pantalla completa: sin la
 * botonera inferior, el cuadro ocupa toda la altura y las tarjetas pasan a su propia pantalla, más
 * grandes, que abre el botón Home (y Home, desde cualquier otra pantalla, vuelve al cuadro).
 */
enum class HomeLayout(val label: String) {
    CLASSIC("Cuadro y tarjetas"),
    FULL("Pantalla completa"),
}

/** Tamaño de la letra de toda la app (multiplica todos los textos sin mover el resto). */
enum class TextSize(val label: String, val scale: Float) {
    NORMAL("Normal", 1.0f),
    LARGE("Grande", 1.15f),
    XLARGE("Muy grande", 1.3f),
}

object DriveModes {
    val NORMAL_PALETTE = ModePalette(
        blue = Color(0xFF1C69D8), blueLight = Color(0xFF4FA3FF),
        copperDark = Color(0xFF4A2412), copper = Color(0xFFC0764A), copperLight = Color(0xFFF2BC96),
        steelDark = Color(0xFF16263A), steel = Color(0xFF6D90B5), steelLight = Color(0xFFC3D7EC),
        text = Color(0xFFFFFFFF), textDim = Color(0xFFB6BEC9), tint = null, dim = 0f,
    )

    /** Rojo intenso con titanio en lugar del cobre, como un M. */
    val SPORT_PALETTE = ModePalette(
        blue = Color(0xFFD0160C), blueLight = Color(0xFFFF5A46),
        copperDark = Color(0xFF2A2E34), copper = Color(0xFFA4ACB6), copperLight = Color(0xFFE6EAF0),
        steelDark = Color(0xFF3A0C0A), steel = Color(0xFFD03A2E), steelLight = Color(0xFFFFB6AA),
        text = Color(0xFFFFFFFF), textDim = Color(0xFFB9AFAE), tint = Color(0xFFE0140A), dim = 0.04f,
    )

    /** Ámbar de los cuadros clásicos de BMW, con bronce, y todo un poco más apagado. */
    val NIGHT_PALETTE = ModePalette(
        // Ámbar-naranja de los cuadros de BMW (#FF6B00).
        blue = Color(0xFFFF6B00), blueLight = Color(0xFFFF9A40),
        copperDark = Color(0xFF33200C), copper = Color(0xFF9C6A34), copperLight = Color(0xFFE8C08C),
        steelDark = Color(0xFF3A2608), steel = Color(0xFFD08A2A), steelLight = Color(0xFFFFD9A0),
        text = Color(0xFFFFF1DC), textDim = Color(0xFFC2B096), tint = Color(0xFFFF9A10), dim = 0.18f,
    )

    /**
     * Diurno: fondo casi blanco y letra casi negra, con acentos más oscuros para que tengan
     * contraste sobre blanco (el azul claro del modo Normal no se leería al sol).
     */
    private fun daylight(base: ModePalette, accent: Color, accentDark: Color, metal: Color, metalDark: Color) = base.copy(
        blue = accent, blueLight = accentDark,
        copperDark = Color(0xFFB8BEC8), copper = metal, copperLight = metalDark,
        steelDark = Color(0xFFD5DCE6), steel = Color(0xFF5B7393), steelLight = Color(0xFF2E4766),
        text = Color(0xFF070B12), textDim = Color(0xFF3A4352), tint = null, dim = 0f,
        light = true,
        background = Color(0xFFE9EDF2), surface = Color(0xFFFFFFFF), surfaceHigh = Color(0xFFFFFFFF),
        track = Color(0xFFC9D0DA), ink = Color(0xFF0B1320), shade = Color.White,
    )

    val NORMAL_DAY = daylight(NORMAL_PALETTE, Color(0xFF0B5CD5), Color(0xFF0A4DB3), Color(0xFF8A5634), Color(0xFF5E3519))
    val SPORT_DAY = daylight(SPORT_PALETTE, Color(0xFFD0160C), Color(0xFFB00F07), Color(0xFF59616C), Color(0xFF2E343C))

    /**
     * Paleta del estilo iDrive Lux («Dark Lux»): obsidiana #06080D, cristal azul noche #101622,
     * texto #F5F7FA / #9AA5B5 y, en Normal, azul eléctrico #0066FF (#66B2FF para texto) con oro
     * #E2A855 en lugar del cobre. Sport conserva su rojo y Night su ámbar, sobre la misma obsidiana.
     * De día, «perla»: gris perla muy claro, cristal blanco y el oro oscurecido para leerse al sol.
     */
    private fun idrive(p: ModePalette): ModePalette = when {
        p.light -> p.copy(
            background = Color(0xFFECEFF4), surface = Color(0xFFFFFFFF), surfaceHigh = Color(0xFFFFFFFF),
            track = Color(0xFFD6DCE5), text = Color(0xFF0A0F18), textDim = Color(0xFF465163),
            copperDark = Color(0xFFD9C29A), copper = Color(0xFFA8741F), copperLight = Color(0xFF7A4F0E),
        )
        current == DriveMode.NORMAL -> p.copy(
            blue = Color(0xFF0066FF), blueLight = Color(0xFF66B2FF),
            copperDark = Color(0xFF5A3A14), copper = Color(0xFFE2A855), copperLight = Color(0xFFF6D9A8),
            text = Color(0xFFF5F7FA), textDim = Color(0xFF9AA5B5),
            background = Color(0xFF06080D), surface = Color(0xFF101622), surfaceHigh = Color(0xFF182032), track = Color(0xFF2C3648),
        )
        else -> p.copy(
            background = Color(0xFF06080D), surface = Color(0xFF101622), surfaceHigh = Color(0xFF182032), track = Color(0xFF2C3648),
        )
    }

    /** Diseño del Inicio elegido en Ajustes. */
    var homeLayout by mutableStateOf(HomeLayout.CLASSIC)
        private set

    /** Diseño impuesto por el modo demo (null = el del conductor). No se guarda. */
    var demoLayout by mutableStateOf<HomeLayout?>(null)

    val fullScreen: Boolean get() = (demoLayout ?: homeLayout) == HomeLayout.FULL

    fun setHomeLayout(context: Context, layout: HomeLayout) {
        homeLayout = layout
        prefs(context).edit().putString(KEY_HOME_LAYOUT, layout.name).apply()
    }

    /** Estilo visual elegido en Ajustes. */
    var uiStyle by mutableStateOf(UiStyle.ATHOOX)
        private set

    val idriveStyle: Boolean get() = uiStyle == UiStyle.IDRIVE

    /** Vídeo elegido (Ajustes › Pantalla), con cualquiera de los dos estilos. */
    var videoScene by mutableStateOf(VideoScene.ORIGINAL)
        private set

    fun setVideoScene(context: Context, scene: VideoScene) {
        videoScene = scene
        prefs(context).edit().putString(KEY_VIDEO_SCENE, scene.name).apply()
    }

    /** Lo guardado; si aún no se ha elegido (antes de 1.0.109), el que se veía: iDrive con el suyo. */
    internal fun savedScene(saved: String?, old: String?, style: UiStyle): VideoScene =
        VideoScene.entries.firstOrNull { it.name == saved }
            ?: if (style == UiStyle.IDRIVE) VideoScene.IDRIVE else VideoScene.entries.firstOrNull { it.name == old } ?: VideoScene.ORIGINAL

    fun setUiStyle(context: Context, style: UiStyle) {
        uiStyle = style
        prefs(context).edit().putString(KEY_UI_STYLE, style.name).apply()
    }

    /** El modo que eligió el conductor. */
    var selected by mutableStateOf(DriveMode.NORMAL)
        private set

    /** Está oscuro (anochecer, túnel o faros encendidos): con Normal elegido se pasa a Night solo. */
    var dark: Boolean
        get() = darkState
        set(value) {
            // Al hacerse de día se olvida que el conductor quitó Night: el próximo anochecer vuelve solo.
            if (!value) nightOverridden = false
            darkState = value
            darkDecided = true
        }
    private var darkState by mutableStateOf(false)
    private var darkDecided = false
    private var appContext: Context? = null
    private var savedLat = Double.NaN
    private var savedLon = Double.NaN

    /** Última posición conocida, guardada para saber al arrancar si es de noche antes de tener GPS. */
    fun rememberPlace(lat: Double, lon: Double) {
        if (!savedLat.isNaN() && Math.abs(lat - savedLat) < 0.2 && Math.abs(lon - savedLon) < 0.2) return
        savedLat = lat; savedLon = lon
        appContext?.let { prefs(it).edit().putFloat(KEY_LAT, lat.toFloat()).putFloat(KEY_LON, lon.toFloat()).apply() }
    }

    /** El conductor eligió Normal estando oscuro: manda él hasta que vuelva a haber luz y oscuridad. */
    private var nightOverridden by mutableStateOf(false)

    /** Si Night se pone solo cuando está oscuro. */
    var autoNight by mutableStateOf(true)
        private set

    /** Si los faros encendidos (túneles) también cuentan como oscuro. */
    var nightWithHeadlights by mutableStateOf(true)
        private set

    /** Modo y tema diurno impuestos por el modo demo (null = los del conductor). No se guardan. */
    var demoMode by mutableStateOf<DriveMode?>(null)
    var demoDaylight by mutableStateOf<Boolean?>(null)

    /** El modo que se ve. */
    val current: DriveMode
        get() = demoMode ?: if (selected == DriveMode.NORMAL && autoNight && dark && !nightOverridden) DriveMode.NIGHT else selected

    /** true si el modo Night lo ha puesto la oscuridad y no el conductor. */
    val nightIsAuto: Boolean get() = current == DriveMode.NIGHT && selected == DriveMode.NORMAL

    /** Tema diurno elegido en Ajustes. */
    var dayTheme by mutableStateOf(DayTheme.AUTO)
        private set

    /** Tamaño de letra elegido en Ajustes. */
    var textSize by mutableStateOf(TextSize.LARGE)
        private set

    /**
     * Si se ve el tema diurno. Night (puesto a mano u oscuro) siempre manda: de noche el blanco
     * deslumbra. En automático, de día; con «Siempre», también en túneles (pero no con Night).
     */
    val daylight: Boolean
        get() = current != DriveMode.NIGHT && demoDaylight ?: when (dayTheme) {
            DayTheme.OFF -> false
            DayTheme.AUTO -> !dark
            DayTheme.ON -> true
        }

    val palette: ModePalette
        get() = when (current) {
            DriveMode.NORMAL -> if (daylight) NORMAL_DAY else NORMAL_PALETTE
            DriveMode.SPORT -> if (daylight) SPORT_DAY else SPORT_PALETTE
            DriveMode.NIGHT -> NIGHT_PALETTE
        }.let { if (idriveStyle) idrive(it) else it }

    /** Paleta oscura del modo actual (para lo que sigue oscuro con el tema diurno). */
    val darkPalette: ModePalette
        get() = when (current) {
            DriveMode.NORMAL -> NORMAL_PALETTE
            DriveMode.SPORT -> SPORT_PALETTE
            DriveMode.NIGHT -> NIGHT_PALETTE
        }

    fun setDayTheme(context: Context, theme: DayTheme) {
        dayTheme = theme
        prefs(context).edit().putString(KEY_DAY_THEME, theme.name).apply()
    }

    fun setTextSize(context: Context, size: TextSize) {
        textSize = size
        prefs(context).edit().putString(KEY_TEXT_SIZE, size.name).apply()
    }

    /** Solo para las capturas de prueba (Paparazzi no tiene preferencias). */
    fun testDaylight(
        on: Boolean, size: TextSize = TextSize.LARGE, style: UiStyle = UiStyle.ATHOOX, layout: HomeLayout = HomeLayout.CLASSIC,
        mode: DriveMode = DriveMode.NORMAL,
    ) {
        textSize = size
        uiStyle = style
        homeLayout = layout
        selected = mode
        darkState = false
        dayTheme = if (on) DayTheme.ON else DayTheme.OFF
    }

    fun load(context: Context) {
        val prefs = prefs(context)
        // Se arranca en Normal aunque se apagara en Sport; si es de noche (o está oscuro) el
        // Night automático se pone en cuanto el detector lo ve, a los pocos segundos de arrancar.
        selected = DriveMode.NORMAL
        nightOverridden = false
        autoNight = prefs.getBoolean(KEY_AUTO_NIGHT, true)
        nightWithHeadlights = prefs.getBoolean(KEY_NIGHT_LIGHTS, true)
        dayTheme = runCatching { DayTheme.valueOf(prefs.getString(KEY_DAY_THEME, null) ?: "") }.getOrDefault(DayTheme.AUTO)
        textSize = runCatching { TextSize.valueOf(prefs.getString(KEY_TEXT_SIZE, null) ?: "") }.getOrDefault(TextSize.LARGE)
        homeLayout = runCatching { HomeLayout.valueOf(prefs.getString(KEY_HOME_LAYOUT, null) ?: "") }.getOrDefault(HomeLayout.CLASSIC)
        uiStyle = runCatching { UiStyle.valueOf(prefs.getString(KEY_UI_STYLE, null) ?: "") }.getOrDefault(UiStyle.ATHOOX)
        videoScene = savedScene(prefs.getString(KEY_VIDEO_SCENE, null), prefs.getString(KEY_ATHOOX_SCENE, null), uiStyle)
        appContext = context.applicationContext
        // Arrancar ya en el tema que toca: antes empezaba siempre claro (aún no se sabía si era de
        // noche) y a los pocos segundos pasaba a oscuro. Se calcula con la última posición guardada
        // (o el centro de España) y la hora; luego el detector manda.
        if (!darkDecided) {
            savedLat = prefs.getFloat(KEY_LAT, Float.NaN).toDouble()
            savedLon = prefs.getFloat(KEY_LON, Float.NaN).toDouble()
            val lat = savedLat.takeUnless { it.isNaN() } ?: 40.4
            val lon = savedLon.takeUnless { it.isNaN() } ?: -3.7
            darkState = runCatching { NightDetector.sunElevation(lat, lon, java.time.ZonedDateTime.now()) < NightDetector.SUN_DARK_DEG }.getOrDefault(false)
            darkDecided = true
        }
    }

    fun select(context: Context?, mode: DriveMode) {
        // Elegir Normal (o pasar de Night a Normal) a oscuras quita el Night automático por ahora.
        nightOverridden = mode == DriveMode.NORMAL && darkState
        selected = mode
        context?.let { prefs(it).edit().putString(KEY_MODE, mode.name).apply() }
    }

    /** Siguiente modo (tarjeta del Inicio y voz): Normal → Sport → Night → Normal. */
    fun cycle(context: Context) = select(context, DriveMode.entries[(current.ordinal + 1) % DriveMode.entries.size])

    fun setAutoNight(context: Context, on: Boolean) {
        autoNight = on
        prefs(context).edit().putBoolean(KEY_AUTO_NIGHT, on).apply()
    }

    fun setNightWithHeadlights(context: Context, on: Boolean) {
        nightWithHeadlights = on
        prefs(context).edit().putBoolean(KEY_NIGHT_LIGHTS, on).apply()
    }

    private fun prefs(context: Context) = context.getSharedPreferences("cockpit", Context.MODE_PRIVATE)
    private const val KEY_MODE = "drive_mode"
    private const val KEY_AUTO_NIGHT = "auto_night"
    private const val KEY_NIGHT_LIGHTS = "night_headlights"
    private const val KEY_DAY_THEME = "day_theme"
    private const val KEY_TEXT_SIZE = "text_size"
    private const val KEY_UI_STYLE = "ui_style"
    private const val KEY_VIDEO_SCENE = "video_scene"
    /** Hasta 1.0.108 (solo para leer lo que había elegido). */
    private const val KEY_ATHOOX_SCENE = "athoox_scene"
    private const val KEY_HOME_LAYOUT = "home_layout"
    private const val KEY_LAT = "night_lat"
    private const val KEY_LON = "night_lon"
}
