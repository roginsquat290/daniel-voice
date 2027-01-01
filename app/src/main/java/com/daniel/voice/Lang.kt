package com.daniel.voice

/** Le texte [fr], dans la langue choisie. {0}, {1}… y sont remplacés par [args]. */
fun tr(fr: String, vararg args: Any): String {
    var t = fr
    args.forEachIndexed { i, a -> t = t.replace("{$i}", a.toString()) }
    return t
}
