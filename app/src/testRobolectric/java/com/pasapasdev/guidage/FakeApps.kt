package com.pasapasdev.guidage

import android.app.Application
import android.app.SearchManager
import android.content.ComponentName
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ActivityInfo
import android.content.pm.ApplicationInfo
import android.content.pm.LauncherApps
import android.content.pm.PackageInfo
import android.provider.MediaStore
import org.robolectric.Shadows.shadowOf
import org.robolectric.shadow.api.Shadow
import org.robolectric.shadows.ShadowLauncherApps
import org.robolectric.shadows.ShadowLooper

/** Fausses applis installées dans le téléphone simulé, avec ce qu'elles déclarent savoir ouvrir. */
class FakeApps(private val app: Application) {

    private val pm get() = shadowOf(app.packageManager)

    private val launcher get() = Shadow.extract<ShadowLauncherApps>(app.getSystemService(LauncherApps::class.java))

    /** Installe une appli avec une icône de lancement, et les filtres [handles]. Android le signale, sauf si [quiet]. */
    fun install(
        label: String, pkg: String, vararg handles: IntentFilter,
        category: Int = ApplicationInfo.CATEGORY_UNDEFINED, system: Boolean = false, quiet: Boolean = false
    ) {
        val about = ApplicationInfo().apply {
            packageName = pkg; name = pkg; nonLocalizedLabel = label; this.category = category; enabled = true
            flags = ApplicationInfo.FLAG_INSTALLED or (if (system) ApplicationInfo.FLAG_SYSTEM else 0)
        }
        val main = ActivityInfo().apply {
            packageName = pkg; name = "$pkg.Accueil"; nonLocalizedLabel = label; exported = true; enabled = true; applicationInfo = about
        }
        pm.installPackage(PackageInfo().apply { packageName = pkg; applicationInfo = about })
        pm.addOrUpdateActivity(main)
        val cn = ComponentName(pkg, main.name)
        pm.addIntentFilterForActivity(cn, IntentFilter(Intent.ACTION_MAIN).apply { addCategory(Intent.CATEGORY_LAUNCHER) })
        handles.forEach { pm.addIntentFilterForActivity(cn, it) }
        if (quiet) return
        launcher.notifyPackageAdded(pkg)
        ShadowLooper.idleMainLooper()
    }

    fun remove(pkg: String) {
        pm.removeActivity(ComponentName(pkg, "$pkg.Accueil"))   // sinon ses filtres resteraient
        pm.removePackage(pkg)
        launcher.notifyPackageRemoved(pkg)
        ShadowLooper.idleMainLooper()
    }

    companion object {
        /** Liens https de ces domaines (aucun : toutes les adresses, comme un navigateur). */
        fun links(vararg hosts: String) = IntentFilter(Intent.ACTION_VIEW).apply {
            addCategory(Intent.CATEGORY_DEFAULT); addCategory(Intent.CATEGORY_BROWSABLE)
            addDataScheme("https"); addDataScheme("http")
            hosts.forEach { addDataAuthority(it, null) }
        }

        fun search() = IntentFilter(Intent.ACTION_SEARCH).apply { addCategory(Intent.CATEGORY_DEFAULT) }
        fun playFromSearch() = IntentFilter(MediaStore.INTENT_ACTION_MEDIA_PLAY_FROM_SEARCH).apply { addCategory(Intent.CATEGORY_DEFAULT) }
        fun scheme(s: String) = IntentFilter(Intent.ACTION_VIEW).apply { addCategory(Intent.CATEGORY_DEFAULT); addCategory(Intent.CATEGORY_BROWSABLE); addDataScheme(s) }
    }

    /** La dictée du téléphone. */
    fun dictation() = install("Google", "com.google.android.googlequicksearchbox", IntentFilter(android.speech.RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply { addCategory(Intent.CATEGORY_DEFAULT) }, system = true)
    fun chrome() = install("Chrome", CHROME, links(), system = true)
    fun youtube() = install("YouTube", YOUTUBE, links("www.youtube.com", "youtu.be"), search(), category = ApplicationInfo.CATEGORY_VIDEO, system = true)
    fun leboncoin() = install("leboncoin", LEBONCOIN, links("www.leboncoin.fr"))
    fun facebook() = install("Facebook", FACEBOOK, category = ApplicationInfo.CATEGORY_SOCIAL)
    fun deezer() = install("Deezer", DEEZER, scheme("deezer"), playFromSearch(), category = ApplicationInfo.CATEGORY_AUDIO)
    fun spotify() = install("Spotify", SPOTIFY, links("open.spotify.com"), playFromSearch(), category = ApplicationInfo.CATEGORY_AUDIO)
}

const val CHROME = "com.android.chrome"
const val YOUTUBE = "com.google.android.youtube"
const val LEBONCOIN = "fr.leboncoin"
const val FACEBOOK = "com.facebook.katana"
const val DEEZER = "deezer.android.app"
const val SPOTIFY = "com.spotify.music"

/** Ce qui est lancé, quelle que soit la façon de le viser. */
val Intent.target: String? get() = component?.packageName ?: `package`
val Intent.searched: String? get() = getStringExtra(SearchManager.QUERY)
