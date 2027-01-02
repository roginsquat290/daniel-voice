package com.pasapasdev.guidage

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * La documentation (README.md et docs/) suit l'application : version, liens, images, boutons cités, fonctions retirées.
 * Les exemples sont essayés par DocsPhrasesTest.
 */
class DocsTest {

    private val root: File = generateSequence(File("").absoluteFile) { it.parentFile }.first { File(it, "CHANGELOG.md").exists() }

    /** Les pages que lit la personne qui utilise Guidâge : le gras y désigne toujours un bouton ou une page de l'appli. */
    private val guide = listOf("INSTALLATION", "UTILISATION", "EXEMPLES", "DEPANNAGE").map { "docs/$it.md" }
    private val pages = listOf("README.md", "README.en.md", "CHANGELOG.md", "docs/CONFIDENTIALITE.md", "docs/DEVELOPPEMENT.md", "docs/RELEASING.md", "docs/VOIX.md", "docs/SITES.md", "relais/README.md") + guide

    private fun read(path: String) = File(root, path).readText().replace('\u00A0', ' ')
    /** Sans les blocs de code, où rien n'est un lien ni un titre. */
    private fun prose(path: String) = read(path).replace(Regex("(?s)```.*?```"), "")

    private val version = Regex("versionName = \"([^\"]+)\"").find(File(root, "app/build.gradle.kts").readText())!!.groupValues[1]

    @Test
    fun everyPageIsListed() {
        val known = pages + listOf("docs/QA.md", "docs/RETOURS-UTILISATEURS.md")
        val there = File(root, "docs").listFiles { f -> f.extension == "md" }!!.map { "docs/${it.name}" }
        assertEquals("page inconnue de ce test", emptyList<String>(), there - known.toSet())
        val home = read("README.md")
        assertEquals("page absente de README.md", emptyList<String>(), guide.filter { it !in home })
    }

    @Test
    fun theVersionIsTheRightOne() {
        for (page in listOf("README.md", "README.en.md")) assertTrue("$page : version $version attendue", read(page).contains("Version $version "))
        assertEquals("première version de CHANGELOG.md", version, Regex("(?m)^## \\[?([0-9.]+)").find(read("CHANGELOG.md"))!!.groupValues[1])
    }

    /** Chaque site que Guidâge montre a sa source officielle dans docs/SITES.md, et cette page n'en cite pas d'autre. */
    @Test
    fun everySiteHasItsSource() {
        val rows = read("docs/SITES.md").lines().filter { it.startsWith("| `") }.associate { l -> l.split('`')[1] to Regex("]\\((https://[^)]+)\\)").findAll(l).map { it.groupValues[1] }.toList() }
        assertEquals(WebSites.all.map { it.address }, rows.keys.toList())
        // Deux administrations nationales publient sous le nom de leur État, sans fin qui lui soit réservée partout
        val states = setOf("bosa.belgium.be", "ctie.public.lu")
        assertEquals("sources", emptyList<String>(), rows.filter { (_, from) -> from.isEmpty() || from.any { s -> WebSearch.host(s)?.let { it in states || WebSites.verified(it) } != true } }.keys.toList())
        assertEquals("nombre annoncé", 2, Regex("\\b${WebSites.all.size} (?:sites|of)").findAll(read("docs/SITES.md")).count())
    }

    // ---------------------------------------------------------------- liens et images

    /** L'ancre que GitHub donne à un titre. */
    private fun anchor(title: String) = title.replace(Regex("\\[([^]]*)]\\([^)]*\\)"), "$1").replace(Regex("[*`]"), "").trim().lowercase()
        .replace(Regex("[^\\p{L}\\p{N} _-]"), "").replace(' ', '-')

    private fun anchors(path: String): Set<String> {
        val seen = mutableMapOf<String, Int>()
        return Regex("(?m)^#{1,6} +(.+)$").findAll(prose(path)).map { m ->
            val a = anchor(m.groupValues[1])
            val n = seen.merge(a, 1, Int::plus)!!
            if (n == 1) a else "$a-${n - 1}"
        }.toSet()
    }

