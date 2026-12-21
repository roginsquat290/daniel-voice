package com.daniel.voice

import android.os.Build
import android.os.SystemClock
import android.view.accessibility.AccessibilityNodeInfo

/**
 * Cherche dans une appli comme le ferait un doigt : trouver « Rechercher » (ou la loupe), toucher, écrire, valider.
 * Règle fixe, sans IA, pour les applis qui n'offrent aucun lien de recherche connu. La marche à suivre est pure (essayée sur un faux
 * écran dans les tests) ; [PhoneScreen] la branche sur le service d'accessibilité.
 *
 * Prudence : Daniel n'écrit que dans un champ de recherche (jamais dans un message, un commentaire ou un mot de passe)
 * et ne touche jamais « Envoyer » ni « Publier ». Tout est borné dans le temps et peut être annulé.
 */
object MagnifierSearch {

    /** Ce que la règle regarde d'un élément de l'écran. */
    data class Item(
        val label: String,
        val viewId: String = "",
        val editable: Boolean = false,
        val clickable: Boolean = false,
        val password: Boolean = false,
        /** L'élément réel, pour agir dessus. */
        val source: Any? = null
    )

    interface Screen {
        /** Éléments visibles de l'appli, dans l'ordre de lecture (vide si elle n'est pas affichée). */
        fun items(): List<Item>
        fun tap(i: Item): Boolean
        fun type(i: Item, text: String): Boolean
        /** Touche « Rechercher » du clavier ; false si ce n'est pas possible. */
        fun submit(i: Item): Boolean
        /** Attend que l'écran ne bouge plus, au plus [maxMs]. */
        fun settle(maxMs: Long)
        fun now(): Long
    }

    enum class Result {
        DONE,
        /** L'appli est là, mais aucune loupe n'a été trouvée. */
        NOT_FOUND,
        /** L'utilisateur est parti dans une autre appli. */
        LEFT,
        CANCELLED
    }

    private const val APP_WAIT_MS = 6_000L
    /** Temps laissé à un écran pour montrer sa loupe avant de renoncer (une grosse appli met plusieurs secondes à démarrer). */
    private const val PATIENCE_MS = 5_000L

    /**
     * [submit] : touche « Rechercher » du clavier après avoir écrit. Inutile dans une messagerie, dont les résultats s'affichent
     * pendant la frappe, et où la phrase pourrait partir vers son assistant (« Demander à Meta AI ou rechercher »).
     */
    fun run(screen: Screen, query: String, submit: Boolean = true, maxMs: Long = 20_000, cancelled: () -> Boolean = { false }): Result {
        val start = screen.now()
        while (screen.items().isEmpty()) {
            if (cancelled()) return Result.CANCELLED
            if (screen.now() - start > APP_WAIT_MS) return Result.NOT_FOUND
            screen.settle(400)
        }
        screen.settle(1_200)
        val touched = HashSet<String>()
        var opened = false
        var ups = 0
        var progressAt = screen.now()
        while (screen.now() - start < maxMs) {
            if (cancelled()) return Result.CANCELLED
            val items = screen.items()
            val late = screen.now() - progressAt > PATIENCE_MS
            if (items.isEmpty()) {
                if (late) return Result.LEFT
                screen.settle(400); continue
            }
            val f = field(items, opened)
            if (f != null && screen.type(f, query)) {
                if (!submit) return Result.DONE
                screen.settle(900)
                if (cancelled()) return Result.CANCELLED
                if (!screen.submit(f)) validate(screen.items(), query)?.let { screen.tap(it) }
                return Result.DONE
            }
            val t = trigger(items, touched)
            if (t != null) {
                touched += keyOf(t)
                if (screen.tap(t)) { opened = true; progressAt = screen.now(); screen.settle(1_800) }
                continue
            }
            if (!late) { screen.settle(400); continue }
            // Page intérieure (une conversation, une annonce) : la flèche « Retour » de l'appli mène à l'écran qui a la loupe
            val up = if (ups < 2 && !opened) up(items) else null
            if (up == null || !screen.tap(up)) return Result.NOT_FOUND
            ups++; progressAt = screen.now()
            screen.settle(1_200)
        }
        return Result.NOT_FOUND
    }

    private fun keyOf(i: Item) = i.label + "|" + i.viewId

