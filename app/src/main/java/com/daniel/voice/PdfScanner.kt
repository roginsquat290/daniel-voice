package com.daniel.voice

import android.app.Activity
import android.app.AlertDialog
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.os.Handler
import android.os.Looper
import android.provider.MediaStore
import android.text.Layout
import android.text.SpannableStringBuilder
import android.text.Spanned
import android.text.StaticLayout
import android.text.TextPaint
import android.text.style.StyleSpan
import android.util.TypedValue
import android.view.Gravity
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.TextView
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.result.ActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.FileProvider
import com.google.android.gms.tasks.Tasks
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.documentscanner.GmsDocumentScannerOptions
import com.google.mlkit.vision.documentscanner.GmsDocumentScanning
import com.google.mlkit.vision.documentscanner.GmsDocumentScanningResult
import com.google.mlkit.vision.text.Text
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.io.OutputStream
import java.text.Normalizer
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.Executors
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * "Scanner en PDF organisé" : scanne un tableau de classe ou des pages de document
 * (détection des bords, recadrage, redressement par le scanner ML Kit), lit le texte,
 * le met en forme (IA si disponible, sinon heuristique) et crée un PDF propre.
 *
 * À construire dans onCreate (enregistre un ActivityResult launcher).
 */
class PdfScanner(private val activity: ComponentActivity) {

    private val main = Handler(Looper.getMainLooper())
    private val executor = Executors.newSingleThreadExecutor()
    private var pendingTitle: String? = null

    private val launcher = activity.registerForActivityResult(
        ActivityResultContracts.StartIntentSenderForResult()
    ) { result -> onScanResult(result) }

    fun scan(title: String? = null) {
        pendingTitle = title?.trim()?.takeIf { it.isNotEmpty() }
        val options = GmsDocumentScannerOptions.Builder()
            .setGalleryImportAllowed(true)
            .setPageLimit(MAX_PAGES)
            .setResultFormats(GmsDocumentScannerOptions.RESULT_FORMAT_JPEG)
            .setScannerMode(GmsDocumentScannerOptions.SCANNER_MODE_FULL)
            .build()
        try {
            GmsDocumentScanning.getClient(options).getStartScanIntent(activity)
                .addOnSuccessListener { sender ->
                    try {
                        launcher.launch(IntentSenderRequest.Builder(sender).build())
                    } catch (e: Exception) {
                        toast(UNAVAILABLE)
                    }
                }
                .addOnFailureListener { toast(UNAVAILABLE) }
        } catch (e: Exception) {
            toast(UNAVAILABLE)
        }
    }

    // ---------------------------------------------------------------------------------
    // Résultat du scanner
    // ---------------------------------------------------------------------------------

    private fun onScanResult(result: ActivityResult) {
        if (result.resultCode != Activity.RESULT_OK) return // annulé par l'utilisateur
        val scan = GmsDocumentScanningResult.fromActivityResultIntent(result.data)
        val uris = scan?.pages?.map { it.imageUri }.orEmpty()
        if (uris.isEmpty()) {
            toast("Aucune page n'a été scannée.")
            return
        }
        val title = pendingTitle
        val progress = ProgressUi(activity)
        progress.show("Préparation des pages...")
        val ctx = activity.applicationContext
        executor.execute {
            try {
                val out = process(ctx, uris, title) { msg -> main.post { progress.update(msg) } }
                main.post {
                    progress.dismiss()
                    showDone(out)
                }
            } catch (e: Throwable) {
                main.post {
                    progress.dismiss()
                    showError(e)
                }
            }
        }
    }

    private class Saved(val uri: Uri, val name: String)

    private class PageData(val bitmap: Bitmap, val text: Text?)

