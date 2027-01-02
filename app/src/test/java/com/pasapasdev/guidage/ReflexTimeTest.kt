package com.pasapasdev.guidage

import com.pasapasdev.guidage.Automations.Act
import com.pasapasdev.guidage.Automations.Kind
import com.pasapasdev.guidage.Automations.Rule
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDateTime
import java.time.LocalTime

/** Le moment d'un réflexe se lit sans IA, dans les deux langues : c'est par là que passe un rappel de médicament. */
class ReflexTimeTest {

    /** Vendredi 1er janvier 2027, 10 h. */
    private val now = LocalDateTime.of(2027, 1, 1, 10, 0)

    private fun language(l: Lang.Tongue) { Lang.now = l; Lang.phone = l; Lang.locale = java.util.Locale.forLanguageTag(l.tag) }
    @After fun french() = language(Lang.FRENCH)

    private fun said(s: String) = ReflexTime.read(s, now)?.let { f -> listOf(f.date.ifEmpty { f.days.sorted().joinToString("") }, f.hours, f.rest).joinToString(" | ") }
    private fun all(vararg cases: Pair<String, String?>) = cases.forEach { (s, want) -> assertEquals(s, want, said(s)) }

    @Test
    fun inFrench() {
        all(
            "Tous les jours à 8 h et à 20 h, rappelle-moi de prendre mes gouttes" to " | 08:00 20:00 | rappelle-moi de prendre mes gouttes",
            "Tous les jours à 8 h, 12 h et 20 h, rappelle-moi de manger" to " | 08:00 12:00 20:00 | rappelle-moi de manger",
            "Rappelle-moi d'appeler Hélène tous les lundis à 9 h 30" to "1 | 09:30 | Rappelle-moi d'appeler Hélène",
            "Rappelle-moi à 18:30 le mardi et le jeudi de sortir les poubelles" to "24 | 18:30 | Rappelle-moi de sortir les poubelles",
            "Le lundi, mercredi et vendredi à 7h15, mets de la musique" to "135 | 07:15 | mets de la musique",
            "Du lundi au vendredi à 7 heures et demie, remets le son" to "12345 | 07:30 | remets le son",
            "Du vendredi au dimanche à midi, dis-moi la date" to "567 | 12:00 | dis-moi la date",
            "En semaine à 22 h mets le silencieux" to "12345 | 22:00 | mets le silencieux",
            "Le week-end à 10 heures, remets le son" to "67 | 10:00 | remets le son",
            "Chaque dimanche soir à 8 h, rappelle-moi de sortir la poubelle" to "7 | 20:00 | rappelle-moi de sortir la poubelle",
            "Le 5 de chaque mois à 9 h, rappelle-moi de payer le loyer" to "05 | 09:00 | rappelle-moi de payer le loyer",
            "Tous les mois le 1er à 9 h, rappelle-moi le loyer" to "01 | 09:00 | rappelle-moi le loyer",
            "Chaque année le 12 mars à 10 h, rappelle-moi l'anniversaire de Léa" to "03-12 | 10:00 | rappelle-moi l'anniversaire de Léa",
            "Le 12 mars à 10 h, rappelle-moi le dentiste" to "2027-03-12 | 10:00 | rappelle-moi le dentiste",
            "Demain à 15 h, rappelle-moi d'appeler la mairie" to "2027-01-02 | 15:00 | rappelle-moi d'appeler la mairie",
            "Rappelle-moi lundi à 14 h le rendez-vous" to "2027-01-04 | 14:00 | Rappelle-moi le rendez-vous",
            "Ce soir à 8 h, rappelle-moi le film" to "2027-01-01 | 20:00 | rappelle-moi le film",
            "À 15 h, rappelle-moi le linge" to "2027-01-01 | 15:00 | rappelle-moi le linge",
            "À 9 h, rappelle-moi le linge" to "2027-01-02 | 09:00 | rappelle-moi le linge",
            "Toutes les deux heures entre 9 h et 17 h, rappelle-moi de boire" to " | 09:00 11:00 13:00 15:00 17:00 | rappelle-moi de boire",
            "Rappelle-moi de boire toutes les 3 heures" to " | 09:00 12:00 15:00 18:00 | Rappelle-moi de boire",
            "Tous les matins, dis-moi la date" to " | 08:00 | dis-moi la date",
            "Tous les mardis, rappelle-moi la gym" to "2 |  | rappelle-moi la gym",
            "Tous les jours à 8 h, rappelle-moi que le car part à 10 h" to " | 08:00 | rappelle-moi que le car part à 10 h",
            "Tous les soirs à 1 heure, coupe le son" to " | 01:00 | coupe le son"
        )
    }

