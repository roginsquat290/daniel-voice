package com.pasapasdev.guidage

import android.content.Context

/**
 * L'appli a changé de nom le 1er janvier 2027, et d'identité pour Android : l'ancienne reste installée à côté, avec son accès à l'écran.
 * On la retrouve ici par son nom, pour proposer de l'enlever. Ce fichier partira quand plus personne ne l'aura.
 */
object OldApp {
    const val NAME = "Guidoigt"

    /** Son identifiant, ou null si elle n'est pas là. Lent la première fois : hors du fil principal. */
    fun find(ctx: Context): String? = try {
        InstalledApps.of(ctx).all().firstOrNull { it.label == NAME && it.pkg != ctx.packageName }?.pkg
    } catch (_: Exception) {
        null
    }
}