    private fun process(ctx: Context, uris: List<Uri>, title: String?, report: (String) -> Unit): Saved {
        val n = uris.size
        val recognizer = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
        val pages = ArrayList<PageData>(n)
        try {
            for ((i, uri) in uris.withIndex()) {
                report("Lecture du texte... page ${i + 1}/$n")
                val bmp = loadScaled(ctx, uri, MAX_IMAGE_PX)
                    ?: throw IllegalStateException("Impossible de lire la page ${i + 1}.")
                val text = try {
                    Tasks.await(recognizer.process(InputImage.fromBitmap(bmp, 0)))
                } catch (e: Exception) {
                    null
                }
                pages.add(PageData(bmp, text))
            }
        } finally {
            recognizer.close()
        }

        // Mise en forme des notes
        val aiAvailable = try { AiVision.provider(ctx, "pdf") != null } catch (e: Exception) { false }
        val notes = StringBuilder()
        for ((i, p) in pages.withIndex()) {
            val ocr = ocrText(p.text)
            report(if (n > 1) "Mise en forme des notes... page ${i + 1}/$n" else "Mise en forme des notes...")
            var md: String? = null
            if (aiAvailable && (ocr.isNotBlank() || i == 0)) {
                md = try {
                    val jpeg = jpegBytes(p.bitmap, AI_IMAGE_PX, 85)
                    cleanAi(AiVision.ask(ctx, jpeg, aiPrompt(ocr, i, n), usage = "pdf", sensitiveHint = ocr))
                } catch (e: Exception) {
                    null
                }
                if (md != null && md.length < max(40, ocr.length / 6)) md = null // réponse trop pauvre
            }
            if (md == null) md = heuristicNotes(p.text)
            if (md.isNotBlank()) {
                if (notes.isNotEmpty()) notes.append("\n\n")
                notes.append(md.trim())
            }
        }

        // Titre
        var notesMd = notes.toString()
        val aiTitle = Regex("^#\\s+(.+)$", RegexOption.MULTILINE).find(notesMd)?.groupValues?.get(1)?.trim()
            ?.replace("**", "")?.takeIf { it.length in 2..90 }
        val now = Date()
        val finalTitle = title ?: aiTitle
            ?: "Scan du " + SimpleDateFormat("d MMMM yyyy", Locale.FRANCE).format(now)
        // Le titre est déjà sur la couverture : on retire le premier "# titre" identique
        if (aiTitle != null && finalTitle == aiTitle) {
            notesMd = notesMd.replaceFirst(Regex("^#\\s+.+$", RegexOption.MULTILINE), "").trim()
        }

        report("Création du PDF...")
        val bytes = buildPdf(finalTitle, now, pages.map { it.bitmap }, notesMd)
        pages.forEach { it.bitmap.recycle() }

        val fileName = sanitize(finalTitle) + "-" + SimpleDateFormat("yyyyMMdd-HHmm", Locale.US).format(now) + ".pdf"
        return save(ctx, fileName, bytes)
    }

    // ---------------------------------------------------------------------------------
    // Texte : OCR, IA, heuristique
    // ---------------------------------------------------------------------------------

    /** Texte OCR en ordre de lecture (blocs triés de haut en bas, puis gauche à droite). */
    private fun ocrText(text: Text?): String {
        if (text == null) return ""
        return sortedBlocks(text).joinToString("\n\n") { b -> b.lines.joinToString("\n") { it.text } }
    }

    private fun sortedBlocks(text: Text): List<Text.TextBlock> =
        text.textBlocks.sortedWith(compareBy({ (it.boundingBox?.top ?: 0) / 40 }, { it.boundingBox?.left ?: 0 }))

