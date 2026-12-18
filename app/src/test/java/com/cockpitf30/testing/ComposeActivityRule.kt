package com.cockpitf30.testing

import android.content.ComponentName
import androidx.activity.ComponentActivity
import org.junit.rules.ExternalResource
import org.junit.rules.RuleChain
import org.junit.rules.TestRule
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows

/**
 * Los tests de Compose abren una `ComponentActivity` vacía que declara `ui-test-manifest`. Esa librería
 * solo va en la variante debug (no debe entrar en la APK de la radio), así que en `testReleaseUnitTest`
 * Robolectric no encontraba la actividad. Esta regla la registra antes de que arranque la de Compose.
 *
 * Uso:
 * ```
 * val rule = createComposeRule()
 * @get:Rule val chain = withComponentActivity(rule)
 * ```
 */
fun withComponentActivity(composeRule: TestRule): RuleChain =
    RuleChain.outerRule(RegisterComponentActivity()).around(composeRule)

private class RegisterComponentActivity : ExternalResource() {
    override fun before() {
        val app = RuntimeEnvironment.getApplication()
        Shadows.shadowOf(app.packageManager).addActivityIfNotPresent(ComponentName(app, ComponentActivity::class.java))
    }
}
