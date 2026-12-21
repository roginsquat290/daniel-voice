package com.daniel.voice

import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/**
 * Géométrie pure (sans Android) de la traduction en direct : passage des coordonnées ML Kit
 * à l'image redressée, cadre d'un texte, placement à l'écran (FILL_CENTER) et cartes sans chevauchement.
 *
 * Image « brute » : le tampon de la caméra (rawW x rawH). Image « redressée » : la même tournée de
 * rot degrés dans le sens horaire, dans le sens de l'écran (largeur et hauteur échangées pour 90/270).
 */
object OverlayGeometry {

    /** Rectangle simple en flottants. */
    data class Box(val left: Float, val top: Float, val right: Float, val bottom: Float) {
        val width get() = right - left
        val height get() = bottom - top
        val cx get() = (left + right) / 2f
        val cy get() = (top + bottom) / 2f
    }

    /** Cadre d'un texte dans l'image redressée : centre, taille, inclinaison (degrés, entre -90 et 90). */
    data class Geo(val cx: Float, val cy: Float, val w: Float, val h: Float, val angle: Float)

    /** Taille de l'image redressée. */
    fun uprightSize(rawW: Int, rawH: Int, rot: Int): Pair<Int, Int> =
        if (((rot % 360) + 360) % 180 == 0) rawW to rawH else rawH to rawW

    /** Point du tampon brut -> point de l'image redressée (rotation horaire de rot degrés). */
    fun rawToUpright(x: Float, y: Float, rawW: Int, rawH: Int, rot: Int): Pair<Float, Float> =
        when (((rot % 360) + 360) % 360) {
            90 -> (rawH - y) to x
            180 -> (rawW - x) to (rawH - y)
            270 -> y to (rawW - x)
            else -> x to y
        }

    fun bounds(pts: FloatArray): Box {
        var l = Float.MAX_VALUE; var t = Float.MAX_VALUE; var r = -Float.MAX_VALUE; var b = -Float.MAX_VALUE
        var i = 0
        while (i + 1 < pts.size) {
            l = min(l, pts[i]); r = max(r, pts[i]); t = min(t, pts[i + 1]); b = max(b, pts[i + 1]); i += 2
        }
        return Box(l, t, r, b)
    }

    fun iou(a: Box, b: Box): Float {
        val iw = min(a.right, b.right) - max(a.left, b.left)
        val ih = min(a.bottom, b.bottom) - max(a.top, b.top)
        if (iw <= 0f || ih <= 0f) return 0f
        val inter = iw * ih
        val union = a.width * a.height + b.width * b.height - inter
        return if (union <= 0f) 0f else inter / union
    }

    private fun outside(bx: Box, w: Int, h: Int): Float {
        val tol = 0.02f * max(w, h)
        return max(0f, -tol - bx.left) + max(0f, bx.right - w - tol) + max(0f, -tol - bx.top) + max(0f, bx.bottom - h - tol)
    }

    /**
     * Coins (x0,y0,...,x3,y3 : haut-gauche, haut-droit, bas-droit, bas-gauche) ramenés dans l'image redressée.
     * Selon les appareils et les versions, ML Kit rend les coins soit déjà redressés, soit dans le tampon
     * brut : on garde la version qui colle au cadre englobant [box] (redressé), ou à défaut celle qui
     * tient dans l'image redressée.
     */
    fun uprightCorners(corners: FloatArray, box: Box?, rawW: Int, rawH: Int, rot: Int): FloatArray {
        val r = ((rot % 360) + 360) % 360
        if (r == 0) return corners
        val turned = FloatArray(corners.size)
        var i = 0
        while (i + 1 < corners.size) {
            val (x, y) = rawToUpright(corners[i], corners[i + 1], rawW, rawH, r)
            turned[i] = x; turned[i + 1] = y; i += 2
        }
        if (box != null && box.width > 0f && box.height > 0f) {
            val a = iou(bounds(corners), box)
            val b = iou(bounds(turned), box)
            if (a > 0.3f || b > 0.3f) return if (b > a) turned else corners
        }
        val (uw, uh) = uprightSize(rawW, rawH, r)
        return if (outside(bounds(turned), uw, uh) < outside(bounds(corners), uw, uh)) turned else corners
    }

    /**
     * Vrai si presque toutes les lignes sont « verticales » (vers -90/90 degrés) alors que l'image a été
     * tournée de 90 ou 270 degrés : les coordonnées sont alors encore celles du tampon brut.
     */
    fun frameLooksRaw(angles: List<Float>, rot: Int): Boolean {
        if (((rot % 360) + 360) % 180 == 0 || angles.size < 3) return false
        val vertical = angles.count { abs(normAngle(it)) > 60f }
        return vertical >= angles.size * 0.7f
    }

    /** Angle ramené entre -90 et 90 (un texte n'est jamais dessiné à l'envers). */
    fun normAngle(a: Float): Float {
        var x = a % 360f
        if (x > 180f) x -= 360f
        if (x <= -180f) x += 360f
        if (x > 90f) x -= 180f
        if (x <= -90f) x += 180f
        return x
    }

