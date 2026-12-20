package com.daniel.voice

import android.content.Context
import android.util.Base64
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.Executors

/**
 * Mode IA : envoie à Gemini (clé gratuite Google AI Studio) la demande + le contenu de l'écran,
 * reçoit des actions (appuyer, écrire, défiler…), les exécute, et recommence jusqu'à ce que la tâche soit finie.
 */
class AiAgent(private val context: Context, private val prefs: Prefs) {

    interface Callback {
        fun onProgress(text: String)
        fun onSay(text: String)
        fun onDone(summary: String)
    }

    private val executor = Executors.newSingleThreadExecutor()
    private val phone = PhoneActions(context)
    private val launcher = AppLauncher(context)

    @Volatile
    var running = false
        private set

    @Volatile
    private var cancelled = false

    fun cancel() {
        cancelled = true
    }

    fun run(goal: String, cb: Callback) {
        if (running) {
            cb.onSay("Je suis déjà occupé. Dis « stop » pour annuler.")
            return
        }
        running = true
        cancelled = false
        executor.execute {
            try {
                loop(goal, cb)
            } catch (e: Throwable) {
                cb.onDone("Le mode IA a rencontré une erreur : ${e.message ?: e.javaClass.simpleName}")
            } finally {
                running = false
            }
        }
    }

    private fun loop(goal: String, cb: Callback) {
        val provider = prefs.aiProvider(LocalAi.installed(context) != null) ?: run {
            cb.onDone("Aucune IA n'est configurée."); return
        }
        val local = provider == "local"
        val localVision = LocalAi.installed(context)?.vision == true
        val maxSteps = if (local) MAX_STEPS_LOCAL else MAX_STEPS
        val contents = JSONArray()            // historique complet (Gemini)
        val history = mutableListOf<String>() // historique résumé (IA locale, petite mémoire)
        var lastResults = "Aucune action encore."
        for (step in 1..maxSteps) {
            if (cancelled) {
                cb.onDone("Tâche annulée."); return
            }
            val acc = ControlService.instance ?: run {
                cb.onDone("Le service d'accessibilité est désactivé."); return
            }
            val screen = acc.describeForAi()
            val wantImage = prefs.aiUseScreenshots && (!local || localVision)
            val jpeg = if (wantImage) acc.captureJpeg() else null

            cb.onProgress(if (local) "🤖 Réflexion (IA locale)… étape $step" else "🤖 Réflexion… étape $step")
            val reply: String
            if (local) {
                val prompt = buildString {
                    append("Demande de l'utilisateur : « ").append(goal).append(" »\n")
                    if (history.isNotEmpty()) {
                        append("Étapes déjà faites :\n")
                        history.takeLast(5).forEach { append("- ").append(it).append('\n') }
                    }
                    append("Résultat des dernières actions : ").append(lastResults).append("\n\n")
                    append(screen.take(LOCAL_SCREEN_CHARS))
                    append("\n\nRéponds uniquement avec le JSON.")
                }
                reply = LocalAi.generate(context, LOCAL_SYSTEM_PROMPT, prompt, jpeg)
            } else {
                // On retire l'image des tours précédents pour économiser le quota.
                stripOldImages(contents)
                val parts = JSONArray()
                val header = if (step == 1) "Demande de l'utilisateur : « $goal »\n\n" else ""
                parts.put(
                    JSONObject().put(
                        "text",
                        header + "Étape $step/$maxSteps.\nRésultat des actions précédentes : $lastResults\n\n$screen"
                    )
                )
                if (jpeg != null) {
                    parts.put(
                        JSONObject().put(
                            "inline_data", JSONObject()
                                .put("mime_type", "image/jpeg")
                                .put("data", Base64.encodeToString(jpeg, Base64.NO_WRAP))
                        )
                    )
                }
                contents.put(JSONObject().put("role", "user").put("parts", parts))
                reply = callGemini(contents)
                contents.put(JSONObject().put("role", "model").put("parts", JSONArray().put(JSONObject().put("text", reply))))
            }
            if (cancelled) {
                cb.onDone("Tâche annulée."); return
            }

            val obj = parseJson(reply)
            if (obj == null) {
                lastResults = "Ta réponse n'était pas un JSON valide. Réponds uniquement avec le JSON demandé."
                continue
            }

            obj.optString("say").takeIf { it.isNotBlank() }?.let { cb.onSay(it) }
            val thought = obj.optString("thought")
            if (thought.isNotBlank()) cb.onProgress("🤖 $thought")

            val actions = obj.optJSONArray("actions") ?: JSONArray()
            val results = mutableListOf<String>()
            for (i in 0 until actions.length()) {
                if (cancelled) break
                val a = actions.optJSONObject(i) ?: continue
                val r = try {
                    execute(acc, a)
                } catch (e: Exception) {
                    "erreur: ${e.message}"
                }
                results.add("${a.optString("type")} → ${r.take(300)}")
                Thread.sleep(ACTION_DELAY_MS)
            }
            lastResults = if (results.isEmpty()) "Aucune action." else results.joinToString("; ")
            history.add("étape $step : ${thought.take(120)} → $lastResults".take(400))

            if (obj.optBoolean("done", false)) {
                cb.onDone(obj.optString("summary").ifBlank { "C'est fait." })
                return
            }
            Thread.sleep(SETTLE_DELAY_MS)
        }
        cb.onDone("J'ai atteint la limite de $maxSteps étapes sans terminer.")
    }

