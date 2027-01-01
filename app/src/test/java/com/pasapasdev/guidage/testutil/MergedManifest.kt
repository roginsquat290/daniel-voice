package com.pasapasdev.guidage.testutil

import org.w3c.dom.Element
import java.io.File
import javax.xml.parsers.DocumentBuilderFactory

/** Le manifeste livré de l'édition testée (fusionné, bibliothèques comprises). Son chemin est donné par app/build.gradle.kts. */
class MergedManifest {
    private val root: Element = DocumentBuilderFactory.newInstance().apply { isNamespaceAware = true }.newDocumentBuilder()
        .parse(File(System.getProperty("guidage.manifest") ?: error("Chemin du manifeste absent (voir app/build.gradle.kts)"))).documentElement

    private fun all(tag: String) = root.getElementsByTagName(tag).let { l -> (0 until l.length).map { l.item(it) as Element } }
    private fun Element.attr(name: String): String = getAttributeNS("http://schemas.android.com/apk/res/android", name)

    val permissions: Set<String> get() = all("uses-permission").map { it.attr("name") }.toSet()
    /** Écrans, services et récepteurs de Guidâge, par leur nom court. */
    val components: Set<String> get() = listOf("activity", "service", "receiver").flatMap { all(it) }
        .map { it.attr("name") }.filter { it.startsWith("com.pasapasdev.guidage.") }.map { it.removePrefix("com.pasapasdev.guidage.") }.toSet()
    val features: Set<String> get() = all("uses-feature").map { it.attr("name") }.toSet()
    val targetSdk: Int get() = all("uses-sdk").first().attr("targetSdkVersion").toInt()
    fun application(name: String): String = all("application").first().attr(name)
}