    @Test
    fun inEnglish() {
        language(Lang.ENGLISH)
        all(
            "Every day at 8 am and 8 pm, remind me to take my drops" to " | 08:00 20:00 | remind me to take my drops",
            "Every day at 8, 12 and 18, remind me to eat" to " | 08:00 12:00 18:00 | remind me to eat",
            "Remind me to call Helen every Monday at 9:30" to "1 | 09:30 | Remind me to call Helen",
            "Remind me at 6:30 pm on Tuesdays and Thursdays to take out the trash" to "24 | 18:30 | Remind me to take out the trash",
            "On Monday, Wednesday and Friday at 7:15, play music" to "135 | 07:15 | play music",
            "From Monday to Friday at half past 7, turn the sound on" to "12345 | 07:30 | turn the sound on",
            "On weekdays at 10 pm turn on silent mode" to "12345 | 22:00 | turn on silent mode",
            "On weekends at 10 o'clock, turn the sound on" to "67 | 10:00 | turn the sound on",
            "Every Sunday evening at 8, remind me to take out the trash" to "7 | 20:00 | remind me to take out the trash",
            "On the 5th of every month at 9 am, remind me to pay the rent" to "05 | 09:00 | remind me to pay the rent",
            "Every year on March 12 at 10 am, remind me of Lea's birthday" to "03-12 | 10:00 | remind me of Lea's birthday",
            "On March 12th at 10 am, remind me of the dentist" to "2027-03-12 | 10:00 | remind me of the dentist",
            "Tomorrow at 3 pm, remind me to call the town hall" to "2027-01-02 | 15:00 | remind me to call the town hall",
            "Remind me on Monday at 2 pm about the appointment" to "2027-01-04 | 14:00 | Remind me about the appointment",
            "Tonight at 8, remind me of the movie" to "2027-01-01 | 20:00 | remind me of the movie",
            "At 3 pm, remind me of the laundry" to "2027-01-01 | 15:00 | remind me of the laundry",
            "Every two hours between 9 am and 5 pm, remind me to drink" to " | 09:00 11:00 13:00 15:00 17:00 | remind me to drink",
            "Remind me to drink every 3 hours" to " | 09:00 12:00 15:00 18:00 | Remind me to drink",
            "Every morning, tell me the date" to " | 08:00 | tell me the date",
            "Every Tuesday, remind me of the gym" to "2 |  | remind me of the gym",
            "Every day at 8 am, remind me that the bus leaves at 10 am" to " | 08:00 | remind me that the bus leaves at 10 am"
        )
    }