    /** Cadre d'un texte à partir de ses coins redressés ; [box] sert de garde-fou. */
    fun geometry(corners: FloatArray?, box: Box?): Geo? {
        if (corners == null || corners.size < 8) {
            box ?: return null
            return Geo(box.cx, box.cy, box.width, box.height, 0f)
        }
        val dx = corners[2] - corners[0]
        val dy = corners[3] - corners[1]
        var angle = normAngle(Math.toDegrees(atan2(dy.toDouble(), dx.toDouble())).toFloat())
        val w = kotlin.math.hypot(dx, dy)
        val h = kotlin.math.hypot(corners[4] - corners[2], corners[5] - corners[3])
        val cx = (corners[0] + corners[2] + corners[4] + corners[6]) / 4f
        val cy = (corners[1] + corners[3] + corners[5] + corners[7]) / 4f
        // Un cadre englobant plus large que haut contredit un texte presque vertical : on suit le cadre
        if (box != null && abs(angle) > 45f && box.width > box.height * 1.2f) {
            return Geo(box.cx, box.cy, box.width, box.height, 0f)
        }
        if (abs(angle) < 4f) angle = 0f
        return Geo(cx, cy, max(w, 1f), max(h, 1f), angle)
    }

    /** Cadre commun de plusieurs lignes (un paragraphe), dans l'inclinaison moyenne des lignes. */
    fun union(parts: List<Geo>): Geo? {
        if (parts.isEmpty()) return null
        if (parts.size == 1) return parts[0]
        val a = parts.map { it.angle }.average().toFloat().let { if (abs(it) < 4f) 0f else it }
        val rad = Math.toRadians(a.toDouble())
        val c = cos(rad).toFloat(); val s = sin(rad).toFloat()
        var uMin = Float.MAX_VALUE; var uMax = -Float.MAX_VALUE; var vMin = Float.MAX_VALUE; var vMax = -Float.MAX_VALUE
        for (p in parts) {
            val pr = Math.toRadians(p.angle.toDouble())
            val pc = cos(pr).toFloat(); val ps = sin(pr).toFloat()
            for ((lx, ly) in listOf(-1f to -1f, 1f to -1f, 1f to 1f, -1f to 1f)) {
                val x = p.cx + lx * p.w / 2 * pc - ly * p.h / 2 * ps
                val y = p.cy + lx * p.w / 2 * ps + ly * p.h / 2 * pc
                val u = x * c + y * s
                val v = -x * s + y * c
                uMin = min(uMin, u); uMax = max(uMax, u); vMin = min(vMin, v); vMax = max(vMax, v)
            }
        }
        val uc = (uMin + uMax) / 2f; val vc = (vMin + vMax) / 2f
        return Geo(uc * c - vc * s, uc * s + vc * c, uMax - uMin, vMax - vMin, a)
    }

    /** Échelle et décalage de PreviewView en FILL_CENTER (même échelle sur les deux axes, centré, rogné). */
    data class Mapping(val scale: Float, val ox: Float, val oy: Float) {
        fun x(v: Float) = ox + v * scale
        fun y(v: Float) = oy + v * scale
    }

    fun fillCenter(srcW: Int, srcH: Int, viewW: Int, viewH: Int): Mapping {
        if (srcW <= 0 || srcH <= 0) return Mapping(1f, 0f, 0f)
        val scale = max(viewW / srcW.toFloat(), viewH / srcH.toFloat())
        return Mapping(scale, (viewW - srcW * scale) / 2f, (viewH - srcH * scale) / 2f)
    }

    /**
     * Cartes à l'écran sans chevauchement : de haut en bas, une carte qui en recouvre une autre
     * (horizontalement aussi) descend juste en dessous, puis tout reste dans l'écran.
     * Renvoie le décalage vertical à appliquer à chaque carte (même ordre que [cards]).
     */
    fun avoidOverlaps(cards: List<Box>, viewH: Float, gap: Float): FloatArray {
        val shift = FloatArray(cards.size)
        val order = cards.indices.sortedBy { cards[it].top }
        val placed = ArrayList<Box>()
        for (i in order) {
            val c = cards[i]
            var top = c.top
            var moved = true
            var guard = 0
            while (moved && guard++ < cards.size + 1) {
                moved = false
                for (p in placed) {
                    val hOverlap = min(c.right, p.right) - max(c.left, p.left) > 0f
                    if (hOverlap && top < p.bottom + gap && top + c.height > p.top - gap) {
                        top = p.bottom + gap; moved = true
                    }
                }
            }
            if (top + c.height > viewH) top = max(0f, viewH - c.height)
            if (top < 0f) top = 0f
            shift[i] = top - c.top
            placed.add(Box(c.left, top, c.right, top + c.height))
        }
        return shift
    }
}
