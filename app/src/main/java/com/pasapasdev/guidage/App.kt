package com.pasapasdev.guidage

import android.app.Application
import android.content.res.Configuration

/** Choisit la langue de Guidâge avant tout le reste : un écran, le contrôle de l'écran ou un réflexe peuvent s'éveiller les premiers. */
class App : Application() {

    override fun onCreate() {
        super.onCreate()
        Lang.load(this)
    }

    /** La langue du téléphone vient peut-être de changer. */
    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        val before = Lang.locale
        Lang.load(this)
        if (Lang.locale != before) Speaker.refreshAll()
    }
}
