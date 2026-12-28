package com.daniel.voice

/**
 * Une demande confiée à plusieurs IA. D'habitude, la première répond seule. Quand elle tarde, la suivante part à son tour sans attendre
 * qu'elle renonce ; quand elle échoue, aussitôt. Celle qui donne le premier morceau écrit toute la réponse, les autres s'arrêtent.
 */
internal class AiRelay<T>(
    private val racers: List<Racer>,
    /** Interroge une IA. Chaque morceau est donné à « give » dès qu'il est écrit ; faux : on n'en veut plus. */
    private val talk: (me: Racer, call: CloudAi.Call, give: (T) -> Boolean) -> Unit,
    /** Un morceau de la réponse suivie, et l'IA qui l'écrit. */
    private val take: (Racer, T) -> Unit,
    /** Tout est arrivé, ou plus rien n'arrivera : pourquoi, d'après la première IA, celle que l'utilisateur a choisie. */
    private val over: (why: String?) -> Unit
) : Runnable {

    /** Une IA à interroger, si aucune n'a encore répondu [after] millisecondes après la demande. [model] : celui de Gemini. */
    class Racer(val engine: AiRouter.Engine?, val model: String, val after: Long)

    private val lock = Object()
    private val calls = HashMap<Racer, CloudAi.Call>()
    private var leader: Racer? = null
    private var abandoned = false
    private var why: String? = null

    override fun run() {
        val from = System.nanoTime()
        var next = 0
        synchronized(lock) {
            while (!abandoned) {
                val waiting = racers.getOrNull(next)?.takeIf { leader == null }
                val left = waiting?.let { it.after - (System.nanoTime() - from) / 1_000_000 } ?: 60_000L
                val busy = if (leader == null) calls.isNotEmpty() else leader in calls
                if (waiting != null && (!busy || left <= 0)) { next++; start(waiting) }
                else if (!busy) break
                else lock.wait(left)
            }
        }
        over(why)
    }

    private fun start(me: Racer) {
        val call = CloudAi.Call()
        calls[me] = call
        Thread({
            val failure = try { talk(me, call) { leads(me) && take(me, it).let { true } }; null } catch (x: Throwable) { x.message ?: x.javaClass.simpleName }
            synchronized(lock) {
                calls.remove(me)
                if (leader === me) why = failure else if (leader == null && why == null) why = failure ?: "réponse illisible"
                lock.notifyAll()
            }
        }, "daniel-ia").start()
    }

    /** [me] a écrit quelque chose : est-ce sa réponse que l'on suit ? */
    private fun leads(me: Racer): Boolean = synchronized(lock) {
        if (abandoned) return false
        if (leader == null) {
            leader = me; why = null
            calls.forEach { (other, call) -> if (other !== me) call.cancel() }
        }
        leader === me
    }

    fun abandon() = synchronized(lock) {
        abandoned = true
        calls.values.forEach { it.cancel() }
        lock.notifyAll()
    }

    companion object {
        /** Gemini commence d'habitude à répondre en moins d'une seconde : passé ce délai, son modèle de secours part aussi. */
        private const val SPARE_MS = 1_200L
        /** Le temps laissé à une IA en ligne avant d'en déranger une autre. Une IA payante réfléchit davantage. */
        private const val CLOUD_MS = 3_500L
        private const val PAID_MS = 6_000L
        /** L'IA du téléphone met plusieurs secondes à se charger, et occupe tout le téléphone. */
        private const val LOCAL_MS = 8_000L

        /** Qui interroger, et quand. [order] : les IA dans l'ordre choisi par l'utilisateur ; [model] : celui de Gemini. */
        fun racers(order: List<AiRouter.Engine>, model: String): List<Racer> {
            val out = ArrayList<Racer>()
            var at = 0L
            for (e in order) when {
                e.local -> out.add(Racer(e, "", if (out.isEmpty()) 0L else maxOf(at, LOCAL_MS)))
                e.paid -> { out.add(Racer(e, "", at)); at += PAID_MS }
                else -> { out.add(Racer(e, model, at)); out.add(Racer(e, CloudAi.spareModel(model), at + SPARE_MS)); at += CLOUD_MS }
            }
            return out
        }
    }
}
