package com.cockpitf30.nav

import com.cockpitf30.assistant.WebAnswer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class DestinationProgressTest {
    @Test fun parsesMapsEta() {
        assertEquals(20.0 to 17, DestinationProgress.parseMaps("17 min · 20 km · 14:32 llegada"))
        assertEquals(96.0 to 65, DestinationProgress.parseMaps("1 h 5 min · 96 km"))
        assertEquals(8.4 to 12, DestinationProgress.parseMaps("12 min · 8,4 km"))
        assertEquals(0.35 to null, DestinationProgress.parseMaps("350 m"))
        assertNull(DestinationProgress.parseMaps("Llegada 14:32"))
    }

    @Test fun decodesPolyline() {
        // Ejemplo de la documentación de Google.
        val p = DestinationProgress.decodePolyline("_p~iF~ps|U_ulLnnqC_mqNvxq`@")
        assertEquals(3, p.size)
        assertEquals(38.5, p[0].lat, 1e-6); assertEquals(-120.2, p[0].lon, 1e-6)
        assertEquals(43.252, p[2].lat, 1e-6); assertEquals(-126.453, p[2].lon, 1e-6)
    }

    @Test fun topicStripsQuestion() {
        assertEquals("torre de hércules", WebAnswer.topicOf("qué es la torre de Hércules"))
        assertEquals("miguel de cervantes", WebAnswer.topicOf("quién fue Miguel de Cervantes"))
    }

    @Test fun cleansForSpeech() {
        assertEquals("El Prado cierra a las 20:00 hoy.", WebAnswer.clean("**El Prado** cierra a las 20:00 hoy [1]."))
    }
}

class WebAnswerRelevanceTest {
    @Test fun relevance() {
        org.junit.Assert.assertTrue(WebAnswer.relevant("cuántos habitantes tiene Chipiona", "Chipiona tiene 19.000 habitantes", 0.5))
        org.junit.Assert.assertFalse(WebAnswer.relevant("cuántos habitantes tiene Chipiona", "El faro de Cádiz es el más alto", 0.5))
    }

    @Test fun askGoogleQuestionBefore() {
        val c = com.cockpitf30.assistant.VoiceCommands.parse("cuántos habitantes tiene Chipiona búscalo en Google")
        org.junit.Assert.assertEquals(com.cockpitf30.assistant.Command.AskGoogle("cuantos habitantes tiene chipiona"), c)
        val d = com.cockpitf30.assistant.VoiceCommands.parse("pregúntale a Google qué altura tiene el faro de Chipiona")
        org.junit.Assert.assertEquals(com.cockpitf30.assistant.Command.AskGoogle("que altura tiene el faro de chipiona"), d)
    }

    @Test fun wakeNeedsHello() {
        org.junit.Assert.assertNull(com.cockpitf30.assistant.VoiceCommands.afterWakeWord("athoox pon la radio"))
        org.junit.Assert.assertEquals("pon la radio", com.cockpitf30.assistant.VoiceCommands.afterWakeWord("hola athoox pon la radio"))
    }
}

class WeatherAtTest {
    private fun p(t: String) = com.cockpitf30.assistant.VoiceCommands.parse(t)
    @Test fun places() {
        org.junit.Assert.assertEquals(com.cockpitf30.assistant.Command.WeatherAt("sevilla", 0), p("qué tiempo hace en Sevilla"))
        org.junit.Assert.assertEquals(com.cockpitf30.assistant.Command.WeatherAt("cadiz", 1), p("va a llover mañana en Cádiz"))
        org.junit.Assert.assertEquals(com.cockpitf30.assistant.Command.WeatherAt("alcala de guadaira", 0), p("qué temperatura hace en Alcalá de Guadaíra"))
        org.junit.Assert.assertEquals(com.cockpitf30.assistant.Command.WeatherAt("madrid", 1), p("qué tiempo hará en Madrid mañana"))
        org.junit.Assert.assertTrue(p("qué tiempo hace") !is com.cockpitf30.assistant.Command.WeatherAt)
        org.junit.Assert.assertTrue(p("hace frío en el coche") !is com.cockpitf30.assistant.Command.WeatherAt)
    }
}

class InfoAboutTest {
    @Test fun infoAboutOffersSearch() {
        val c = com.cockpitf30.assistant.VoiceCommands.parse("información del Everest")
        org.junit.Assert.assertTrue(c.toString(), c is com.cockpitf30.assistant.Command.InfoAbout && c.topic.endsWith("everest"))
        org.junit.Assert.assertEquals(com.cockpitf30.assistant.Command.InfoAbout("cervantes"), com.cockpitf30.assistant.VoiceCommands.parse("háblame de Cervantes"))
        org.junit.Assert.assertTrue(com.cockpitf30.assistant.VoiceCommands.parse("háblame de eso") !is com.cockpitf30.assistant.Command.InfoAbout)
        org.junit.Assert.assertEquals(com.cockpitf30.assistant.Command.Chat("talkative"), com.cockpitf30.assistant.VoiceCommands.parse("hoy estás muy callado"))
    }
}

class GeminiModelsTest {
    @Test fun picksNewestStableFlash() {
        val j = org.json.JSONObject("""{"models":[
            {"name":"models/gemini-2.5-flash","supportedGenerationMethods":["generateContent"]},
            {"name":"models/gemini-3.8-flash","supportedGenerationMethods":["generateContent","countTokens"]},
            {"name":"models/gemini-3.8-flash-lite","supportedGenerationMethods":["generateContent"]},
            {"name":"models/gemini-3.9-flash-preview-05","supportedGenerationMethods":["generateContent"]},
            {"name":"models/gemini-3.8-flash-tts","supportedGenerationMethods":["generateContent"]},
            {"name":"models/text-embedding-004","supportedGenerationMethods":["embedContent"]}]}""")
        org.junit.Assert.assertEquals(listOf("gemini-3.9-flash-preview-05", "gemini-3.8-flash", "gemini-2.5-flash", "gemini-3.8-flash-lite"), com.cockpitf30.assistant.WebAnswer.flashModels(j))
    }
}

class LocalChatTest {
    @Test fun moreLocalChat() {
        fun p(s: String) = com.cockpitf30.assistant.VoiceCommands.parse(s)
        org.junit.Assert.assertEquals(com.cockpitf30.assistant.Command.Chat("rivals"), p("eres mejor que Alexa"))
        org.junit.Assert.assertEquals(com.cockpitf30.assistant.Command.Chat("weather.chat"), p("me congelo"))
        org.junit.Assert.assertEquals(com.cockpitf30.assistant.Command.Chat("longtrip"), p("se me está haciendo largo"))
        org.junit.Assert.assertEquals(com.cockpitf30.assistant.Command.Chat("fear"), p("tienes miedo"))
        org.junit.Assert.assertTrue(p("pregunta a Gemini quién ganó") is com.cockpitf30.assistant.Command.AskGoogle)
    }
}
