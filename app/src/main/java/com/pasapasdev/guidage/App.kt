package com.pasapasdev.guidage

import android.app.Application
import android.content.res.Configuration

/** Choisit la langue de Guidâge avant tout le reste : un écran, le contrôle de l'écran ou un réflexe peuvent s'éveiller les premiers. */
class App : Application() {

    override fun onCreate() {
        super.onCreate()
        Lang.load(this)
    }

    /** Le téléphone manque de mémoire. Quand Guidâge est seulement caché ([TRIM_MEMORY_UI_HIDDEN]), il guide peut-être : la voix reste. */
    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        if (level != TRIM_MEMORY_UI_HIDDEN && level >= TRIM_MEMORY_RUNNING_LOW && !Speaker.talking) NaturalVoice.sleep()
    }

    /** La langue du téléphone vient peut-être de changer. */
    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        val before = Lang.locale
        Lang.load(this)
        if (Lang.locale != before) Speaker.refreshAll()
    }
}