    private fun aiPrompt(ocr: String, index: Int, total: Int): String {
        val sb = StringBuilder()
        sb.append("Nouvelle consigne, prioritaire sur la consigne de réponse courte : cette fois tu ne parles pas, tu rédiges un document écrit, aussi long que nécessaire. ")
        sb.append("L'image est une page scannée (tableau de classe, cours ou document). ")
        sb.append("Transforme son contenu en notes de cours propres et bien organisées. ")
        if (index == 0) sb.append("Commence par un titre principal sur une ligne commençant par \"# \". ")
        else sb.append("C'est la page ${index + 1} sur $total : ne mets pas de titre principal \"# \", commence directement par les sections. ")
        sb.append("Organise en sections avec des titres \"## \", puis des listes à puces \"- \". ")
        sb.append("Mets les mots importants en **gras**. ")
        sb.append("Écris les formules en notation simple et lisible sur une ligne (par exemple : x^2 + 3x - 4 = 0, racine(2), a/b, intégrale de 0 à 1 de f(x) dx). ")
        sb.append("Garde la langue d'origine du document. N'invente rien, ne rajoute aucune explication absente de la page, corrige seulement les erreurs évidentes de lecture. ")
        sb.append("Réponds uniquement avec les notes en Markdown simple (#, ##, -, **gras**), sans phrase d'introduction ni de conclusion, sans bloc de code.")
        if (ocr.isNotBlank()) {
            sb.append("\n\nTexte lu automatiquement sur la page (peut contenir des erreurs, sers-t'en avec l'image) :\n")
            sb.append(ocr.take(6000))
        }
        return sb.toString()
    }

    private fun cleanAi(s: String): String? {
        var t = s.trim()
        if (t.startsWith("```")) {
            t = t.removePrefix("```markdown").removePrefix("```md").removePrefix("```")
            t = t.removeSuffix("```").trim()
        }
        return t.takeIf { it.isNotBlank() }
    }

    /** Structure déduite de l'OCR seul : chaque bloc = paragraphe ; lignes courtes ressemblant à un titre = titre. */
    private fun heuristicNotes(text: Text?): String {
        if (text == null) return ""
        val blocks = sortedBlocks(text)
        val heights = blocks.flatMap { b -> b.lines.mapNotNull { it.boundingBox?.height() } }.sorted()
        val median = if (heights.isEmpty()) 0 else heights[heights.size / 2]
        val sb = StringBuilder()
        for (b in blocks) {
            val para = StringBuilder()
            fun flush() {
                if (para.isNotEmpty()) {
                    sb.append(para.toString().trim()).append("\n\n")
                    para.clear()
                }
            }
            for (line in b.lines) {
                val t = line.text.trim()
                if (t.isEmpty()) continue
                val h = line.boundingBox?.height() ?: 0
                val letters = t.filter { it.isLetter() }
                val allCaps = letters.length >= 3 && letters == letters.uppercase(Locale.ROOT)
                val short = t.length <= 60
                val looksTitle = short && (allCaps || t.endsWith(":") || (median > 0 && h > median * 1.4))
                val bullet = Regex("^[-•*·>]\\s*(.+)").find(t)?.groupValues?.get(1)
                    ?: Regex("^(\\d{1,2}[.)])\\s+(.+)").find(t)?.let { it.groupValues[1] + " " + it.groupValues[2] }
                when {
                    looksTitle -> {
                        flush()
                        sb.append("## ").append(t.removeSuffix(":").trim()).append("\n\n")
                    }
                    bullet != null -> {
                        flush()
                        sb.append("- ").append(bullet.trim()).append("\n")
                    }
                    else -> {
                        if (para.isNotEmpty()) para.append(' ')
                        para.append(t)
                    }
                }
            }
            flush()
            if (!sb.endsWith("\n\n")) sb.append("\n")
        }
        return sb.toString().trim()
    }

    // ---------------------------------------------------------------------------------
    // PDF
    // ---------------------------------------------------------------------------------