    /** Comme on le dit vraiment : un délai, les repas, le matin et le soir, un jour sur deux. */
    @Test
    fun everydayWordsInFrench() {
        all(
            "Dans 20 minutes, rappelle-moi de sortir le gâteau du four" to "2027-01-01 | 10:20 | rappelle-moi de sortir le gâteau du four",
            "Rappelle-moi dans une heure et demie d'appeler Paul" to "2027-01-01 | 11:30 | Rappelle-moi d'appeler Paul",
            "Rappelle-moi dans 1h15 de bouger la voiture" to "2027-01-01 | 11:15 | Rappelle-moi de bouger la voiture",
            "Dans un quart d'heure, rappelle-moi le thé" to "2027-01-01 | 10:15 | rappelle-moi le thé",
            "Dans 14 heures, rappelle-moi le thé" to "2027-01-02 | 00:00 | rappelle-moi le thé",
            "Rappelle-moi dans deux jours à 10 h de rappeler le plombier" to "2027-01-03 | 10:00 | Rappelle-moi de rappeler le plombier",
            "Rappelle-moi dans trois mois le dentiste" to "2027-04-01 |  | Rappelle-moi le dentiste",
            "Rappelle-moi la semaine prochaine de rappeler le plombier" to "????-??-?? |  | Rappelle-moi de rappeler le plombier",
            "Rappelle-moi ce week-end d'appeler ma sœur" to "2027-01-02 |  | Rappelle-moi d'appeler ma sœur",
            "Rappelle-moi mes cachets matin, midi et soir" to " | 08:00 12:00 20:00 | Rappelle-moi mes cachets",
            "Matin et soir à 7 h, rappelle-moi mes gouttes" to " | 07:00 19:00 | rappelle-moi mes gouttes",
            "Rappelle-moi ma tension tous les matins à 8 h et tous les soirs à 9 h" to " | 08:00 21:00 | Rappelle-moi ma tension",
            "Trois fois par jour, rappelle-moi mes exercices" to " | 08:00 12:00 20:00 | rappelle-moi mes exercices",
            "Après le repas de midi, rappelle-moi mes cachets" to " | 13:00 | rappelle-moi mes cachets",
            "Avant chaque repas, rappelle-moi ma piqûre" to " | 08:00 12:00 19:00 | rappelle-moi ma piqûre",
            "Avant de me coucher, rappelle-moi les volets" to " | 22:00 | rappelle-moi les volets",
            "Le dimanche après le déjeuner, rappelle-moi d'appeler Léa" to "7 | 13:00 | rappelle-moi d'appeler Léa",
            "Tous les jours sauf le dimanche à 8 h, rappelle-moi de marcher" to "123456 | 08:00 | rappelle-moi de marcher",
            "Tous les jours sauf le week-end à 8 h, rappelle-moi de marcher" to "12345 | 08:00 | rappelle-moi de marcher",
            "Un jour sur deux à 11 h, rappelle-moi les plantes" to "2027-01-01+2 | 11:00 | rappelle-moi les plantes",
            "Un jour sur deux à 8 h, rappelle-moi les plantes" to "2027-01-02+2 | 08:00 | rappelle-moi les plantes",
            "Tous les 3 jours, rappelle-moi les plantes" to "2027-01-01+3 |  | rappelle-moi les plantes",
            "Un lundi sur deux à 19 h, rappelle-moi le bac jaune" to "2027-01-04+14 | 19:00 | rappelle-moi le bac jaune",
            "Une semaine sur deux le jeudi soir, rappelle-moi le bac jaune" to "2027-01-07+14 | 20:00 | rappelle-moi le bac jaune",
            "Tous les quinze jours, rappelle-moi les draps" to "2027-01-01+14 |  | rappelle-moi les draps",
            "Chaque semaine le jeudi, rappelle-moi le marché" to "4 |  | rappelle-moi le marché",
            "Toutes les semaines, rappelle-moi la lessive" to "5 |  | rappelle-moi la lessive",
            "Tous les mois, rappelle-moi la cantine" to "?? |  | rappelle-moi la cantine",
            "Le quinze de chaque mois à 9 h, rappelle-moi le loyer" to "15 | 09:00 | rappelle-moi le loyer",
            "Le dernier jour du mois, rappelle-moi le loyer" to "31 |  | rappelle-moi le loyer",
            "Rappelle-moi l'anniversaire de Léa le 12 mars" to "03-12 |  | Rappelle-moi l'anniversaire de Léa",
            "Tous les jours 8h rappelle-moi mes gouttes" to " | 08:00 | rappelle-moi mes gouttes"
        )
    }