    @Test
    fun everyLinkLeadsSomewhere() {
        val broken = mutableListOf<String>()
        for (page in pages + "docs/QA.md" + "docs/RETOURS-UTILISATEURS.md") {
            val text = prose(page)
            val targets = Regex("]\\(([^)\\s]+)\\)").findAll(text).map { it.groupValues[1] } + Regex("(?:href|src|srcset)=\"([^\"]+)\"").findAll(text).map { it.groupValues[1] }
            for (t in targets) {
                val here = "https://github.com/roginsquat290/guidage/blob/main/"
                if (t.startsWith("http") && !t.startsWith(here)) continue
                val path = t.removePrefix(here).substringBefore('#')
                val file = when {
                    path.isEmpty() -> File(root, page)
                    t.startsWith(here) -> File(root, path)
                    else -> File(File(root, page).parentFile, path)
                }.canonicalFile
                val hash = t.substringAfter('#', "")
                when {
                    !file.exists() -> broken.add("$page : $t")
                    hash.isNotEmpty() && hash !in anchors(file.relativeTo(root).path) -> broken.add("$page : pas de titre pour $t")
                }
            }
        }
        assertEquals(emptyList<String>(), broken)
    }

    @Test
    fun everyImageIsUsedLightAndDescribed() {
        val faults = mutableListOf<String>()
        val used = mutableSetOf<File>()
        for (page in pages) Regex("<img\\b[^>]*>").findAll(read(page)).forEach { m ->
            fun attribute(name: String) = Regex("\\b$name=\"([^\"]*)\"").find(m.value)?.groupValues?.get(1).orEmpty()
            val src = attribute("src")
            if (attribute("alt").length < 10) faults.add("$page : $src n'est pas décrite")
            if (!src.startsWith("http")) used.add(File(File(root, page).parentFile, src).canonicalFile)
        }
        File(root, "docs/images").walk().filter { it.extension in listOf("png", "jpg", "svg", "gif") }.forEach {
            if (it.canonicalFile !in used) faults.add("${it.name} ne sert plus")
            if (it.length() > 300_000) faults.add("${it.name} pèse ${it.length() / 1000} Ko")
        }
        assertEquals(emptyList<String>(), faults)
    }

    // ---------------------------------------------------------------- ce qui est écrit

    private val sources = listOf("main", "complet").flatMap { File(root, "app/src/$it/java").walk().filter { f -> f.extension == "kt" }.toList() }.joinToString("\n") { it.readText() }

    /** « **Paramètres** > **Mémoire** » : ces mots sont bien écrits dans l'appli. */
    @Test
    fun everyQuotedButtonExists() {
        val missing = guide.flatMap { page ->
            Regex("\\*\\*([^*]+)\\*\\*").findAll(prose(page)).map { it.groupValues[1] }.filter { !it.startsWith("[") && !sources.contains(it.replace(Features.ANSWERS, "{0}")) && !sources.contains(it) }.map { "$page : $it" }
        }
        assertEquals(emptyList<String>(), missing)
    }

