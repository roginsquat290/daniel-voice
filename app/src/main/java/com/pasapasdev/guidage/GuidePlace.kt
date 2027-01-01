package com.pasapasdev.guidage

import kotlin.math.abs
import kotlin.math.hypot

/**
 * Où poser la carte de « Montre-moi comment ». Jamais sur l'endroit à toucher ; et tant que Guidâge ne sait pas où il est, jamais sur un
 * bouton qui pourrait être le bon. Pour le reste, elle se met près de l'endroit entouré, cache le moins de choses possible et bouge peu.
 * Logique pure, sans Android (GuidePlaceTest).
 */
object GuidePlace {

    data class At(val x: Int, val y: Int)

    enum class Kind { BUTTON, FIELD, ITEM, TEXT }

    /** Une chose visible à l'écran. [worth] : ce qu'elle vaut parmi les siennes (dans une conversation, le dernier message compte plus). */
    data class Thing(val zone: Zone, val kind: Kind, val worth: Float = 1f)

    /** Ce que l'écran montre. Un vrai bouton, un champ, une ligne ou une photo parmi d'autres, un simple texte : cela ne se cache pas pareil. */
    fun things(s: GuideScreen): List<Thing> {
        val whole = s.width.toLong() * s.height
        val bottom = (if (s.keyboardTop > 0) s.keyboardTop else s.height).coerceAtLeast(1)
        fun touch(b: Spot) = b.clickable || b.editable || b.checked != null
        fun small(b: Spot) = b.zone.width < s.width * 0.45 && b.zone.height < s.height * 0.11
        fun size(b: Spot) = b.zone.width / 24 to b.zone.height / 24
        // Six éléments de la même taille : les photos d'un album, les icônes de l'accueil. Ce ne sont pas des boutons à part.
        val many = s.spots.filter { touch(it) && !it.editable && small(it) }.groupingBy(::size).eachCount().filterValues { it >= 6 }.keys
        // Une conversation se lit par le bas, une page ou une liste par le haut
        val talk = s.spots.any { it.editable && it.zone.cy > bottom * 0.75 }
        return s.spots.mapNotNull { b ->
            if (b.zone.area > whole / 3 || b.zone.area == 0L || b.zone.top >= bottom) return@mapNotNull null
            val down = b.zone.cy.coerceIn(0, bottom).toFloat() / bottom
            val kind = when {
                b.editable -> Kind.FIELD
                touch(b) && small(b) && size(b) !in many -> Kind.BUTTON
                touch(b) || b.long -> Kind.ITEM
                b.label.isNotBlank() -> Kind.TEXT
                else -> return@mapNotNull null
            }
            Thing(b.zone, kind, if (kind == Kind.BUTTON || kind == Kind.FIELD) 1f else 0.5f + if (talk) down else 1 - down)
        }
    }

    /**
     * [w] et [h] : la carte. [room] : la place libre (sans les barres d'Android ni le clavier). [dp] : la densité. [now] : où elle est déjà,
     * et [stay], ce qu'il faut gagner pour l'en faire bouger.
     */
    fun of(card: GuideCard, things: List<Thing>, w: Int, h: Int, room: Zone, dp: Float, now: At? = null, stay: Float = STAY): At {
        val z = card.zone
        val gap = (GAP * dp).toInt()
        val low = (room.bottom - h).coerceAtLeast(room.top)
        val right = (room.right - w).coerceAtLeast(room.left)
        val keep = keep(card, things, room, dp)
        fun cost(a: At): Float {
            val r = Zone(a.x, a.y, a.x + w, a.y + h)
            var c = 0f
            for ((k, weight) in keep) c += weight * hides(r, k)
            if (z == null) return c + abs(a.y - (room.top + (low - room.top) * REST)) / room.height.coerceAtLeast(1) * 2
            val far = far(r, z)
            // Sur l'endroit à toucher, ou collée à lui : jamais, s'il y a de la place ailleurs
            if (far < gap) c += 100 + 900 * hides(r, z)
            // La main arrive par le bas : elle cacherait une carte posée sous l'endroit à toucher
            if (r.top >= z.bottom && z.cy > room.cy) c += 2f
            if (r.bottom <= z.top && z.cy <= room.cy) c += 1f
            return c + 6f * far / room.height.coerceAtLeast(1)
        }
        val xs = (listOfNotNull(z?.let { it.cx - w / 2 }, (room.left + right) / 2, room.left, right, z?.let { it.right + gap }, z?.let { it.left - gap - w }))
            .map { it.coerceIn(room.left, right) }.distinct()
        val ys = (listOfNotNull(z?.let { it.top - gap - h }, z?.let { it.bottom + gap }, z?.let { it.cy - h / 2 }) + (room.top..low step (8 * dp).toInt().coerceAtLeast(1)) + low)
            .map { it.coerceIn(room.top, low) }.distinct()
        val all = ys.flatMap { y -> xs.map { x -> At(x, y) } }
        val best = all.minBy(::cost)
        val here = now?.let { At(it.x.coerceIn(room.left, right), it.y.coerceIn(room.top, low)) } ?: return best
        return if (cost(here) <= cost(best) + stay) here else best
    }

