package com.pasapasdev.guidage.testutil

import java.io.File
import java.io.RandomAccessFile

/** Outils pour les tests JVM : champs statiques d'android.jar (null par défaut) et objets sans constructeur. */
object JvmHacks {
    // sun.misc.Unsafe par réflexion (absent du classpath Android à la compilation)
    private val unsafeCls: Class<*> by lazy { Class.forName("sun.misc.Unsafe") }
    private val unsafe: Any by lazy {
        val f = unsafeCls.getDeclaredField("theUnsafe")
        f.isAccessible = true
        f.get(null)
    }
    private fun call(name: String, types: Array<Class<*>>, vararg args: Any?): Any? =
        unsafeCls.getMethod(name, *types).invoke(unsafe, *args)

    fun setStatic(cls: Class<*>, name: String, value: Any?) {
        val f = cls.getDeclaredField(name)
        val base = call("staticFieldBase", arrayOf(java.lang.reflect.Field::class.java), f)
        val off = call("staticFieldOffset", arrayOf(java.lang.reflect.Field::class.java), f) as Long
        call("putObject", arrayOf(Any::class.java, Long::class.javaPrimitiveType!!, Any::class.java), base, off, value)
    }

    private var uriCount = 0
    /** android.net.Uri concret pour les tests JVM. */
    fun fakeUri(): android.net.Uri = android.net.TestUri("//test/" + (uriCount++))

    /** Fichier creux de [bytes] octets (pour simuler un modèle d'IA locale installé). */
    fun sparseFile(f: File, bytes: Long) {
        f.parentFile?.mkdirs()
        RandomAccessFile(f, "rw").use { it.setLength(bytes) }
    }
}