    /** La page web du lien d'un proche parle comme l'application : mêmes réglages, mêmes adresses, mêmes boutons. */
    @Test
    fun theHelpPageMatchesTheApp() {
        val js = read("docs/aide/aide.js")
        val keys = HelpLink("Claire", "en", letters = true, voice = true, remote = true, ai = true, key = "A".repeat(30), ask = "envoyer une photo").query().split('&').map { it.substringBefore('=') }
        assertEquals("réglages écrits dans le lien", keys, Regex("\\[\"([a-z]+)\", l\\.").findAll(js).map { it.groupValues[1] }.toList())
        assertTrue("l'application à ouvrir", js.contains("const APP = \"${BuildConfig.APPLICATION_ID}\"") && js.contains("\"intent://aide?\"") && js.contains("#Intent;scheme=guidage;package=\" + APP"))
        val manifest = read("app/src/main/AndroidManifest.xml")
        assertTrue("le lien que l'application reçoit", manifest.contains("android:host=\"aide\"") && manifest.contains("android:scheme=\"guidage\""))
        if (IncludedAi.available) assertTrue("la page propose l'IA incluse", js.contains("const AI = true;"))
        val apk = Regex("const APK = \"([^\"]+)\"").find(js)!!.groupValues[1]
        for (page in listOf("README.md", "README.en.md", "docs/INSTALLATION.md", "docs/aide/index.html", "docs/aide/en/index.html")) assertTrue("$page : $apk", read(page).contains(apk))
        assertTrue("la page est à l'adresse connue de l'application", HelpLink.PAGE.endsWith("/guidage/aide/") && File(root, "docs/aide/index.html").exists())
        for (page in Lang.ALL.map { HelpLink.page(it).substringAfter("/guidage/") }) {
            val files = Regex("(?:src|href)=\"([\\w./]+)\"").findAll(read("docs/${page}index.html")).map { it.groupValues[1] }.toList()
            assertTrue("$page : $files", files.size >= 4); assertEquals("fichier manquant", emptyList<String>(), files.filter { !File(root, "docs/$page$it").exists() })
        }
        for (text in listOf("Un proche peut me montrer un geste", "Installe-le une fois. Il leur montre mille fois.", "Envoyer le lien", "Préparer le message", "Je pourrai lui montrer des gestes à distance", "Celle de son téléphone")) {
            assertTrue(text, js.contains(text) && sources.contains(text))
            val english = Lang.ENGLISH.say(text); assertTrue(english, english != text && js.contains(english))
        }
    }

    /** Une fonction retirée ne revient pas dans les explications (les notes de version, elles, gardent leur histoire). */
    @Test
    fun removedFunctionsStayOut() {
        val removed = Regex("assistant vocal|mot d.activation|traduction|visionneuse|antivirus|corbeille|\\bmissions?\\b(?! *\\))|scanner un document", RegexOption.IGNORE_CASE)
        val found = (pages - "CHANGELOG.md").flatMap { page -> read(page).lines().filter { removed.containsMatchIn(it) }.map { "$page : $it" } }
        assertEquals(emptyList<String>(), found)
    }

    @Test
    fun noEmojiAndNoFormalYou() {
        val emoji = Regex("[\\x{1F000}-\\x{1FAFF}\\x{2600}-\\x{27BF}\\x{25A0}-\\x{25FF}\\x{2B00}-\\x{2BFF}\\x{FE0F}]")
        val vous = Regex("(?<!-)\\b(vous|votre|vos)\\b", RegexOption.IGNORE_CASE)
        val name = Regex("(?<![\\w./_@-])(?:guidâge|Guidage)(?![\\w/_-]|\\.\\w)")
        val faults = pages.flatMap { page ->
            prose(page).lines().filter { l -> emoji.containsMatchIn(l) || vous.containsMatchIn(l) || name.containsMatchIn(l.replace(Regex("`[^`]*`|\\([^)]*\\)|\"[^\"]*\""), "")) }.map { "$page : $it" }
        }
        assertEquals(emptyList<String>(), faults)
    }

    /** Chaque classe citée dans la page des développeurs existe. */
    @Test
    fun theDeveloperPageNamesRealClasses() {
        val code = File(root, "app/src").walk().filter { it.extension == "kt" }.joinToString("\n") { it.readText() }
        val missing = Regex("`([A-Z][A-Za-z]+[a-z][A-Za-z]*)`").findAll(prose("docs/DEVELOPPEMENT.md")).map { it.groupValues[1] }.distinct()
            .filter { !Regex("(class|object|interface) $it\\b").containsMatchIn(code) }.toList()
        assertEquals(emptyList<String>(), missing)
    }
}