    private val SEARCH_WORD = Regex("\\b(?:rechercher?|recherchez|chercher|cherchez|search|trouver|trouvez)\\b")
    private val SEARCH_ID = Regex("search|query|recherche")
    /** Champs où l'on écrit à quelqu'un, ou des informations personnelles : jamais touchés. */
    private val WRITING = Regex(
        "\\b(?:messages?|commentaires?|commenter|comment|reponse|repondre|reply|publier|publication|statut|legende|description|titre|prix|" +
            "e ?mail|mot de passe|password|telephone|code|identifiant|nom d utilisateur|a quoi pense\\w*|quoi de neuf|exprime\\w*|ecri\\w*)\\b"
    )
    private val WRITING_ID = Regex("message|comment|reply|compose|caption|post|entry|password|email|login|user")

    /** Le champ où écrire la recherche. [opened] : la loupe vient d'être touchée, un champ seul à l'écran est donc le bon. */
    fun field(items: List<Item>, opened: Boolean): Item? {
        val fields = items.filter { it.editable && !it.password }
        return fields.firstOrNull { SEARCH_WORD.containsMatchIn(words(it.label)) || SEARCH_ID.containsMatchIn(it.viewId.lowercase()) }
            ?: if (!opened) null
            else fields.filter { !WRITING.containsMatchIn(words(it.label)) && !WRITING_ID.containsMatchIn(it.viewId.lowercase()) }.singleOrNull()
    }

    /** « Recherche vocale », « historique des recherches », « effacer » : pas la loupe. */
    private val NOT_TRIGGER = Regex(
        "\\b(?:vocale?|voix|voice|micro|microphone|photo|image|visuelle|camera|lens|code barres?|scanner|scan|effacer|supprimer|vider|historique|recente?s?|recentes|" +
            "enregistree?s?|sauvegardee?s?|clear|filtres?|filtrer|annuler|resultats?)\\b"
    )

    /** Le bouton « Rechercher » ou la loupe à toucher, sauf ceux déjà essayés. */
    fun trigger(items: List<Item>, touched: Set<String> = emptySet()): Item? =
        items.filter { keyOf(it) !in touched && !it.password }
            .map { it to triggerScore(it) }
            .filter { it.second > 0 }
            .maxByOrNull { it.second }?.first

    private fun triggerScore(i: Item): Int {
        val l = words(i.label)
        val id = i.viewId.lowercase()
        if (NOT_TRIGGER.containsMatchIn(l)) return 0
        val s = when {
            l in setOf("rechercher", "recherche", "chercher", "search", "loupe", "lancer une recherche", "ouvrir la recherche", "faire une recherche") -> 100
            Regex("^(?:rechercher|recherchez|recherche|chercher|cherchez|search) ").containsMatchIn(l) && l.count { it == ' ' } <= 7 -> 90
            // Le texte d'une annonce peut contenir « recherche » : on n'accepte ici que des libellés courts
            SEARCH_WORD.containsMatchIn(l) && l.count { it == ' ' } <= 7 -> 70
            SEARCH_ID.containsMatchIn(id) && i.clickable -> 60
            l in setOf("explorer", "decouvrir", "explore", "discover") && i.clickable -> 30
            else -> return 0
        }
        return s + (if (i.clickable) 3 else 0)
    }

    /** Sans touche « Rechercher » au clavier : la suggestion identique, sinon le bouton « Rechercher ». */
    fun validate(items: List<Item>, query: String): Item? {
        val q = words(query)
        return items.firstOrNull { !it.editable && words(it.label) == q }
            ?: items.firstOrNull { !it.editable && it.clickable && words(it.label) in setOf("rechercher", "recherche", "search", "lancer la recherche") }
    }

    private val UP = setOf("retour", "revenir", "revenir en arriere", "navigate up", "back", "go back", "remonter")

    fun up(items: List<Item>): Item? = items.firstOrNull { it.clickable && words(it.label) in UP }

    private fun words(s: String) = AppCatalog.words(s)

    /** L'écran du téléphone, vu et touché par le service d'accessibilité. À utiliser hors du fil principal. */
    class PhoneScreen(private val control: ControlService, private val pkg: String) : Screen {
        private fun el(i: Item) = i.source as ControlService.UiElement

        override fun items(): List<Item> = control.collectElements().filter { it.pkg == pkg }.map {
            Item(it.label, it.node.viewIdResourceName?.substringAfter('/').orEmpty(), it.editable, it.clickable, it.password, it)
        }

        override fun tap(i: Item) = control.clickElement(el(i))
        override fun type(i: Item, text: String) = control.setText(el(i).node, text, append = false)
        override fun submit(i: Item) =
            Build.VERSION.SDK_INT >= 30 && el(i).node.performAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_IME_ENTER.id)
        override fun settle(maxMs: Long) = control.waitIdle(300, maxMs)
        override fun now() = SystemClock.uptimeMillis()
    }
}
