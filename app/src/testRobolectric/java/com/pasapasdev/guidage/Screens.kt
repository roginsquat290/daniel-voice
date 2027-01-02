package com.pasapasdev.guidage

import android.app.Activity
import android.app.AlertDialog
import android.app.Application
import android.content.DialogInterface
import android.content.Intent
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.TextView
import androidx.test.core.app.ApplicationProvider
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.android.controller.ActivityController
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowDialog
import org.robolectric.shadows.ShadowLooper
import org.robolectric.util.ReflectionHelpers
import java.util.concurrent.TimeUnit

/** De quoi ouvrir un écran, le lire et le toucher. */
abstract class Screens {
    protected val app: Application get() = ApplicationProvider.getApplicationContext()
    protected val prefs get() = Prefs(app)
    private val open = mutableListOf<ActivityController<out Activity>>()

    /** L'application a déjà servi : ni premiers pas, ni bulles d'aide. */
    @Before fun alreadyKnown() {
        prefs.lastVersionCode = BuildConfig.VERSION_CODE; prefs.welcomed = true
        Tour.ALL.forEach { prefs.setSeen(it.key, true) }
    }

    /** La voix, gardée d'un écran à l'autre, ne passe pas d'un essai au suivant. */
    @After fun closeAll() { open.forEach { try { it.pause().stop().destroy() } catch (_: Exception) {} }; ShadowLooper.idleMainLooper(); ReflectionHelpers.setStaticField(Say::class.java, "speaker", null) }

    protected fun idle(ms: Long = 300) = ShadowLooper.idleMainLooper(ms, TimeUnit.MILLISECONDS)
    protected fun <A : Activity> launch(cls: Class<A>, i: Intent = Intent(app, cls)): A = Robolectric.buildActivity(cls, i).also { open.add(it) }.setup().get().also { idle() }
    protected fun <A : Activity> controller(): ActivityController<out Activity> = open.last()
    protected fun views(v: View): List<View> = listOf(v) + if (v is ViewGroup) (0 until v.childCount).flatMap { views(v.getChildAt(it)) } else emptyList()
    protected fun Activity.all() = views(window.decorView)
    protected fun <T : View> Activity.tagged(tag: String): T? = window.decorView.findViewWithTag(tag)
    protected fun Activity.texts() = all().filterIsInstance<TextView>().filter { it.isShown }.map { it.text.toString() }
    protected fun Activity.touch(tag: String) { assertNotNull(tag, tagged<View>(tag)); tagged<View>(tag)!!.performClick(); idle() }
    protected fun Activity.write(tag: String, text: String) { tagged<EditText>("$tag:champ")!!.setText(text); touch("$tag:envoyer") }
    protected fun started(): List<Intent> = generateSequence { shadowOf(app).nextStartedActivity }.toList()
    /** La question affichée par-dessus l'écran. */
    protected fun dialog(): AlertDialog? = ShadowDialog.getLatestDialog()?.takeIf { it.isShowing } as? AlertDialog
    protected fun AlertDialog.message() = findViewById<TextView>(android.R.id.message).text.toString()
    protected fun AlertDialog.yes() { getButton(DialogInterface.BUTTON_POSITIVE).performClick(); idle() }
    protected fun AlertDialog.no() { getButton(DialogInterface.BUTTON_NEGATIVE).performClick(); idle() }
}