    private inner class PdfWriter(val doc: PdfDocument) {
        var pageNo = 0
        var page: PdfDocument.Page? = null
        var y = 0f

        fun newPage(): Canvas {
            finishPage()
            pageNo++
            val info = PdfDocument.PageInfo.Builder(PAGE_W, PAGE_H, pageNo).create()
            val p = doc.startPage(info)
            page = p
            y = MARGIN.toFloat()
            return p.canvas
        }

        fun finishPage() {
            val p = page ?: return
            drawFooter(p.canvas, pageNo)
            doc.finishPage(p)
            page = null
        }

        val canvas: Canvas get() = page?.canvas ?: newPage()
        val bottom: Float get() = (PAGE_H - MARGIN - FOOTER_H).toFloat()
    }

    private fun buildPdf(title: String, date: Date, images: List<Bitmap>, notesMd: String): ByteArray {
        val doc = PdfDocument()
        try {
            val w = PdfWriter(doc)
            val contentW = PAGE_W - 2 * MARGIN

            // Couverture / en-tête page 1
            var c = w.newPage()
            val bar = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                shader = LinearGradient(0f, 0f, PAGE_W.toFloat(), 0f, INDIGO, CYAN, Shader.TileMode.CLAMP)
            }
            c.drawRect(0f, 0f, PAGE_W.toFloat(), 10f, bar)
            w.y = MARGIN + 24f
            val titleLayout = layout(SpannableStringBuilder(title), textPaint(26f, true, DARK), contentW)
            drawLayout(c, titleLayout, MARGIN.toFloat(), w.y)
            w.y += titleLayout.height + 10f
            val dateStr = SimpleDateFormat("EEEE d MMMM yyyy 'à' HH:mm", Locale.FRANCE).format(date)
                .replaceFirstChar { it.titlecase(Locale.FRANCE) }
            val meta = textPaint(11f, false, GREY)
            c.drawText(dateStr, MARGIN.toFloat(), w.y + 11f, meta)
            w.y += 18f
            val brand = textPaint(11f, true, INDIGO)
            c.drawText("Créé avec Daniel", MARGIN.toFloat(), w.y + 11f, brand)
            w.y += 22f
            val accent = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                shader = LinearGradient(MARGIN.toFloat(), 0f, MARGIN + 120f, 0f, INDIGO, CYAN, Shader.TileMode.CLAMP)
            }
            c.drawRoundRect(RectF(MARGIN.toFloat(), w.y, MARGIN + 120f, w.y + 4f), 2f, 2f, accent)
            w.y += 26f
            val summary = textPaint(11f, false, GREY)
            val s = "${images.size} page${if (images.size > 1) "s" else ""} scannée${if (images.size > 1) "s" else ""}" +
                if (notesMd.isNotBlank()) ", suivie${if (images.size > 1) "s" else ""} des notes organisées." else "."
            c.drawText(s, MARGIN.toFloat(), w.y + 11f, summary)
            w.y += 30f

