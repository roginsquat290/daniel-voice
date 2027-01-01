package com.daniel.voice

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.widget.Button
import android.widget.ImageView
import android.widget.LinearLayout
import android.content.res.ColorStateList
import android.view.Gravity

/**
 * Activer le contrôle de l'écran, sans se perdre : on s'entraîne d'abord sur un dessin ([Rehearsal]), puis on le fait pour de vrai. Une
 * fois activé, Guidoigt ramène ici tout seul. Si Android refuse, la page le voit et montre comment le lui permettre.
 */
class ScreenSetupActivity : AppScreen() {

    companion object {
        fun intent(ctx: Context): Intent = Intent(ctx, ScreenSetupActivity::class.java)
        private const val PHASE = "phase"
        private const val GONE_TO = "parti"
        private const val SCENE = "scene"
        private const val SETTING = "reglage"
        private const val INFOS = "infos"
    }

    /** [LEARN] : avant d'essayer. [AGAIN] : le réglage n'est pas fait. [UNLOCK] : Android l'a refusé. [UNLOCKED] : c'est permis, il reste à recommencer. [STOPPED] : Android l'a mis en pause. */
    private enum class Phase { LEARN, AGAIN, UNLOCK, UNLOCKED, STOPPED, DONE }

    private var phase = Phase.LEARN
    /** La page d'Android où la personne est partie, ou "". */
    private var goneTo = ""
    private var unlocked = false
    private var drawing: Rehearsal? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        savedInstanceState?.let { s -> phase = Phase.entries[s.getInt(PHASE)]; goneTo = s.getString(GONE_TO).orEmpty() }
        render(say = false)
        drawing?.restore(savedInstanceState?.getInt(SCENE) ?: 0); light()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putInt(PHASE, phase.ordinal); outState.putString(GONE_TO, goneTo); outState.putInt(SCENE, drawing?.at ?: 0)
    }

    override fun onNewIntent(intent: Intent) { super.onNewIntent(intent); look(0) }

    override fun onResume() {
        super.onResume()
        look(6)
    }

    /** Où en est le réglage. Android met parfois quelques secondes à démarrer Guidoigt : on regarde encore [times] fois. */
    private fun look(times: Int) {
        val now = Permissions.accessibilityState(this)
        val before = phase
        when {
            now == Permissions.AccState.RUNNING -> phase = Phase.DONE
            now == Permissions.AccState.ON_BUT_STOPPED && times > 0 -> { ui.postDelayed({ if (!isDestroyed) look(times - 1) }, 500); return }
            now == Permissions.AccState.ON_BUT_STOPPED -> phase = Phase.STOPPED
            goneTo == INFOS -> { phase = Phase.UNLOCKED; unlocked = true }
            goneTo == SETTING -> phase = if (Permissions.likelyRestricted(this) && !unlocked) Phase.UNLOCK else Phase.AGAIN
            phase == Phase.DONE || phase == Phase.STOPPED -> phase = Phase.LEARN
        }
        goneTo = ""
        if (phase != before) render(say = true)
    }

    private fun go(to: Phase) { phase = to; render(say = true) }

    private fun render(say: Boolean) {
        refreshers.clear()
        setupScreen()
        drawing = null; light = {}
        topBar(tr("Un seul réglage"), tr("À faire une seule fois"))
        val said = when (phase) {
            Phase.LEARN -> tell(tr("Pour entourer les boutons à toucher, je dois voir ton écran. Android te demande ton accord. Entraîne-toi d'abord sur ce dessin : touche ce qui est entouré."))
            Phase.AGAIN -> headed(tr("Ce n'est pas encore activé"), tr("Ce n'est pas grave. Refais le dessin, puis réessaie."))
            Phase.UNLOCK -> headed(tr("Android a refusé ? C'est normal"), tr("Guidoigt ne vient pas du Play Store : Android veut ton accord une fois de plus. Entraîne-toi sur ce dessin."))
            Phase.UNLOCKED -> headed(tr("On y retourne"), tr("Maintenant, l'interrupteur devrait marcher.") + " " + Permissions.turnOn())
            Phase.STOPPED -> headed(tr("Android a mis Guidoigt en pause"), tr("Cela arrive après une mise à jour. Dans la page qui s'ouvre, touche « Guidoigt », éteins l'interrupteur, puis rallume-le."))
            Phase.DONE -> {
                container.addView(ImageView(this).apply { setImageResource(R.drawable.ic_check); imageTintList = ColorStateList.valueOf(GREEN); importantForAccessibility = ImageView.IMPORTANT_FOR_ACCESSIBILITY_NO },
                    LinearLayout.LayoutParams(dp(96), dp(96)).apply { gravity = Gravity.CENTER_HORIZONTAL; topMargin = dp(24) })
                headed(tr("Bravo, c'est activé !"), tr("Je peux maintenant te montrer où toucher, dans toutes tes applis."))
            }
        }
        when (phase) {
            Phase.LEARN, Phase.AGAIN -> { rehearse(Rehearsal.access()); trained(openSettingButton(tr("Ouvrir le vrai réglage")), R.drawable.ic_accessibility); after() }
            Phase.UNLOCK -> {
                rehearse(Rehearsal.unlock())
                trained(button(tr("Ouvrir les infos de l'appli"), primary = true) { goneTo = INFOS; open(Permissions.appInfoIntent(this)); Say.tell(this, tr("Touche les trois points, en haut à droite, puis « {0} ».", sys(Rehearsal.RESTRICTED))) }
                    .apply { big(); tag = "reglage:infos" }, R.drawable.ic_smartphone)
                para(tr("Android peut demander ton code ou ton empreinte. Ensuite, reviens ici. Si tu ne vois pas les trois points, essaie d'abord d'activer l'interrupteur, même grisé."), 16f)
                button(tr("Réessayer le réglage")) { leave() }.icon(R.drawable.ic_refresh).tag = "reglage:ouvrir"
            }
            Phase.UNLOCKED, Phase.STOPPED -> openSettingButton(tr("Ouvrir le réglage"))
            Phase.DONE -> button(tr("Continuer"), primary = true) { finish() }.icon(R.drawable.ic_check).apply { big(); tag = "reglage:continuer" }
        }
        if (phase != Phase.DONE) section(tr("Ces messages te font peur ?"), R.drawable.ic_shield) {
            container.tag = "reglage:rassurer"
            para(tr("C'est normal. Ton téléphone prévient de la même façon pour toutes les applis qui voient l'écran."), 16f)
            para(tr("Guidoigt s'en sert pour te montrer où toucher, refaire les tâches que tu lui apprends et suivre tes réflexes. Tu peux couper cet accès quand tu veux, au même endroit."), 16f)
            para(tr("Une seule règle : ne dis jamais oui à une appli que quelqu'un te demande d'installer au téléphone ou par message."), 16f)
        }
        if (say) Say.aloud(this, said)
    }

    private fun tell(text: String): String { para(text, 18f).setTextColor(INK); return text }

    private fun headed(title: String, text: String): String {
        title(title).apply { textSize = 22f; tag = "reglage:titre" }
        return title + ". " + tell(text)
    }

    private fun rehearse(scenes: List<Rehearsal.Scene>) {
        drawing = Rehearsal(this, scenes, onSay = { Say.aloud(this, it) }, onDone = { light() }).also { container.addView(it, lpFull(dp(8))) }
    }

    /** Le vrai bouton reste sage pendant l'entraînement : l'œil va au dessin. Il s'éclaire ensuite. */
    private fun trained(b: Button, icon: Int) {
        light = { styleButton(b, drawing?.done != false); b.big(); b.icon(icon) }
        light()
    }
    private var light = {}

    private fun openSettingButton(label: String) = button(label, primary = true) { leave() }.icon(R.drawable.ic_accessibility).apply { big(); tag = "reglage:ouvrir"; (layoutParams as LinearLayout.LayoutParams).topMargin = dp(16) }

    private fun leave() { goneTo = SETTING; openSetting(javaClass) }

    /** Sous le bouton : ce qui se passe ensuite, et l'aide si cela coince. */
    private fun after() {
        para(tr("Dès que c'est activé, je te ramène ici. Sur certains téléphones, il faut attendre quelques secondes avant de pouvoir accepter."), 16f)
        if (phase == Phase.AGAIN) para(tr("À la main : {0}", Permissions.accessibilityPath()), 16f)
        if (Permissions.RESTRICTED) button(tr("L'interrupteur est grisé, ou Android refuse")) { go(Phase.UNLOCK) }.icon(R.drawable.ic_help).tag = "reglage:grise"
    }
}