    /** Ce que la carte évite de couvrir pendant ce geste, et ce que coûterait de le couvrir en entier. */
    private fun keep(card: GuideCard, things: List<Thing>, room: Zone, dp: Float): List<Pair<Zone, Float>> {
        val z = card.zone
        val out = ArrayList<Pair<Zone, Float>>(things.size + 3)
        for (t in things) {
            if (z != null && z.overlap(t.zone) > 0.5f) continue // l'endroit entouré et ce qu'il contient : déjà interdits
            out.add(t.zone to t.worth * when {
                // L'endroit est connu : la carte reste tout près, quitte à cacher un peu de la page
                z != null -> when (t.kind) { Kind.BUTTON -> 6f; Kind.FIELD -> 8f; Kind.ITEM -> 0.4f; Kind.TEXT -> 0.1f }
                // L'utilisateur choisit lui-même dans la page
                card.free -> when (t.kind) { Kind.BUTTON -> 3f; Kind.FIELD -> 3f; Kind.ITEM -> 6f; Kind.TEXT -> 0.5f }
                // Pas encore trouvé : chaque bouton est peut-être le bon
                else -> when (t.kind) { Kind.BUTTON -> 10f; Kind.FIELD -> 12f; Kind.ITEM -> 2f; Kind.TEXT -> 0.5f }
            })
        }
        card.next?.let { out.add(it to 60f) }
        if (z == null) likely(card.at, room)?.let { out.add(it to 40f) }
        // Au-dessus d'un doigt qui reste posé, l'appli montre souvent quelque chose : le cadenas du micro, le menu d'un message
        else if (card.long) out.add(Zone(z.left, (z.top - LIFT * dp).toInt(), z.right, z.top) to 15f)
        return out
    }

    /** « bas droite » : le coin où l'endroit devrait apparaître. */
    private fun likely(at: String, room: Zone): Zone? {
        val up = "haut" in at
        val down = "bas" in at
        val left = "gauche" in at
        val right = "droite" in at
        if (!up && !down && !left && !right) return null
        val third = room.height / 3
        val half = room.width / 2
        return Zone(if (right && !left) room.left + half else room.left, if (down && !up) room.bottom - third else room.top, if (left && !right) room.left + half else room.right, if (up && !down) room.top + third else room.bottom)
    }

    /** Part de [z] que la carte [r] cache, de 0 à 1. */
    private fun hides(r: Zone, z: Zone): Float {
        val w = minOf(r.right, z.right) - maxOf(r.left, z.left)
        val h = minOf(r.bottom, z.bottom) - maxOf(r.top, z.top)
        return if (w <= 0 || h <= 0) 0f else w.toFloat() * h / z.area.coerceAtLeast(1)
    }

    /** L'écart entre deux rectangles, 0 s'ils se touchent. */
    fun far(a: Zone, b: Zone): Float =
        hypot(maxOf(b.left - a.right, a.left - b.right, 0).toFloat(), maxOf(b.top - a.bottom, a.top - b.bottom, 0).toFloat())

    /** L'écart entre la carte et l'endroit entouré, en dp. */
    const val GAP = 24
    private const val LIFT = 130
    /** Sans rien à éviter, un peu sous le milieu : les barres de boutons sont en haut et en bas. */
    private const val REST = 0.62f

    /** Une carte qui saute sans arrêt ne se lit pas : pendant un geste, elle ne bouge que pour une bonne raison. */
    const val STAY = 3f
    /** Un nouvel endroit vient d'être trouvé : elle le rejoint. */
    const val JOIN = 0.5f
    /** L'utilisateur l'a déplacée lui-même : elle ne part que si elle cache ce qu'il doit toucher. */
    const val HELD = 40f
}