            // Section "Pages" : chaque page scannée sur sa propre page PDF.
            // La première image tient sous l'en-tête si elle y entre assez grande, sinon nouvelle page.
            for ((i, bmp) in images.withIndex()) {
                val headerH = 26f
                val availTop: Float
                if (i == 0 && (w.bottom - w.y) > PAGE_H * 0.45f) {
                    availTop = w.y
                } else {
                    c = w.newPage()
                    availTop = w.y
                }
                c = w.canvas
                drawSectionLabel(c, if (images.size > 1) "Pages - ${i + 1}/${images.size}" else "Page scannée", availTop)
                val top = availTop + headerH
                val boxH = w.bottom - top
                val scale = min(contentW / bmp.width.toFloat(), boxH / bmp.height.toFloat())
                val dw = bmp.width * scale
                val dh = bmp.height * scale
                val left = MARGIN + (contentW - dw) / 2f
                val dst = RectF(left, top, left + dw, top + dh)
                c.drawBitmap(bmp, null, dst, Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG))
                val border = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    style = Paint.Style.STROKE; strokeWidth = 0.6f; color = LIGHT
                }
                c.drawRect(dst, border)
                w.y = w.bottom
            }

            // Section "Notes organisées"
            if (notesMd.isNotBlank()) {
                c = w.newPage()
                drawSectionLabel(c, "Notes organisées", w.y)
                w.y += 34f
                renderMarkdown(w, notesMd, contentW)
            }
            w.finishPage()

            val bos = ByteArrayOutputStream()
            doc.writeTo(bos)
            return bos.toByteArray()
        } finally {
            doc.close()
        }
    }

    private fun drawSectionLabel(c: Canvas, label: String, top: Float) {
        val p = textPaint(13f, true, INDIGO)
        c.drawText(label, MARGIN.toFloat(), top + 13f, p)
        val line = Paint().apply { color = LIGHT; strokeWidth = 0.8f }
        c.drawLine(MARGIN.toFloat(), top + 19f, (PAGE_W - MARGIN).toFloat(), top + 19f, line)
    }

    private fun drawFooter(c: Canvas, n: Int) {
        val p = textPaint(9f, false, GREY)
        val y = (PAGE_H - MARGIN / 2).toFloat()
        c.drawText("Daniel", MARGIN.toFloat(), y, p)
        val label = n.toString()
        c.drawText(label, PAGE_W - MARGIN - p.measureText(label), y, p)
    }

    private enum class Kind { H1, H2, H3, BULLET, NUMBER, PARA }

    private fun renderMarkdown(w: PdfWriter, md: String, contentW: Int) {
        val lines = md.replace("\r", "").lines()
        val para = StringBuilder()

        fun emit(kind: Kind, raw: String, marker: String = "") {
            val (size, bold, color, before, after) = when (kind) {
                Kind.H1 -> Style(20f, true, DARK, 16f, 8f)
                Kind.H2 -> Style(15.5f, true, INDIGO, 14f, 6f)
                Kind.H3 -> Style(13f, true, DARK, 10f, 4f)
                Kind.BULLET, Kind.NUMBER -> Style(11.5f, false, DARK, 1.5f, 1.5f)
                Kind.PARA -> Style(11.5f, false, DARK, 4f, 6f)
            }
            val indent = if (kind == Kind.BULLET || kind == Kind.NUMBER) 18 else 0
            val paint = textPaint(size, bold, color)
            val lay = layout(inlineBold(raw), paint, contentW - indent)
            // ne pas laisser un titre seul en bas de page
            val keep = if (kind == Kind.H1 || kind == Kind.H2 || kind == Kind.H3) lay.height + 40f else 0f
            if (w.y + before + min(lay.height.toFloat(), 60f) + keep > w.bottom && w.y > MARGIN + 1) w.newPage()
            else if (w.y > MARGIN + 1) w.y += before
            val x = (MARGIN + indent).toFloat()
            if (marker.isNotEmpty()) {
                val c = w.canvas
                val baseline = w.y + lay.getLineBaseline(0)
                if (kind == Kind.BULLET) {
                    val dot = Paint(Paint.ANTI_ALIAS_FLAG).apply { this.color = INDIGO }
                    c.drawCircle(MARGIN + 7f, baseline - size * 0.33f, 2.2f, dot)
                } else {
                    val mp = textPaint(size, true, INDIGO)
                    c.drawText(marker, MARGIN + indent - 4f - mp.measureText(marker), baseline, mp)
                }
            }
            drawFlowing(w, lay, x)
            w.y += after
        }

        fun flushPara() {
            if (para.isNotBlank()) emit(Kind.PARA, para.toString().trim())
            para.clear()
        }

        for (rawLine in lines) {
            val line = rawLine.trimEnd()
            val t = line.trim()
            when {
                t.isEmpty() -> flushPara()
                t.startsWith("### ") -> { flushPara(); emit(Kind.H3, t.removePrefix("### ").trim()) }
                t.startsWith("## ") -> { flushPara(); emit(Kind.H2, t.removePrefix("## ").trim()) }
                t.startsWith("# ") -> { flushPara(); emit(Kind.H1, t.removePrefix("# ").trim()) }
                t.matches(Regex("^[-*+•]\\s+.*")) -> { flushPara(); emit(Kind.BULLET, t.substring(1).trim(), "•") }
                t.matches(Regex("^\\d{1,3}[.)]\\s+.*")) -> {
                    flushPara()
                    val m = Regex("^(\\d{1,3}[.)])\\s+(.*)").find(t)!!
                    emit(Kind.NUMBER, m.groupValues[2], m.groupValues[1])
                }
                t.matches(Regex("^[-_*]{3,}$")) -> flushPara()
                else -> {
                    if (para.isNotEmpty()) para.append(' ')
                    para.append(t)
                }
            }
        }
        flushPara()
    }

    private data class Style(val size: Float, val bold: Boolean, val color: Int, val before: Float, val after: Float)

    /** Dessine un StaticLayout en le coupant entre les pages si besoin. */
    private fun drawFlowing(w: PdfWriter, lay: StaticLayout, x: Float) {
        var line = 0
        while (line < lay.lineCount) {
            if (w.page == null) w.newPage()
            val avail = w.bottom - w.y
            val startTop = lay.getLineTop(line)
            var end = line
            while (end < lay.lineCount && lay.getLineBottom(end) - startTop <= avail) end++
            if (end == line) {
                if (w.y <= MARGIN + 1) end = line + 1 // ligne plus haute qu'une page : on force
                else { w.newPage(); continue }
            }
            val endBottom = lay.getLineBottom(end - 1)
            val c = w.canvas
            c.save()
            c.translate(x, w.y - startTop)
            c.clipRect(0f, startTop.toFloat(), lay.width.toFloat(), endBottom.toFloat())
            lay.draw(c)
            c.restore()
            w.y += (endBottom - startTop)
            line = end
            if (line < lay.lineCount) w.newPage()
        }
    }

    private fun drawLayout(c: Canvas, lay: StaticLayout, x: Float, y: Float) {
        c.save()
        c.translate(x, y)
        lay.draw(c)
        c.restore()
    }

    private fun inlineBold(s: String): CharSequence {
        val out = SpannableStringBuilder()
        var i = 0
        var bold = false
        var start = 0
        val txt = s.replace("__", "**")
        while (i < txt.length) {
            if (txt.startsWith("**", i)) {
                if (bold) {
                    out.setSpan(StyleSpan(Typeface.BOLD), start, out.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                } else start = out.length
                bold = !bold
                i += 2
            } else {
                val ch = txt[i]
                if (ch != '`') out.append(ch)
                i++
            }
        }
        if (bold) out.setSpan(StyleSpan(Typeface.BOLD), start, out.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        return out
    }

    private fun textPaint(size: Float, bold: Boolean, color: Int) = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
        textSize = size
        this.color = color
        typeface = Typeface.create(Typeface.SANS_SERIF, if (bold) Typeface.BOLD else Typeface.NORMAL)
    }

    private fun layout(text: CharSequence, paint: TextPaint, width: Int): StaticLayout =
        StaticLayout.Builder.obtain(text, 0, text.length, paint, max(10, width))
            .setAlignment(Layout.Alignment.ALIGN_NORMAL)
            .setLineSpacing(0f, 1.18f)
            .setIncludePad(false)
            .build()

    // ---------------------------------------------------------------------------------
    // Images
    // ---------------------------------------------------------------------------------

    private fun loadScaled(ctx: Context, uri: Uri, maxPx: Int): Bitmap? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        ctx.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
        var sample = 1
        while (max(bounds.outWidth, bounds.outHeight) / (sample * 2) >= maxPx) sample *= 2
        val opts = BitmapFactory.Options().apply {
            inSampleSize = sample
            inPreferredConfig = Bitmap.Config.ARGB_8888
        }
        var bmp = ctx.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, opts) } ?: return null
        // Les pages du scanner ML Kit sont déjà redressées : pas de rotation EXIF à gérer.
        val rotation = 0f
        val longest = max(bmp.width, bmp.height)
        val scale = if (longest > maxPx) maxPx / longest.toFloat() else 1f
        if (scale < 1f || rotation != 0f) {
            val m = Matrix().apply { postScale(scale, scale); postRotate(rotation) }
            val scaled = Bitmap.createBitmap(bmp, 0, 0, bmp.width, bmp.height, m, true)
            if (scaled !== bmp) bmp.recycle()
            bmp = scaled
        }
        // Recompression JPEG 85 : image plus légère dans le PDF, fond opaque.
        val jpeg = jpegBytes(bmp, maxPx, JPEG_QUALITY)
        val re = BitmapFactory.decodeByteArray(jpeg, 0, jpeg.size,
            BitmapFactory.Options().apply { inPreferredConfig = Bitmap.Config.RGB_565 }) ?: return bmp
        bmp.recycle()
        return re
    }

    private fun jpegBytes(bmp: Bitmap, maxPx: Int, quality: Int): ByteArray {
        val longest = max(bmp.width, bmp.height)
        val src = if (longest > maxPx) {
            val s = maxPx / longest.toFloat()
            Bitmap.createScaledBitmap(bmp, (bmp.width * s).roundToInt(), (bmp.height * s).roundToInt(), true)
        } else bmp
        val bos = ByteArrayOutputStream()
        src.compress(Bitmap.CompressFormat.JPEG, quality, bos)
        if (src !== bmp) src.recycle()
        return bos.toByteArray()
    }

    // ---------------------------------------------------------------------------------
    // Enregistrement
    // ---------------------------------------------------------------------------------

    private fun sanitize(title: String): String {
        val n = Normalizer.normalize(title, Normalizer.Form.NFD).replace(Regex("\\p{M}+"), "")
        val s = n.replace(Regex("[^A-Za-z0-9 _-]+"), " ").trim().replace(Regex("\\s+"), "-")
        return s.take(50).trim('-').ifEmpty { "Scan" }
    }

    private fun save(ctx: Context, name: String, bytes: ByteArray): Saved {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val resolver = ctx.contentResolver
            val values = ContentValues().apply {
                put(MediaStore.MediaColumns.DISPLAY_NAME, name)
                put(MediaStore.MediaColumns.MIME_TYPE, "application/pdf")
                put(MediaStore.MediaColumns.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS + "/Daniel")
                put(MediaStore.MediaColumns.IS_PENDING, 1)
            }
            val uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
                ?: throw IllegalStateException("Impossible de créer le fichier dans Téléchargements.")
            try {
                val os: OutputStream = resolver.openOutputStream(uri)
                    ?: throw IllegalStateException("Impossible d'écrire le fichier.")
                os.use { it.write(bytes) }
                values.clear()
                values.put(MediaStore.MediaColumns.IS_PENDING, 0)
                resolver.update(uri, values, null, null)
            } catch (e: Exception) {
                try { resolver.delete(uri, null, null) } catch (_: Exception) {}
                throw e
            }
            return Saved(uri, name)
        } else {
            val base = ctx.getExternalFilesDir(Environment.DIRECTORY_DOCUMENTS) ?: File(ctx.filesDir, "Documents")
            val dir = File(base, "Daniel").apply { mkdirs() }
            val file = File(dir, name)
            FileOutputStream(file).use { it.write(bytes) }
            val uri = FileProvider.getUriForFile(ctx, ctx.packageName + ".files", file)
            return Saved(uri, name)
        }
    }

    // ---------------------------------------------------------------------------------
    // Interface
    // ---------------------------------------------------------------------------------

    private fun alive() = !activity.isFinishing && !activity.isDestroyed

    private fun toast(msg: String) {
        main.post { Toast.makeText(activity.applicationContext, msg, Toast.LENGTH_LONG).show() }
    }

    private fun showDone(saved: Saved) {
        if (!alive()) {
            toast("PDF enregistré dans Téléchargements/Daniel : ${saved.name}")
            return
        }
        val where = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) "Téléchargements > Daniel" else "les documents de l'application"
        AlertDialog.Builder(activity)
            .setTitle("PDF prêt")
            .setMessage("${saved.name}\n\nEnregistré dans $where.")
            .setPositiveButton("Ouvrir") { _, _ -> open(saved.uri) }
            .setNeutralButton("Partager") { _, _ -> share(saved) }
            .setNegativeButton("Fermer", null)
            .show()
    }

    private fun open(uri: Uri) {
        val i = Intent(Intent.ACTION_VIEW).setDataAndType(uri, "application/pdf")
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        try {
            activity.startActivity(i)
        } catch (e: Exception) {
            toast("Aucune application pour lire les PDF n'est installée.")
        }
    }

    private fun share(saved: Saved) {
        val i = Intent(Intent.ACTION_SEND).setType("application/pdf")
            .putExtra(Intent.EXTRA_STREAM, saved.uri)
            .putExtra(Intent.EXTRA_SUBJECT, saved.name.removeSuffix(".pdf"))
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        try {
            activity.startActivity(Intent.createChooser(i, "Partager le PDF"))
        } catch (e: Exception) {
            toast("Impossible de partager le PDF.")
        }
    }

    private fun showError(e: Throwable) {
        val detail = when (e) {
            is OutOfMemoryError -> "Trop de pages ou des images trop grandes pour la mémoire du téléphone. Essaie avec moins de pages."
            else -> e.message?.takeIf { it.isNotBlank() } ?: "erreur inconnue"
        }
        val msg = "Je n'ai pas pu créer le PDF : $detail"
        if (!alive()) { toast(msg); return }
        AlertDialog.Builder(activity)
            .setTitle("Scan impossible")
            .setMessage(msg)
            .setPositiveButton("OK", null)
            .show()
    }

    /** Petit dialogue non annulable avec une barre de progression et un texte. */
    private class ProgressUi(private val activity: Activity) {
        private var dialog: AlertDialog? = null
        private var label: TextView? = null

        fun show(msg: String) {
            if (activity.isFinishing || activity.isDestroyed) return
            val dp = { v: Float -> TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v, activity.resources.displayMetrics).roundToInt() }
            val tv = TextView(activity).apply {
                text = msg
                textSize = 16f
                setPadding(dp(16f), 0, 0, 0)
            }
            val row = LinearLayout(activity).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(dp(24f), dp(24f), dp(24f), dp(24f))
                addView(ProgressBar(activity).apply { isIndeterminate = true })
                addView(tv, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
            }
            label = tv
            dialog = AlertDialog.Builder(activity)
                .setTitle("Scanner en PDF")
                .setView(row)
                .setCancelable(false)
                .create().also { it.show() }
        }

        fun update(msg: String) { label?.text = msg }

        fun dismiss() {
            try { dialog?.dismiss() } catch (_: Exception) {}
            dialog = null
        }
    }

    companion object {
        private const val UNAVAILABLE = "Le scanner de documents n'est pas disponible sur ce téléphone."
        private const val MAX_PAGES = 20
        private const val MAX_IMAGE_PX = 1600
        private const val AI_IMAGE_PX = 1024
        private const val JPEG_QUALITY = 85
        private const val PAGE_W = 595
        private const val PAGE_H = 842
        private const val MARGIN = 42
        private const val FOOTER_H = 18
        private val INDIGO = Color.parseColor("#5B5BF7")
        private val CYAN = Color.parseColor("#22D3EE")
        private val DARK = Color.parseColor("#1F2233")
        private val GREY = Color.parseColor("#6B7085")
        private val LIGHT = Color.parseColor("#D5D8E3")
    }
}