    private fun stripOldImages(contents: JSONArray) {
        for (i in 0 until contents.length()) {
            val c = contents.getJSONObject(i)
            val parts = c.optJSONArray("parts") ?: continue
            val keep = JSONArray()
            for (j in 0 until parts.length()) {
                val p = parts.getJSONObject(j)
                if (!p.has("inline_data")) keep.put(p)
            }
            c.put("parts", keep)
        }
    }

    private fun parseJson(text: String): JSONObject? {
        val t = text.trim().removePrefix("```json").removePrefix("```").removeSuffix("```").trim()
        return try {
            JSONObject(t)
        } catch (_: Exception) {
            val s = t.indexOf('{')
            val e = t.lastIndexOf('}')
            if (s >= 0 && e > s) try {
                JSONObject(t.substring(s, e + 1))
            } catch (_: Exception) {
                null
            } else null
        }
    }

    private fun dir(s: String): ControlService.Dir = when (s.lowercase()) {
        "up", "haut" -> ControlService.Dir.UP
        "left", "gauche" -> ControlService.Dir.LEFT
        "right", "droite" -> ControlService.Dir.RIGHT
        else -> ControlService.Dir.DOWN
    }

    private fun execute(acc: ControlService, a: JSONObject): String {
        fun b(ok: Boolean) = if (ok) "ok" else "échec"
        return when (a.optString("type")) {
            "tap" -> b(acc.clickById(a.optInt("id")))
            "long_press" -> b(acc.clickById(a.optInt("id"), long = true))
            "tap_xy" -> b(acc.tapAt(a.optDouble("x").toFloat(), a.optDouble("y").toFloat()))
            "type" -> {
                val text = a.optString("text")
                if (a.has("id")) b(acc.setTextById(a.optInt("id"), text)) else b(acc.typeText(text, false))
            }
            "clear" -> b(acc.clearText())
            "enter" -> b(acc.pressEnter())
            "scroll" -> {
                val target = if (a.has("id")) acc.lastElements.firstOrNull { it.id == a.optInt("id") } else null
                b(acc.scroll(dir(a.optString("direction", "down")), target))
            }
            "swipe" -> b(acc.swipeDir(dir(a.optString("direction", "left"))))
            "back" -> b(acc.back())
            "home" -> b(acc.home())
            "recents" -> b(acc.recents())
            "notifications" -> b(acc.notifications())
            "quick_settings" -> b(acc.quickSettings())
            "open_app" -> {
                val app = launcher.find(a.optString("name"))
                if (app == null) "application introuvable" else b(launcher.launch(app) || phone.start(
                    context.packageManager.getLaunchIntentForPackage(app.pkg) ?: return "échec"
                ))
            }
            "list_apps" -> launcher.apps().joinToString(", ") { it.label }.take(3000)
            "open_url" -> b(phone.openUrl(a.optString("url")))
            "web_search" -> b(phone.webSearch(a.optString("query")))
            "call" -> {
                val who = a.optString("contact")
                val num = phone.asPhoneNumber(who) ?: phone.findContact(who)?.number
                if (num == null) "contact introuvable" else b(phone.call(num))
            }
            "sms" -> {
                val who = a.optString("contact")
                val num = phone.asPhoneNumber(who) ?: phone.findContact(who)?.number
                if (num == null) "contact introuvable" else b(phone.sendSms(num, a.optString("text")))
            }
            "set_alarm" -> b(phone.setAlarm(a.optInt("hour"), a.optInt("minute")))
            "set_timer" -> b(phone.setTimer(a.optInt("seconds")))
            "navigate" -> b(phone.navigate(a.optString("place")))
            "wait" -> {
                Thread.sleep(a.optLong("ms", 1000).coerceIn(100, 8000)); "ok"
            }
            "read_screen" -> acc.readScreenText().take(2000)
            else -> "action inconnue"
        }
    }

