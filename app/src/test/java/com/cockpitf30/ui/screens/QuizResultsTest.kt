package com.cockpitf30.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.unit.dp
import com.cockpitf30.assistant.Quiz
import com.cockpitf30.assistant.QuizGame
import com.cockpitf30.testing.withComponentActivity
import com.cockpitf30.ui.theme.Cockpit
import com.cockpitf30.ui.theme.CockpitTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [33], qualifiers = "w1788dp-h720dp-land-mdpi")
class QuizResultsTest {
    private val rule = createComposeRule()
    @get:Rule val chain = withComponentActivity(rule)

    @Test fun finalConTodosLosJugadores() {
        val names = listOf("Israel", "Lourdes", "Pablo", "Inés", "José Luis")
        val rows = listOf("11010", "01111", "10010", "00111", "10000")
        Quiz.game.value = QuizGame(names, rows.map { r -> r.count { it == '1' } }, 25, 25, "", listOf("a", "b", "c"), 0, null, over = true,
            log = (0 until 5).flatMap { q -> rows.map { it[q] == '1' } })
        rule.mainClock.autoAdvance = false
        lateinit var view: android.view.View
        rule.setContent { view = LocalView.current; CockpitTheme { Box(Modifier.size(1788.dp, 720.dp).background(Cockpit.Background)) { QuizScreen() } } }
        rule.mainClock.advanceTimeBy(3_000)
        rule.onNodeWithText("Otra partida").assertIsDisplayed()
        names.forEach { assertEquals(it, true, rule.onAllNodesWithText(it).fetchSemanticsNodes().isNotEmpty()) }
        // Para verlo: ./gradlew con la propiedad de sistema quiz.png = fichero de salida.
        System.getProperty("quiz.png")?.let { f ->
            rule.runOnUiThread {
                val bmp = android.graphics.Bitmap.createBitmap(1788, 720, android.graphics.Bitmap.Config.ARGB_8888)
                view.draw(android.graphics.Canvas(bmp))
                java.io.File(f).outputStream().use { bmp.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it) }
            }
        }
        Quiz.game.value = null
    }
}