    @Test
    fun everydayWordsInEnglish() {
        language(Lang.ENGLISH)
        all(
            "In 20 minutes, remind me to take the cake out of the oven" to "2027-01-01 | 10:20 | remind me to take the cake out of the oven",
            "Remind me in an hour and a half to call Paul" to "2027-01-01 | 11:30 | Remind me to call Paul",
            "Remind me in 1 hour and 15 minutes to move the car" to "2027-01-01 | 11:15 | Remind me to move the car",
            "In half an hour, remind me of the tea" to "2027-01-01 | 10:30 | remind me of the tea",
            "In 14 hours, remind me of the tea" to "2027-01-02 | 00:00 | remind me of the tea",
            "Remind me in two days at 10 am to call the plumber back" to "2027-01-03 | 10:00 | Remind me to call the plumber back",
            "Remind me in three months to call the dentist" to "2027-04-01 |  | Remind me to call the dentist",
            "Remind me next week to call the plumber back" to "????-??-?? |  | Remind me to call the plumber back",
            "Remind me this weekend to call my sister" to "2027-01-02 |  | Remind me to call my sister",
            "Remind me to take my pills in the morning, at noon and in the evening" to " | 08:00 12:00 20:00 | Remind me to take my pills",
            "Morning and evening at 7, remind me to take my drops" to " | 07:00 19:00 | remind me to take my drops",
            "Remind me to check my blood pressure every morning at 8 and every evening at 9" to " | 08:00 21:00 | Remind me to check my blood pressure",
            "Three times a day, remind me to do my exercises" to " | 08:00 12:00 20:00 | remind me to do my exercises",
            "After lunch, remind me to take my pills" to " | 13:00 | remind me to take my pills",
            "Before every meal, remind me to take my shot" to " | 08:00 12:00 19:00 | remind me to take my shot",
            "Before bed, remind me to close the shutters" to " | 22:00 | remind me to close the shutters",
            "On Sundays after lunch, remind me to call Leah" to "7 | 13:00 | remind me to call Leah",
            "Every day except Sunday at 8 am, remind me to walk" to "123456 | 08:00 | remind me to walk",
            "Every day except weekends at 8 am, remind me to walk" to "12345 | 08:00 | remind me to walk",
            "Every other day at 11 am, remind me to water the plants" to "2027-01-01+2 | 11:00 | remind me to water the plants",
            "Every other day at 8 am, remind me to water the plants" to "2027-01-02+2 | 08:00 | remind me to water the plants",
            "Every 3 days, remind me to water the plants" to "2027-01-01+3 |  | remind me to water the plants",
            "Every other Monday at 7 pm, remind me to take out the recycling" to "2027-01-04+14 | 19:00 | remind me to take out the recycling",
            "Every two weeks on Thursday evening, remind me to take out the recycling" to "2027-01-07+14 | 20:00 | remind me to take out the recycling",
            "Every two weeks, remind me to change the sheets" to "2027-01-01+14 |  | remind me to change the sheets",
            "Every week on Thursday, remind me of the market" to "4 |  | remind me of the market",
            "Every week, remind me to do the laundry" to "5 |  | remind me to do the laundry",
            "Every month, remind me to pay the lunch bill" to "?? |  | remind me to pay the lunch bill",
            "On the fifteenth of every month at 9 am, remind me to pay the rent" to "15 | 09:00 | remind me to pay the rent",
            "On the last day of every month, remind me to pay the rent" to "31 |  | remind me to pay the rent",
            "Remind me of Leah's birthday on March 12" to "03-12 |  | Remind me of Leah's birthday",
            "Every day 8 am remind me to take my drops" to " | 08:00 | remind me to take my drops"
        )
    }