    private fun callGemini(contents: JSONArray): String {
        val model = prefs.aiModel
        val url = URL("https://generativelanguage.googleapis.com/v1beta/models/$model:generateContent")
        val body = JSONObject()
            .put("systemInstruction", JSONObject().put("parts", JSONArray().put(JSONObject().put("text", SYSTEM_PROMPT))))
            .put("contents", contents)
            .put("generationConfig", JSONObject().put("responseMimeType", "application/json"))
        val conn = url.openConnection() as HttpURLConnection
        try {
            conn.requestMethod = "POST"
            conn.connectTimeout = 20_000
            conn.readTimeout = 90_000
            conn.doOutput = true
            conn.setRequestProperty("Content-Type", "application/json; charset=utf-8")
            conn.setRequestProperty("x-goog-api-key", prefs.apiKey)
            conn.outputStream.use { it.write(body.toString().toByteArray(Charsets.UTF_8)) }
            val code = conn.responseCode
            val stream = if (code in 200..299) conn.inputStream else conn.errorStream
            val text = stream?.bufferedReader()?.use { it.readText() } ?: ""
            if (code !in 200..299) {
                val msg = try {
                    JSONObject(text).getJSONObject("error").optString("message")
                } catch (_: Exception) {
                    text.take(200)
                }
                throw RuntimeException(
                    when (code) {
                        400, 403 -> "clé ou modèle refusé ($msg)"
                        404 -> "modèle « $model » introuvable, change-le dans les réglages"
                        429 -> "quota gratuit atteint pour le moment, réessaie plus tard"
                        else -> "erreur $code : $msg"
                    }
                )
            }
            val json = JSONObject(text)
            val cand = json.optJSONArray("candidates")?.optJSONObject(0)
                ?: throw RuntimeException("réponse vide de Gemini")
            val parts = cand.optJSONObject("content")?.optJSONArray("parts") ?: JSONArray()
            val sb = StringBuilder()
            for (i in 0 until parts.length()) {
                val p = parts.getJSONObject(i)
                if (p.optBoolean("thought", false)) continue
                sb.append(p.optString("text"))
            }
            return sb.toString()
        } finally {
            conn.disconnect()
        }
    }

