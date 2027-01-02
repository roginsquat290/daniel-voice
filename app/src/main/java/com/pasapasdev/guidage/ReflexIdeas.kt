package com.pasapasdev.guidage

import java.time.LocalDate

/**
 * Des réflexes tout prêts, rangés par thème : la personne en touche un, complète ce qui manque (une heure, un nom) et l'active. Ils marchent
 * sans IA, et montrent ce qu'un réflexe sait faire. « … » : la place de ce qu'elle choisit elle-même.
 */
internal object ReflexIdeas {

    class Idea(val name: String, val rule: Automations.Rule)
    class Theme(val name: String, val icon: Int, val ideas: List<Idea>)

    private fun on(kind: Automations.Kind, param: String, vararg actions: String, days: Set<Int> = emptySet(), date: String = "") =
        Automations.Rule(0, "", kind, param, Automations.Act.NOTIFY, "", days = days, date = date).doing(actions.toList())

    /** Un rappel en grand. */
    private fun remind(name: String, hours: String, text: String, days: Set<Int> = emptySet(), date: String = "") = Idea(name, on(Automations.Kind.TIME, hours, RuleActions.SHOW + text, days = days, date = date))

    /** Toutes les deux heures, dans la journée. */
    private const val OFTEN = "09:00 11:00 13:00 15:00 17:00 19:00"

    /**
     * Pour Google Play, une appli qui propose un rappel de médicament est une appli de santé, avec ses propres règles (docs/play/DECLARATIONS.md).
     * Dans cette édition, la personne écrit ce rappel elle-même.
     */
    private fun health(): List<Idea> = if (Edition.PLAY) emptyList() else listOf(
        remind(tr("Me rappeler mes médicaments"), "08:00 20:00", tr("Prendre mes médicaments")),
        remind(tr("Me rappeler de boire de l'eau"), OFTEN, tr("Boire un verre d'eau")),
        remind(tr("Me rappeler de marcher un peu"), "10:00 16:00", tr("Marcher un peu"))
    )

    val ALL: List<Theme> get() = listOf(
        Theme(if (Edition.PLAY) tr("Ma journée") else tr("Ma santé et ma journée"), R.drawable.ic_check, health() + listOf(
            remind(tr("Me rappeler un rendez-vous"), "", tr("Rendez-vous : {0}", RuleActions.HOLE), date = ReflexTime.SOME_DAY),
            remind(tr("Me rappeler de sortir les poubelles"), "19:00", tr("Sortir les poubelles"), days = setOf(LocalDate.now().dayOfWeek.value)),
            remind(tr("Me rappeler d'arroser les plantes"), "18:00", tr("Arroser les plantes"), date = ReflexTime.spaced(LocalDate.now(), 2)),
            remind(tr("Me rappeler une facture, chaque mois"), "10:00", tr("Payer {0}", RuleActions.HOLE), date = ReflexTime.SOME_MONTHLY),
            Idea(tr("Me dire la date chaque matin"), on(Automations.Kind.UNLOCK, "", "dis moi la date"))
        )),
        Theme(tr("Ma famille"), R.drawable.ic_people, listOf(
            Idea(tr("Me lire les messages d'un proche"), on(Automations.Kind.MESSAGE_FROM, "", RuleActions.READ)),
            Idea(tr("Me prévenir si j'ai raté un appel"), on(Automations.Kind.MISSED_CALL, "", RuleActions.NOTIFY)),
            Idea(tr("Me proposer d'appeler un proche, le dimanche"), on(Automations.Kind.TIME, "18:00", RuleActions.GUIDANCE + tr("appeler {0} en vidéo sur WhatsApp", RuleActions.HOLE), days = setOf(7))),
            remind(tr("Me rappeler un anniversaire, chaque année"), "09:00", tr("Anniversaire de {0}", RuleActions.HOLE), date = ReflexTime.SOME_YEARLY)
        )),
        Theme(tr("Me protéger"), R.drawable.ic_shield, listOf(
            Idea(tr("Me prévenir si un inconnu m'envoie un lien"), on(Automations.Kind.UNKNOWN_LINK, "", RuleActions.NOTIFY)),
            Idea(tr("Me mettre en garde quand un message parle d'un colis"), on(Automations.Kind.KEYWORD, tr("colis"), RuleActions.SAY + tr("Attention : beaucoup de faux messages parlent d'un colis. Ne touche pas au lien."))),
            remind(tr("Me rappeler de fermer la porte à clé"), "22:00", tr("Fermer la porte à clé"))
        )),
        Theme(tr("Mon téléphone"), R.drawable.ic_smartphone, listOf(
            Idea(tr("Me prévenir quand la batterie est pleine"), on(Automations.Kind.BATTERY_FULL, "", RuleActions.NOTIFY)),
            Idea(tr("Me prévenir quand la batterie est faible"), on(Automations.Kind.BATTERY_LOW, "20", RuleActions.NOTIFY)),
            remind(tr("Me rappeler de charger mon téléphone"), "21:00", tr("Mettre le téléphone à charger")),
            Idea(tr("Me prévenir si la sonnerie est coupée"), on(Automations.Kind.SILENT, "", RuleActions.NOTIFY)),
            Idea(tr("Remettre la sonnerie tous les matins"), on(Automations.Kind.TIME, "08:00", "remets le son")),
            Idea(tr("Ne pas être dérangé la nuit"), on(Automations.Kind.TIME, "22:00", "active ne pas deranger")),
            Idea(tr("Entendre de nouveau les appels le matin"), on(Automations.Kind.TIME, "08:00", "desactive ne pas deranger"))
        )),
        Theme(tr("La musique et la voiture"), R.drawable.ic_volume, listOf(
            Idea(tr("Mettre de la musique quand je branche mon casque"), on(Automations.Kind.HEADPHONES, "", "mets de la musique")),
            Idea(tr("Couper la musique quand je débranche mon casque"), on(Automations.Kind.HEADPHONES_OFF, "", "coupe la musique")),
            Idea(tr("Mettre de la musique quand je monte en voiture"), on(Automations.Kind.BLUETOOTH, "voiture", "mets de la musique")),
            Idea(tr("Ouvrir ma radio tous les matins"), on(Automations.Kind.TIME, "09:00", RuleActions.OPENS)),
            Idea(tr("Monter le son quand j'ouvre une appli"), on(Automations.Kind.APP_OPENED, "", RuleActions.LOUD + 80))
        ))
    )
}