    /** La moitié d'un moment vaut moins que rien : la personne croirait son réflexe réglé. */
    @Test
    fun whatItCannotRepeatIsRefused() {
        fun refused(vararg l: String) = l.forEach { assertNull(it, said(it)); assertTrue(it, ReflexTime.odd(it)) }
        refused(
            "Rappelle-moi d'arroser les plantes deux fois par semaine", "Rappelle-moi le deuxième lundi du mois à 10 h d'appeler la banque", "Tous les 2 mois à 9 h, rappelle-moi le filtre",
            "Rappelle-moi tous les matins à 8 h et le dimanche à 10 h de prendre mes gouttes", "Tous les jours à 8 h jusqu'à mardi, rappelle-moi mes gouttes", "Tous les jours à 8 h sauf les jours fériés, rappelle-moi de marcher"
        )
        assertFalse(ReflexTime.odd("Rappelle-moi d'appeler Paul"))
        language(Lang.ENGLISH)
        refused(
            "Remind me to water the plants twice a week", "Remind me on the second Monday of every month at 10 to call the bank", "Every 2 months at 9 am, remind me to change the filter",
            "Remind me every morning at 8 and on Sunday at 10 to take my drops", "Every day at 8 am until Tuesday, remind me to take my drops", "Every day at 8 am except holidays, remind me to walk"
        )
        assertFalse(ReflexTime.odd("Remind me to call Paul"))
    }

    /** Une condition n'est pas une heure, et une heure impossible n'est pas corrigée au hasard. */
    @Test
    fun whatIsNotATimeIsNot() {
        all("Quand Paul m'écrit à 8 h, lis-moi son message" to null, "Quelle heure est-il ?" to null, "Tous les jours à 25 h, coupe le son" to null, "Toutes les 5 minutes, rappelle-moi de boire" to null, "Bonjour" to null)
        language(Lang.ENGLISH)
        all("Let me know at 8 when Paul writes" to null, "What time is it?" to null, "every day at 25, turn off the sound" to null, "Every 5 minutes, remind me to drink" to null, "Hello" to null)
    }

    private fun rule(hours: String, days: Set<Int> = emptySet(), date: String = "") = Rule(1, "", Kind.TIME, hours, Act.NOTIFY, "", days = days, date = date)

    @Test
    fun theNextTime() {
        fun next(r: Rule, at: LocalDateTime = now) = ReflexTime.next(r, at)?.toString()
        assertEquals("2027-01-01T20:00", next(rule("08:00 20:00"))); assertEquals("2027-01-02T08:00", next(rule("08:00")))
        assertEquals("une heure déjà sonnée attend le lendemain", "2027-01-02T10:00", next(rule("10:00")))
        assertEquals("2027-01-04T08:00", next(rule("08:00", setOf(1, 4)))); assertEquals("2027-01-07T08:00", next(rule("08:00", setOf(1, 4)), LocalDateTime.of(2027, 1, 4, 8, 0)))
        assertEquals("2027-01-05T09:00", next(rule("09:00", date = "05"))); assertEquals("le 31 d'un mois court est son dernier jour", "2027-02-28T09:00", next(rule("09:00", date = "31"), LocalDateTime.of(2027, 2, 1, 0, 0)))
        assertEquals("2027-03-12T10:00", next(rule("10:00", date = "03-12"))); assertEquals("2028-01-01T09:00", next(rule("09:00", date = "01-01")))
        assertEquals("2027-02-28T09:00", next(rule("09:00", date = "02-29")))
        assertEquals("2027-01-02T15:00", next(rule("15:00", date = "2027-01-02"))); assertNull("une seule fois", next(rule("09:00", date = "2027-01-01")))
        assertNull("l'heure reste à choisir", next(rule("")))
        assertEquals("un jour sur deux", "2027-01-04T08:00", next(rule("08:00", date = "2027-01-02+2"), LocalDateTime.of(2027, 1, 2, 9, 0))); assertEquals("pas avant son premier jour", "2027-02-01T08:00", next(rule("08:00", date = "2027-02-01+14")))
        assertEquals("un changement d'heure ou d'année ne décale rien", "2028-03-01T08:00", next(rule("08:00", date = "2027-01-02+2"), LocalDateTime.of(2028, 2, 29, 0, 0)))
    }

    @Test
    fun evenlySpread() {
        assertEquals(listOf("09:00", "10:30", "12:00"), ReflexTime.spread(LocalTime.of(9, 0), LocalTime.of(12, 30), 90)?.map { it.toString() })
        assertNull("trop souvent", ReflexTime.spread(LocalTime.of(9, 0), LocalTime.of(19, 0), 10)); assertNull("à l'envers", ReflexTime.spread(LocalTime.of(19, 0), LocalTime.of(9, 0), 60))
        assertNull("trop de fois", ReflexTime.spread(LocalTime.of(0, 0), LocalTime.of(23, 59), 30))
    }

