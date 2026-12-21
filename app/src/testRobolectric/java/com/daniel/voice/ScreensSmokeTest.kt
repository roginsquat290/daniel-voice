package com.daniel.voice

import android.app.Activity
import android.content.Intent
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertFalse
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.shadows.ShadowLooper

/** Chaque écran se crée, reprend, tourne (recréation) et se ferme sans planter. */
@RunWith(RobolectricTestRunner::class)
class ScreensSmokeTest {

    private fun <T : Activity> cycle(cls: Class<T>, intent: Intent? = null) {
        val i = intent ?: Intent(ApplicationProvider.getApplicationContext(), cls)
        val c = Robolectric.buildActivity(cls, i).setup()
        ShadowLooper.idleMainLooper()
        c.pause().resume()
        c.recreate()
        ShadowLooper.idleMainLooper()
        assertFalse(c.get().isFinishing && cls != EyesActivity::class.java)
        c.pause().stop().destroy()
    }

    @Test fun mainActivity() = cycle(MainActivity::class.java)
    @Test fun settingsActivity() = cycle(SettingsActivity::class.java)
    @Test fun memoryActivity() = cycle(MemoryActivity::class.java)
    @Test fun guideActivity() = cycle(GuideActivity::class.java)
    @Test fun healthActivity() = cycle(HealthActivity::class.java)

    @Test
    fun healthActivityWithStorageRequest() = cycle(
        HealthActivity::class.java,
        Intent(ApplicationProvider.getApplicationContext(), HealthActivity::class.java)
            .putExtra(HealthActivity.EXTRA_REQUEST, "supprime les vieilles captures")
    )

    @Test
    fun memoryWithData() {
        val ctx = ApplicationProvider.getApplicationContext<android.content.Context>()
        val sc = Shortcuts(ctx)
        sc.saveLearned("ouvre la météo", org.json.JSONArray().put(org.json.JSONObject().put("type", "open_app").put("app", "Météo")))
        // Une tâche « à valider » et une tâche validée : les deux sections de l'écran mémoire.
        sc.saveLearned("ouvre la radio", org.json.JSONArray().put(org.json.JSONObject().put("type", "open_app").put("app", "Radio")))
        sc.validateLearned("ouvre la radio")
        sc.setAlias("bonne nuit", "mode silencieux")
        cycle(MemoryActivity::class.java)
    }

    /** La caméra n'existe pas sous Robolectric : l'écran doit au moins s'ouvrir sans planter. */
    @Test fun viewerActivity() = cycle(ViewerActivity::class.java)
    @Test fun eyesActivity() = cycle(EyesActivity::class.java)

    @Test
    fun guideOpenFromBackgroundAddsNewTask() {
        val app = ApplicationProvider.getApplicationContext<android.app.Application>()
        GuideActivity.open(app)
        val i = shadowOf(app).nextStartedActivity
        assert(i.flags and Intent.FLAG_ACTIVITY_NEW_TASK != 0)
    }
}
