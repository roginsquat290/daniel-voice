package com.daniel.voice

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.provider.ContactsContract.CommonDataKinds.Phone

/** Lecture du répertoire pour la page Contacts du clavier des yeux (tout reste sur le téléphone). */
object EyeContacts {

    private const val PREFS = "eye_contacts"

    fun hasPermission(ctx: Context) =
        ctx.checkSelfPermission(Manifest.permission.READ_CONTACTS) == PackageManager.PERMISSION_GRANTED

    /** Nombre d'appels / messages lancés depuis le clavier, par contact (sert au classement). */
    fun recordUse(ctx: Context, id: Long) {
        val sp = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        sp.edit().putInt("u$id", sp.getInt("u$id", 0) + 1).apply()
    }

    /** Tous les contacts qui ont au moins un numéro. À appeler hors du thread UI. */
    fun load(ctx: Context): List<EyeText.Contact> {
        if (!hasPermission(ctx)) return emptyList()
        val uses = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        @Suppress("DEPRECATION")
        val cols = arrayOf(
            Phone.CONTACT_ID, Phone.DISPLAY_NAME, Phone.NUMBER, Phone.TYPE, Phone.LABEL,
            Phone.STARRED, Phone.TIMES_CONTACTED, Phone.LAST_TIME_CONTACTED,
        )
        data class Acc(val name: String, var starred: Boolean, var times: Int, var last: Long, val nums: MutableList<EyeText.Number>)
        val map = LinkedHashMap<Long, Acc>()
        try {
            ctx.contentResolver.query(Phone.CONTENT_URI, cols, null, null, null)?.use { c ->
                while (c.moveToNext()) {
                    val id = c.getLong(0)
                    val name = c.getString(1) ?: continue
                    val num = c.getString(2) ?: continue
                    val type = c.getInt(3)
                    val label = when (type) {
                        Phone.TYPE_MOBILE -> "Mobile"
                        Phone.TYPE_HOME -> "Domicile"
                        Phone.TYPE_WORK, Phone.TYPE_WORK_MOBILE -> "Travail"
                        else -> c.getString(4)?.takeIf { it.isNotBlank() } ?: "Autre"
                    }
                    val a = map.getOrPut(id) { Acc(name, false, 0, 0L, mutableListOf()) }
                    a.starred = a.starred || c.getInt(5) == 1
                    a.times = maxOf(a.times, c.getInt(6))
                    a.last = maxOf(a.last, c.getLong(7))
                    a.nums.add(EyeText.Number(num, type, label))
                }
            }
        } catch (_: Exception) {
            return emptyList()
        }
        return map.map { (id, a) ->
            EyeText.Contact(
                id, a.name, EyeText.orderNumbers(a.nums, Phone.TYPE_MOBILE), a.starred, a.times, a.last, uses.getInt("u$id", 0)
            )
        }
    }
}