    companion object {
        const val MAX_STEPS = 25
        const val MAX_STEPS_LOCAL = 15
        const val LOCAL_SCREEN_CHARS = 3500
        const val ACTION_DELAY_MS = 600L
        const val SETTLE_DELAY_MS = 900L

        val SYSTEM_PROMPT = """
Tu es Daniel, un assistant qui contrôle un smartphone Android à la place de son utilisateur, qui te parle en français.
À chaque étape tu reçois : la demande, le résultat de tes actions précédentes, la liste numérotée des éléments visibles
à l'écran (id, type, libellé, propriétés, zone en pixels) et parfois une capture d'écran.

Réponds UNIQUEMENT avec un objet JSON de cette forme :
{"thought": "courte explication de ce que tu fais", "actions": [ ... ], "say": "", "done": false, "summary": ""}

Actions possibles (en général 1 à 3 par étape, puis observe le nouvel écran) :
- {"type":"tap","id":N}                  appuyer sur l'élément N
- {"type":"long_press","id":N}           appui long
- {"type":"tap_xy","x":X,"y":Y}          appuyer à des coordonnées (pixels de l'écran) si l'élément n'a pas d'id
- {"type":"type","id":N,"text":"..."}    écrire dans le champ N (remplace son contenu) ; sans id = champ actif
- {"type":"clear"}                       vider le champ actif
- {"type":"enter"}                       valider / envoyer depuis le clavier
- {"type":"scroll","direction":"down|up|left|right","id":N?}   faire défiler (down = voir la suite)
- {"type":"swipe","direction":"left|right|up|down"}           glisser le doigt sur l'écran
- {"type":"back"} {"type":"home"} {"type":"recents"} {"type":"notifications"} {"type":"quick_settings"}
- {"type":"open_app","name":"WhatsApp"}  ouvrir une application par son nom
- {"type":"list_apps"}                   obtenir la liste des applications installées
- {"type":"open_url","url":"..."} {"type":"web_search","query":"..."} {"type":"navigate","place":"..."}
- {"type":"call","contact":"nom ou numéro"} {"type":"sms","contact":"...","text":"..."}
- {"type":"set_alarm","hour":7,"minute":30} {"type":"set_timer","seconds":300}
- {"type":"wait","ms":1500}              attendre un chargement
- {"type":"read_screen"}                 récupérer tout le texte de l'écran

Règles :
- Utilise les id de l'étape en cours uniquement : ils changent à chaque écran.
- Quand la tâche est terminée, mets "done": true et un "summary" court qui sera lu à voix haute
  (ex : la réponse à une question, ou « Message envoyé à Paul »).
- Si la demande est une simple question (météo, calcul, culture générale), réponds dans "summary" avec done=true,
  en cherchant sur le téléphone seulement si nécessaire.
- Utilise "say" seulement pour prévenir l'utilisateur d'une attente ou poser une question indispensable.
- Avant une action irréversible et coûteuse (paiement, achat, suppression définitive, publication publique),
  arrête-toi : done=true et demande confirmation dans "summary".
- Si tu es bloqué (écran de verrouillage avec code, mot de passe demandé), arrête-toi et explique pourquoi.
- Sois rapide : évite les étapes inutiles, enchaîne plusieurs actions sûres dans la même étape.
""".trimIndent()

        /** Version courte pour l'IA locale (petite mémoire). */
        val LOCAL_SYSTEM_PROMPT = """
Tu contrôles un téléphone Android pour l'utilisateur. Tu reçois sa demande et la liste numérotée des éléments de l'écran.
Réponds UNIQUEMENT en JSON : {"thought":"...","actions":[...],"done":false,"summary":""}
Actions : {"type":"tap","id":N} {"type":"type","id":N,"text":"..."} {"type":"enter"}
{"type":"scroll","direction":"down"} (ou up) {"type":"back"} {"type":"home"}
{"type":"open_app","name":"..."} {"type":"web_search","query":"..."} {"type":"call","contact":"..."}
{"type":"sms","contact":"...","text":"..."} {"type":"set_alarm","hour":7,"minute":0} {"type":"wait","ms":1500}
Fais 1 ou 2 actions puis regarde le nouvel écran. Quand c'est fini : "done":true et "summary" = phrase courte lue à voix haute.
Pour une simple question, réponds directement dans "summary" avec "done":true.
""".trimIndent()
    }
}
