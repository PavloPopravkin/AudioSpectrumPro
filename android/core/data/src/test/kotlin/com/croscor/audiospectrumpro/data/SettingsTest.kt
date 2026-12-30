package com.croscor.audiospectrumpro.data

import android.content.Context
import androidx.core.content.edit
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class SettingsTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private enum class Speed { FAST, SLOW }

    @Test fun aChoiceIsThereAfterTheNextStart() {
        val settings = Settings(context)
        settings.a4.value = 442.5
        settings.spectrumHold.value = true
        settings.levelsTarget.value = -23
        settings.levelsSpeed.choice<Speed>().value = Speed.SLOW
        val next = Settings(context)
        assertEquals(442.5, next.a4.value, 0.0)
        assertTrue(next.spectrumHold.value)
        assertEquals(-23, next.levelsTarget.value)
        assertEquals("slow", next.levelsSpeed.value)
        assertEquals(Speed.SLOW, next.levelsSpeed.choice<Speed>().value)
    }

    @Test fun whatCannotBeReadFallsBack() {
        context.getSharedPreferences("settings", Context.MODE_PRIVATE).edit {
            putString("tuner_reference_a4", "1000")
            putString("generator_sweep_duration", "NaN")
            putString("levels_speed", "sideways")
        }
        val settings = Settings(context)
        assertEquals(480.0, settings.a4.value, 0.0)
        assertEquals(10.0, settings.sweepDuration.value, 0.0)
        assertEquals(Speed.FAST, settings.levelsSpeed.choice<Speed>().value)
    }

    @Test fun calibrationsStayOutOfTheFileThatIsBackedUp() {
        Settings(context).levelsCalibrations.value = "{}"
        assertFalse(context.getSharedPreferences("settings", Context.MODE_PRIVATE).contains("levels_calibrations"))
    }

    @Test fun asksForARatingAfterThreeGoodMomentsAndOncePerVersion() {
        val settings = Settings(context)
        val counter = ReviewCounter(settings, "2.0")
        assertFalse(counter.goodMoment())
        assertFalse(counter.goodMoment())
        assertTrue(counter.goodMoment())
        counter.asked()
        assertFalse(counter.goodMoment())
        assertTrue(ReviewCounter(settings, "2.1").goodMoment())
    }

    @Test fun anEventSaysWhatThePolicySaysAndNothingElse() {
        val analytics = UmamiAnalytics("https://example.org/api/send", "id", Settings(context), "2.0", "1080x2400") { "uk" }
        val payload = JSONObject(analytics.body("/rt60", "share", mapOf("screen" to "room"))).getJSONObject("payload")
        assertEquals(setOf("website", "hostname", "screen", "language", "url", "name", "data"), payload.keys().asSequence().toSet())
        assertEquals("/rt60", payload.getString("url"))
        assertEquals("room", payload.getJSONObject("data").getString("screen"))
        assertEquals("uk", payload.getString("language"))
    }

    @Test fun aBuildWithoutAServerHasNothingToAskAbout() {
        fun isOn(endpoint: String, website: String) = UmamiAnalytics(endpoint, website, Settings(context), "2.0", "1080x2400").isOn
        assertTrue(isOn("https://example.org/api/send", "id")); assertFalse(isOn("", "")); assertFalse(isOn("https://example.org/api/send", ""))
    }

    @Test fun aNumberStaysInsideItsRange() {
        val settings = Settings(context)
        settings.a4.value = 481.0
        settings.tunerCapo.value = -1
        assertEquals(480.0, settings.a4.value, 0.0)
        assertEquals(0, settings.tunerCapo.value)
        assertEquals(480.0, Settings(context).a4.value, 0.0)
    }
}