    @Test
    fun itIsSaidAsOneSaysIt() {
        fun nb(s: String) = s.replace('\u00A0', ' ').replace('\u202F', ' ')
        fun when_(r: Rule) = nb(Automations.whenText(r))
        fun on(r: Rule) = nb(ReflexTime.text(r, java.time.LocalDate.of(2026, 12, 30)))
        assertEquals("Tous les jours à 8 h et 20 h", when_(rule("08:00 20:00"))); assertEquals("Tous les lundis à 9 h 30", when_(rule("09:30", setOf(1))))
        assertEquals("Le mardi et le jeudi à 18 h", when_(rule("18:00", setOf(4, 2)))); assertEquals("Du lundi au vendredi à 7 h", when_(rule("07:00", (1..5).toSet())))
        assertEquals("Le 1er de chaque mois à 9 h", when_(rule("09:00", date = "01"))); assertEquals("Chaque année, le 12 mars à 10 h", when_(rule("10:00", date = "03-12")))
        assertEquals("Une seule fois, samedi 2 janvier à 15 h", on(rule("15:00", date = "2027-01-02"))); assertEquals("Une seule fois, aujourd'hui à 15 h", on(rule("15:00", date = "2026-12-30"))); assertEquals("Une seule fois, demain à 15 h", on(rule("15:00", date = "2026-12-31")))
        assertEquals("Tous les jours sauf le dimanche, à 8 h", when_(rule("08:00", (1..6).toSet()))); assertEquals("Le dernier jour de chaque mois à 9 h", when_(rule("09:00", date = "31")))
        assertEquals("Un jour sur deux à 8 h", on(rule("08:00", date = "2026-12-30+2"))); assertEquals("Un jour sur deux à 8 h, à partir de demain", on(rule("08:00", date = "2026-12-31+2")))
        assertEquals("Une semaine sur deux, le lundi à 19 h, à partir du lundi 4 janvier", on(rule("19:00", date = "2027-01-04+14"))); assertEquals("Tous les 3 jours à 9 h", on(rule("09:00", date = "2026-12-01+3")))
        assertEquals("Tous les jours, toutes les 2 heures, de 9 h à 17 h", when_(rule("09:00 11:00 13:00 15:00 17:00")))
        language(Lang.ENGLISH)
        assertEquals("Every day at 8:00 AM and 8:00 PM", when_(rule("08:00 20:00"))); assertEquals("Every Monday at 9:30 AM", when_(rule("09:30", setOf(1))))
        assertEquals("Every Tuesday and Thursday at 6:00 PM", when_(rule("18:00", setOf(4, 2)))); assertEquals("Monday to Friday at 7:00 AM", when_(rule("07:00", (1..5).toSet())))
        assertEquals("On the 1st of every month at 9:00 AM", when_(rule("09:00", date = "01"))); assertEquals("Every year on March 12 at 10:00 AM", when_(rule("10:00", date = "03-12")))
        assertEquals("Just once, Saturday, January 2 at 3:00 PM", on(rule("15:00", date = "2027-01-02"))); assertEquals("Just once, today at 3:00 PM", on(rule("15:00", date = "2026-12-30")))
        assertEquals("Every day except Sunday, at 8:00 AM", when_(rule("08:00", (1..6).toSet()))); assertEquals("On the last day of every month at 9:00 AM", when_(rule("09:00", date = "31")))
        assertEquals("Every other day at 8:00 AM, starting tomorrow", on(rule("08:00", date = "2026-12-31+2"))); assertEquals("Every other week, on Monday at 7:00 PM, starting Monday, January 4", on(rule("19:00", date = "2027-01-04+14")))
        assertEquals("Every day, every 2 hours, from 9:00 AM to 5:00 PM", when_(rule("09:00 11:00 13:00 15:00 17:00")))
    }
}
