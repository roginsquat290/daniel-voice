package com.daniel.voice

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DeepVisionTest {

    // ------------------------------------------------------------ Gemini

    @Test
    fun geminiBodyWithSearchTool() {
        val b = CloudAi.geminiBody("sys", "question", "QUJD", json = true, search = true, fastModel = null)
        val tools = b.getJSONArray("tools")
        assertEquals(1, tools.length())
        assertTrue(tools.getJSONObject(0).has("google_search"))
        // JSON imposé incompatible avec la recherche : retiré
        assertFalse(b.has("generationConfig"))
        val parts = b.getJSONArray("contents").getJSONObject(0).getJSONArray("parts")
        assertEquals("QUJD", parts.getJSONObject(0).getJSONObject("inline_data").getString("data"))
    }

    @Test
    fun geminiBodyFallbackWithoutTool() {
        val b = CloudAi.geminiBody("sys", "q", "QUJD", json = false, search = false, fastModel = null)
        assertFalse(b.has("tools"))
        assertFalse(b.has("generationConfig"))
    }

    @Test
    fun geminiFastThinking() {
        val g3 = CloudAi.geminiBody("s", "q", null, false, false, "gemini-3.5-flash-lite")
        assertEquals("minimal", g3.getJSONObject("generationConfig").getJSONObject("thinkingConfig").getString("thinkingLevel"))
        val g2 = CloudAi.geminiBody("s", "q", null, false, false, "gemini-2.5-flash")
        assertEquals(0, g2.getJSONObject("generationConfig").getJSONObject("thinkingConfig").getInt("thinkingBudget"))
    }

    @Test
    fun geminiGroundingSources() {
        val resp = """{"candidates":[{"content":{"parts":[{"text":"pensée","thought":true},{"text":"RESUME: Une Fender Stratocaster."}]},
          "groundingMetadata":{"webSearchQueries":["fender stratocaster"],"groundingChunks":[
            {"web":{"uri":"https://vertexaisearch.cloud.google.com/a","title":"fender.com"}},
            {"web":{"uri":"https://vertexaisearch.cloud.google.com/b","title":"wikipedia.org"}},
            {"web":{"uri":"https://vertexaisearch.cloud.google.com/a","title":"fender.com"}},
            {"web":{"uri":"https://vertexaisearch.cloud.google.com/c","title":"guitare.fr"}},
            {"web":{"uri":"https://vertexaisearch.cloud.google.com/d","title":"autre.fr"}}]}}]}"""
        val g = CloudAi.parseGemini(resp, searched = true)
        assertEquals("RESUME: Une Fender Stratocaster.", g.text)
        assertEquals(listOf("fender.com", "wikipedia.org", "guitare.fr"), g.sources.map { it.title })
        assertTrue(g.searched)
    }

    // ------------------------------------------------------------ Claude

    @Test
    fun claudeBodyWithWebSearch() {
        val b = CloudAi.claudeBody("claude-opus-5-5", "sys", "q", "QUJD", search = true)
        val t = b.getJSONArray("tools").getJSONObject(0)
        assertEquals(CloudAi.CLAUDE_WEB_SEARCH, t.getString("type"))
        assertEquals("web_search", t.getString("name"))
        assertFalse(b.has("fallbacks"))
        assertEquals("low", b.getJSONObject("output_config").getString("effort"))
    }

    @Test
    fun claudeBodyWithoutTool() {
        val b = CloudAi.claudeBody("claude-opus-5-5", "sys", "q", null, search = false)
        assertFalse(b.has("tools"))
        assertEquals("default", b.getString("fallbacks"))
        assertEquals(1, b.getJSONArray("messages").getJSONObject(0).getJSONArray("content").length())
    }

    @Test
    fun claudeTextAndCitations() {
        val resp = JSONObject("""{"stop_reason":"end_turn","content":[
          {"type":"server_tool_use","id":"srvtoolu_1","name":"web_search","input":{"query":"x"}},
          {"type":"web_search_tool_result","tool_use_id":"srvtoolu_1","content":[{"type":"web_search_result","url":"https://a.fr","title":"A"}]},
          {"type":"text","text":"RESUME: Le Petit Prince, ","citations":[
             {"type":"web_search_result_location","url":"https://www.gallimard.fr/x","title":"Gallimard","cited_text":"..."}]},
          {"type":"text","text":"d'Antoine de Saint-Exupéry."}]}""")
        val r = CloudAi.parseClaude(resp)
        assertEquals("RESUME: Le Petit Prince, d'Antoine de Saint-Exupéry.", r.text)
        assertEquals(listOf(CloudAi.Source("Gallimard", "https://www.gallimard.fr/x")), r.sources)
        assertEquals("end_turn", r.stopReason)
    }

    @Test
    fun claudePauseTurnResume() {
        val body = CloudAi.claudeBody("m", "s", "q", null, search = true)
        val messages = body.getJSONArray("messages")
        val paused = JSONObject("""{"stop_reason":"pause_turn","container":{"id":"cont_1"},
          "content":[{"type":"server_tool_use","id":"srvtoolu_2","name":"web_search","input":{"query":"y"}}]}""")
        assertEquals("pause_turn", CloudAi.parseClaude(paused).stopReason)
        CloudAi.resumeAfterPause(body, messages, paused)
        assertEquals(2, messages.length())
        val last = messages.getJSONObject(1)
        assertEquals("assistant", last.getString("role"))
        assertEquals("server_tool_use", (last.get("content") as JSONArray).getJSONObject(0).getString("type"))
        assertEquals("cont_1", body.getString("container"))
    }

    // ------------------------------------------------------------ format de la réponse approfondie

    @Test
    fun parseDeepFormat() {
        val raw = """**RESUME:** C'est une bouteille d'Evian 1,5 litre.
            |Eau minérale naturelle des Alpes.
            |EXACT: OUI
            |REFERENCES:
            |- Marque : Evian
            |- Produit : Eau minérale naturelle 1,5 L
            |- Code-barres : 3068320
            |(une ligne par élément identifié)""".trimMargin()
        val d = AiVision.parseDeep(raw, "", listOf(CloudAi.Source("evian.com", "https://www.evian.com")), "gemini")
        assertEquals("C'est une bouteille d'Evian 1,5 litre. Eau minérale naturelle des Alpes.", d.speech)
        assertTrue(d.exact)
        assertEquals(3, d.details.size)
        assertEquals("Marque : Evian", d.details[0])
        val screen = d.screenText()
        assertTrue(d.verified)
        assertEquals("vérifiée", d.confidence)
        assertTrue(screen.startsWith("Référence vérifiée (source web)\nRéférences :\n- Marque : Evian"))
        // Sans source web : seulement probable
        val noSource = d.copy(sources = emptyList())
        assertFalse(noSource.verified)
        assertTrue(noSource.screenText().startsWith("Référence probable"))
        assertTrue(screen.contains("Sources :\n- evian.com"))
    }

    @Test
    fun parseDeepWithoutMarkersKeepsText() {
        val d = AiVision.parseDeep("Une tasse blanche sur une table.", "", emptyList(), "openai")
        assertEquals("Une tasse blanche sur une table.", d.speech)
        assertFalse(d.exact)
        assertTrue(d.details.isEmpty())
        assertFalse(d.addsReference)
    }

    @Test
    fun addsReferenceOnlyWhenNew() {
        val deep = AiVision.parseDeep("RESUME: Un Monstera deliciosa.\nEXACT: OUI\nREFERENCES:\n- Espèce : Monstera deliciosa", "", emptyList(), "claude")
        assertTrue(AiVision.addsReference("Je vois une plante verte en pot.", deep))
        assertFalse(AiVision.addsReference("C'est un Monstera deliciosa en pot.", deep))
        val notExact = deep.copy(exact = false)
        assertFalse(AiVision.addsReference("Une plante.", notExact))
    }

    @Test
    fun hostOfUrl() {
        assertEquals("gallimard.fr", AiVision.hostOf("https://www.gallimard.fr/livre"))
        assertEquals("", AiVision.hostOf("pas une adresse"))
        assertNull(null)
    }

    // ------------------------------------------------------------ image sensible (QA-14)

    private fun withCtx(block: (com.daniel.voice.testutil.FakeContext, Prefs) -> Unit) {
        com.daniel.voice.testutil.JvmHacks.setStatic(android.os.Build::class.java, "SUPPORTED_ABIS", arrayOf("arm64-v8a"))
        try {
            val ctx = com.daniel.voice.testutil.FakeContext()
            val prefs = Prefs(ctx)
            prefs.aiEnabled = true
            prefs.apiKey = "AIzaTEST"
            block(ctx, prefs)
        } finally {
            com.daniel.voice.testutil.JvmHacks.setStatic(android.os.Build::class.java, "SUPPORTED_ABIS", null)
        }
    }

    @Test
    fun sensitiveOcrTextKeepsImageOffline() = withCtx { ctx, _ ->
        // Texte ordinaire : Gemini avec recherche web
        val normal = AiVision.deepPlan(ctx, "Evian eau minérale naturelle 1,5 L")
        assertFalse(normal.sensitive)
        assertEquals("gemini", normal.engines.first().id)
        assertEquals("Analyse en ligne avec Gemini et recherche web", AiVision.routeLabel(normal))
        // RIB lu sur l'image : aucun moteur en ligne, et sans IA locale qui voit, rien ne part
        val rib = AiVision.deepPlan(ctx, "RELEVE D'IDENTITE BANCAIRE FR76 3000 6000 0112 3456 7890 189")
        assertTrue(rib.sensitive)
        assertTrue(rib.engines.none { !it.local })
        assertTrue(rib.engines.isEmpty())
        assertEquals(AiVision.SENSITIVE_IMAGE_MESSAGE, rib.blockedMessage)
        // Pas de texte lu (OCR en échec) : comportement habituel
        assertFalse(AiVision.deepPlan(ctx, "").sensitive)
    }

    @Test
    fun sensitiveImageGoesToLocalVisionOnly() = withCtx { ctx, prefs ->
        val m = LocalAi.CATALOG.first { it.vision }
        prefs.localModelId = m.id
        com.daniel.voice.testutil.JvmHacks.sparseFile(LocalAi.file(ctx, m), 2_000_000)
        val plan = AiVision.deepPlan(ctx, "4111 1111 1111 1111")
        assertTrue(plan.sensitive)
        assertEquals(listOf("local"), plan.engines.map { it.id })
        assertEquals(null, plan.blockedMessage)
        assertTrue(AiVision.routeLabel(plan).startsWith("Analyse sur le téléphone"))
    }
}
