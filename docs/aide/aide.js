"use strict";
/*
 * La page d'aide de Guidâge. Avec un lien préparé par un proche (#de=Claire&lettres=1…), elle installe l'application et lui passe les
 * réglages ; sans rien après l'adresse, elle prépare ce lien depuis n'importe quel téléphone ou ordinateur. Aucun serveur : tout est dans
 * le lien, lu par HelpLink.kt dans l'application. Ce qui vient du lien n'est jamais écrit que comme du texte.
 *
 * Deux pages la partagent : aide/ en français, aide/en/ en anglais. Chaque texte s'écrit t("français", "anglais").
 */
(() => {
  const APK = "https://raw.githubusercontent.com/roginsquat290/guidage/updates/Guidage.apk";
  const APP = "com.pasapasdev.guidage";
  const ENGLISH = document.documentElement.lang === "en";
  const t = (fr, en) => ENGLISH ? en : fr;
  /** La page française. L'anglaise est dans son dossier en/. */
  const FRENCH = (location.origin + location.pathname).replace(/en\/(?:index\.html)?$/, "");
  const where = (tongue) => FRENCH + ((tongue ? tongue === "en" : ENGLISH) ? "en/" : "");
  /** La version à télécharger a l'IA incluse : le proche peut la proposer (IncludedAi.kt). */
  const AI = false;
  const ANDROID = /Android/i.test(navigator.userAgent);
  /** Une page ouverte à l'intérieur de Facebook ou d'Instagram ne sait pas télécharger. */
  const INSIDE = /; wv\)|FBAN|FBAV|Instagram/.test(navigator.userAgent);

  const page = document.getElementById("page");
  const el = (tag, props = {}, ...kids) => {
    const e = document.createElement(tag);
    for (const [k, v] of Object.entries(props)) if (k in e) e[k] = v; else e.setAttribute(k, v);
    e.append(...kids.map((k) => typeof k === "string" ? tidy(k) : k));
    return e;
  };
  /** « Ouvrir » ne se coupe pas en fin de ligne après le guillemet. */
  const tidy = (x) => ENGLISH ? x : x.replace(/« /g, "«\u00a0").replace(/ ([»:?!])/g, "\u00a0$1");

  // ------------------------------------------------------------------ le lien

  const clean = (v, max) => (v || "").replace(/[\u0000-\u001f\u007f-\u009f]/g, " ").replace(/\s+/g, " ").trim().slice(0, max).trim();
  const KEY = /^[A-Za-z0-9_.\-]{20,200}$/;

  function read() {
    const q = new URLSearchParams(location.hash.slice(1));
    const on = (k) => q.get(k) === "1";
    const cle = clean(q.get("cle"), 300);
    return { de: clean(q.get("de"), 40), langue: /^(?:fr|en)$/.test(q.get("langue")) ? q.get("langue") : "", lettres: on("lettres"), voix: on("voix"), aide: on("aide"), ia: on("ia"), cle: KEY.test(cle) ? cle : "", pas: clean(q.get("pas"), 160), installer: on("installer"), absent: on("absent") };
  }
  const useful = (l) => Boolean(l.langue || l.lettres || l.voix || l.aide || l.ia || l.cle || l.pas);
  const query = (l) => [["de", l.de], ["langue", l.langue], ["lettres", l.lettres && "1"], ["voix", l.voix && "1"], ["aide", l.aide && "1"], ["ia", l.ia && "1"], ["cle", l.cle], ["pas", l.pas]]
    .filter(([, v]) => v).map(([k, v]) => k + "=" + encodeURIComponent(v).replace(/[!'()*]/g, (c) => "%" + c.charCodeAt(0).toString(16).toUpperCase())).join("&");
  /** Le lien ouvre la page dans la langue choisie pour le proche, ou dans celle-ci. */
  const link = (l) => where(l.langue) + "#" + query(l);
  /** Ouvre Guidâge avec ces réglages. S'il n'est pas installé, le navigateur revient ici. */
  const open = (l) => "intent://aide?" + (query(l) || "ouvrir=1") + "#Intent;scheme=guidage;package=" + APP +
    ";S.browser_fallback_url=" + encodeURIComponent(where(l.langue) + "#" + (useful(l) ? query(l) : "installer=1") + "&absent=1") + ";end";

  async function copy(text) {
    try { await navigator.clipboard.writeText(text); return true; } catch { /* un vieux navigateur */ }
    const a = el("textarea", { value: text, className: "cache" });
    document.body.append(a); a.select();
    let ok = false;
    try { ok = document.execCommand("copy"); } catch { /* tant pis */ }
    a.remove();
    return ok;
  }

  // ------------------------------------------------------------------ à voix haute

  const canSpeak = "speechSynthesis" in window;
  let aloud = false;
  function speak(text) {
    if (!canSpeak) return;
    speechSynthesis.cancel();
    const u = new SpeechSynthesisUtterance(text);
    u.lang = t("fr-FR", "en-US"); u.rate = 0.95;
    speechSynthesis.speak(u);
  }

  // ------------------------------------------------------------------ s'entraîner sur un dessin

  const hit = (text, kind = "choix") => ({ text, kind, hit: true });
  const no = (text, kind = "choix") => ({ text, kind });
  /** Ce qu'Android affiche, du téléchargement à l'ouverture. Les mots changent un peu d'un téléphone à l'autre. */
  const SCENES = [
    { title: t("Télécharger Guidage.apk ?", "Download Guidage.apk?"), note: t("Ce fichier peut être dangereux.", "This file might be harmful."), say: t("Touche « Télécharger quand même ».", "Tap “Download anyway”."),
      lines: [no(t("Annuler", "Cancel")), hit(t("Télécharger quand même", "Download anyway"))] },
    { title: t("Téléchargement terminé", "Download complete"), note: "Guidage.apk", say: t("Touche « Ouvrir ».", "Tap “Open”."), lines: [hit(t("Ouvrir", "Open"))] },
    { title: t("Pour ta sécurité", "For your security"), note: t("Ton téléphone n'est pas autorisé à installer des applications de cette source.", "Your phone isn't allowed to install apps from this source."),
      say: t("Touche « Paramètres ».", "Tap “Settings”."), lines: [no(t("Annuler", "Cancel")), hit(t("Paramètres", "Settings"))] },
    { title: t("Installer des applis inconnues", "Install unknown apps"), say: t("Touche l'interrupteur, puis reviens en arrière.", "Tap the switch, then go back."), lines: [hit(t("Autoriser cette source", "Allow from this source"), "interrupteur")] },
    { title: "Guidâge", note: t("Veux-tu installer cette application ?", "Do you want to install this app?"), say: t("Touche « Installer ».", "Tap “Install”."), lines: [no(t("Annuler", "Cancel")), hit(t("Installer", "Install"))] },
    { title: "Guidâge", note: t("Application installée.", "App installed."), say: t("Touche « Ouvrir ». C'est tout !", "Tap “Open”. That's all!"), lines: [no(t("OK", "Done")), hit(t("Ouvrir", "Open"))] }
  ];

  function rehearsal(onDone) {
    let at = 0;
    const bubble = el("p", { className: "bulle" }); bubble.setAttribute("aria-live", "polite");
    const screen = el("div", { className: "dessin" });
    function draw(say) {
      const s = SCENES[at];
      bubble.className = s ? "bulle" : "bulle fini";
      bubble.textContent = tidy(s ? `${at + 1} ${t("sur", "of")} ${SCENES.length}. ${s.say}` : t("Bravo ! Maintenant, fais la même chose pour de vrai.", "Well done! Now do the same thing for real."));
      screen.replaceChildren(...(s ? [el("strong", {}, s.title), s.note ? el("p", {}, s.note) : "", ...s.lines.map((l) =>
        l.hit ? el("button", { type: "button", className: l.kind, onclick: () => { at++; draw(true); if (at === SCENES.length) onDone(); } }, l.text) : el("span", { className: l.kind }, l.text))].filter(Boolean)
        : [el("div", { className: "coche" }, "✓")]));
      if (say && aloud) speak(bubble.textContent);
    }
    draw(false);
    return el("section", { className: "essai" }, bubble, screen, el("p", { className: "petit" }, t("C'est un dessin pour t'entraîner. Rien ne change sur ton téléphone.", "This is a drawing to practice on. Nothing changes on your phone.")));
  }

  // ------------------------------------------------------------------ la personne aidée

  let step = 1;

  function head(title, text, kids = []) {
    const h = el("h1", { tabIndex: -1 }, title);
    page.replaceChildren(
      el("div", { className: "haut" }, el("b", {}, t(`Étape ${step} sur 3`, `Step ${step} of 3`)), canSpeak ? el("button", { type: "button", className: "court", onclick: () => { aloud = true; speak(title + " " + text); } }, t("Écouter", "Listen")) : ""),
      h, el("p", {}, text), ...kids
    );
    window.scrollTo(0, 0);
    if (step > 1) { h.focus(); if (aloud) speak(title + " " + text); }
  }
  const go = (l, n) => { step = n; [install1, install2, install3][n - 1](l); };
  const notice = (text) => el("p", { className: "avis" }, text);
  const opener = (l, label, main) => el("a", { className: main ? "bouton principal" : "bouton", href: open(l), id: "ouvrir" }, label);
  /** Sans cela, Guidâge ne saurait pas qui l'a installé : au premier lancement, il retrouve le lien copié, puis l'efface. */
  let kept = false;
  const keep = async (l) => { kept = false; kept = useful(l) && await copy(link(l)); };

  function download(l, label, main) {
    return el("a", { className: main ? "bouton principal" : "bouton", href: APK, id: "telecharger", onclick: () => { keep(l); setTimeout(() => go(l, 2), 400); } }, label);
  }

  function install1(l) {
    const get = download(l, t("Télécharger Guidâge", "Download Guidâge"), false);
    head(l.de ? t(`${l.de} t'aide à installer Guidâge`, `${l.de} is helping you install Guidâge`) : t("Installe Guidâge", "Install Guidâge"),
      t("Guidâge te montre où toucher sur ton téléphone. C'est gratuit. Entraîne-toi d'abord sur ce dessin : touche ce qui est entouré.", "Guidâge shows you where to tap on your phone. It's free. Practice on this drawing first: tap what is circled."), [
        l.absent ? notice(t("Guidâge n'est pas encore sur ce téléphone. Installe-le d'abord.", "Guidâge isn't on this phone yet. Install it first.")) : "",
        INSIDE ? notice(t("Si le téléchargement ne démarre pas, touche les trois points en haut, puis « Ouvrir dans le navigateur ».", "If the download doesn't start, tap the three dots at the top, then “Open in browser”.")) : "",
        rehearsal(() => get.classList.add("principal")), get,
        el("p", { className: "petit" }, t("Ton téléphone se méfie des fichiers : ces questions sont normales. N'y réponds oui que pour Guidâge, et seulement depuis cette page.", "Your phone is wary of files: these questions are normal. Say yes only for Guidâge, and only from this page.")),
        opener(l, t("J'ai déjà Guidâge", "I already have Guidâge"), false)
      ]);
  }

  /** « Appli bloquée » : d'abord rassurer et proposer d'attendre. Le reste se fait à deux, et se remet aussitôt. */
  const blocked = (l) => el("details", { id: "bloquee" }, el("summary", {}, t("Un message dit « Appli bloquée »", "A message says “App blocked”")),
    el("p", {}, t("Google bloque ainsi les applications qui peuvent voir l'écran et qui ne viennent pas encore du Play Store. Ce n'est pas un virus, et ton téléphone va bien. Touche le bouton du message, puis arrête-toi là.",
      "This is how Google blocks apps that can see the screen and don't come from the Play Store yet. It isn't a virus, and your phone is fine. Tap the button in the message, then stop there.")),
    el("p", {}, t(`Le plus sûr est d'attendre Guidâge sur le Play Store. Sinon, fais-le avec ${l.de || "un proche"} à côté de toi. Dans le Play Store, touche ta photo en haut à droite, « Play Protect », « Paramètres », et coupe « Analyser les applications avec Play Protect ». Installe Guidâge depuis cette page, puis rallume-le tout de suite : c'est lui qui protège ton téléphone.`,
      `The safest choice is to wait for Guidâge on the Play Store. Otherwise, do it with ${l.de || "someone you trust"} next to you. In the Play Store, tap your photo at the top right, “Play Protect”, “Settings”, and turn off “Scan apps with Play Protect”. Install Guidâge from this page, then turn it back on right away: it is what protects your phone.`)),
    el("p", {}, el("b", {}, t("Ne le fais jamais pour une application que quelqu'un te demande d'installer au téléphone ou par message.", "Never do this for an app that someone asks you to install over the phone or by message."))));

  function install2(l) {
    const who = l.de || t("ton proche", "your loved one");
    head(t("Installe-le", "Install it"), t("Le téléchargement a commencé. Voici ce que tu vas toucher, dans l'ordre :", "The download has started. Here is what you are going to tap, in order:"), [
      el("ol", { id: "ordre" }, ...[t("« Télécharger quand même », si ton téléphone le demande.", "“Download anyway”, if your phone asks."), t("« Ouvrir », quand c'est téléchargé.", "“Open”, once it's downloaded."),
        t("« Paramètres », puis l'interrupteur, puis la flèche de retour.", "“Settings”, then the switch, then the back arrow."), t("« Installer ».", "“Install”."), t("« Ouvrir ». C'est tout !", "“Open”. That's all!")].map((x) => el("li", {}, x))),
      useful(l) ? el("p", { id: "copie" }, kept ? t(`J'ai copié les réglages de ${who} sur ton téléphone. À sa première ouverture, Guidâge les retrouve, puis efface la copie.`, `I copied the settings from ${who} to your phone. The first time it opens, Guidâge finds them, then erases the copy.`)
        : t(`Ensuite, touche « C'est installé » : Guidâge recevra les réglages de ${who}.`, `Then tap “It's installed”: Guidâge will get the settings from ${who}.`)) : "",
      el("button", { type: "button", className: "principal", id: "installe", onclick: () => go(l, 3) }, t("C'est installé", "It's installed")),
      el("details", { id: "autre" }, el("summary", {}, t("Je ne vois pas cela", "I don't see that")),
        el("p", {}, t("« Ouvrir » a disparu ? Ouvre l'application « Fichiers » ou « Mes fichiers », puis « Téléchargements », et touche « Guidage ».", "“Open” is gone? Open the “Files” or “My Files” app, then “Downloads”, and tap “Guidage”.")),
        el("p", {}, t("Play Protect affiche un avertissement ? Touche « Plus de détails », puis « Installer quand même ».", "Play Protect shows a warning? Tap “More details”, then “Install anyway”.")),
        download(l, t("Télécharger de nouveau", "Download again"), false)),
      blocked(l)
    ]);
  }

  function install3(l) {
    head(t("Ouvre Guidâge", "Open Guidâge"), useful(l) ? t("Touche ce bouton. Guidâge te montre les réglages préparés pour toi : il ne te reste qu'à dire oui.", "Tap this button. Guidâge shows you the settings prepared for you: all you have to do is say yes.")
      : t("Touche ce bouton : Guidâge s'ouvre et t'accompagne.", "Tap this button: Guidâge opens and guides you."), [
      opener(l, t("Ouvrir Guidâge", "Open Guidâge"), true),
      el("button", { type: "button", onclick: () => go(l, 2) }, t("Revenir en arrière", "Go back"))
    ]);
  }

  // ------------------------------------------------------------------ le proche

  /** Le partage du téléphone ou, sur un ordinateur, une copie. */
  function sender(text, out) {
    const show = async () => out.replaceChildren(el("p", { className: "avis" }, (await copy(text)) ? t("C'est copié. Colle-le dans un message pour ton proche :", "Copied. Paste it into a message for your loved one:") : t("Copie ce texte dans un message pour ton proche :", "Copy this text into a message for your loved one:")),
      el("textarea", { rows: 5, readOnly: true, value: text }));
    if (navigator.share) navigator.share({ text }).catch((e) => { if (e.name !== "AbortError") show(); });
    else show();
  }

  function helper() {
    const text = (id, label, hint = "", max = 160) => [el("label", { htmlFor: id }, label), el("input", { type: "text", id, placeholder: hint, maxLength: max, autocomplete: "off" })];
    const box = (id, label) => el("label", { className: "choix" }, el("input", { type: "checkbox", id, checked: true }), label);
    const of = (id) => document.getElementById(id);
    const sent = el("div", { id: "lien" }); sent.setAttribute("aria-live", "polite");
    const told = el("div", { id: "message" }); told.setAttribute("aria-live", "polite");
    const photo = t("envoyer une photo sur WhatsApp", "send a photo on WhatsApp");
    page.replaceChildren(
      el("h1", {}, t("Aide un proche, même de loin", "Help a loved one, even from afar")),
      el("p", { className: "slogan" }, t("Installe-le une fois. Il leur montre mille fois.", "Install it once. It shows them a thousand times.")),
      el("p", {}, t("Réexpliquer sans cesse les mêmes gestes à tes parents et à tes grands-parents prend du temps, surtout quand tu es loin. Guidâge leur montre où toucher, à ta place. D'ici, prépare le téléphone Android d'un proche, ou montre-lui un geste.",
        "Explaining the same phone steps to your parents and grandparents, again and again, takes time, especially when you are far away. Guidâge shows them where to tap, in your place. From here, set up a loved one's Android phone, or show them how to do something.")),
      el("section", { className: "carte" }, el("h2", {}, t("Préparer son téléphone", "Set up their phone")), el("p", {}, t("Il reçoit un lien. La page l'aide à installer Guidâge, et les réglages sont déjà faits : il n'a plus qu'à dire oui.", "They receive a link. The page helps them install Guidâge, and the settings are already done: all they have to do is say yes.")),
        ...text("de", t("Ton prénom, pour qu'il te reconnaisse", "Your first name, so they recognize you"), "", 40),
        el("label", { htmlFor: "langue_proche" }, t("Sa langue", "Their language")),
        el("select", { id: "langue_proche" }, el("option", { value: "" }, t("Celle de son téléphone", "The one on their phone")), el("option", { value: "fr" }, "Français"), el("option", { value: "en" }, "English")),
        box("lettres", t("De grandes lettres", "Large letters")), box("voix", t("Les consignes lues à voix haute", "Instructions read aloud")), box("aide", t("Je pourrai lui montrer des gestes à distance", "I'll be able to show them things from afar")),
        AI ? box("ia", t("L'IA, pour répondre à toutes ses questions", "The AI, to answer all their questions")) : "",
        ...text("pas", t("Un geste à lui montrer dès le début, si tu veux", "Something to show them right away, if you like"), photo),
        el("details", { hidden: AI }, el("summary", {}, t("Lui prêter une clé Gemini, l'IA de Google", "Lend them a key for Gemini, Google's AI")),
          el("p", {}, t("Guidâge répondra alors à toutes ses questions. La clé sera écrite dans le lien : envoie-le seulement à cette personne. Elle sera aussi copiée sur son téléphone, le temps d'installer Guidâge. Ses questions compteront dans ta limite gratuite, et tu pourras les voir.",
            "Guidâge will then answer all their questions. The key will be written in the link: send it only to this person. It will also be copied to their phone while Guidâge is being installed. Their questions will count toward your free limit, and you will be able to see them.")),
          el("label", { htmlFor: "cle" }, t("Ta clé Gemini", "Your Gemini key")), el("input", { type: "password", id: "cle", maxLength: 300, autocomplete: "off" })),
        el("button", { type: "button", className: "principal", id: "envoyer", onclick: () => {
          const key = of("cle").value.replace(/\s/g, "");
          const l = { de: clean(of("de").value, 40), langue: of("langue_proche").value, lettres: of("lettres").checked, voix: of("voix").checked, aide: of("aide").checked, ia: AI && of("ia").checked, cle: key, pas: clean(of("pas").value, 160) };
          if (key && !KEY.test(key)) { sent.replaceChildren(notice(t("Cette clé n'est pas entière. Copie-la de nouveau, ou vide le champ.", "This key isn't complete. Copy it again, or empty the box."))); return; }
          if (!useful(l)) { sent.replaceChildren(notice(t("Choisis au moins un réglage.", "Choose at least one setting."))); return; }
          // Écrit dans la langue de celui qui va le lire
          sender((l.langue ? l.langue === "en" : ENGLISH) ? `This is Guidâge, the app that shows where to tap on the phone. Open this link on your phone and let it guide you: ${link(l)}`
            : `Voici Guidâge, l'application qui montre où toucher sur le téléphone. Ouvre ce lien depuis ton téléphone et laisse-toi guider : ${link(l)}`, sent);
        } }, t("Envoyer le lien", "Send the link")), sent),
      el("section", { className: "carte" }, el("h2", {}, t("Lui montrer un geste", "Show them how to do something")),
        el("p", {}, t("Il a déjà Guidâge ? Écris ce qu'il veut faire. Envoie-lui le message par SMS, WhatsApp ou une autre messagerie : son Guidâge lui montre où toucher.", "Do they already have Guidâge? Type what they want to do. Send them the message by text, WhatsApp or another messaging app: their Guidâge shows them where to tap.")),
        ...text("geste", t("Que veut-il faire ?", "What do they want to do?"), photo),
        el("button", { type: "button", id: "preparer", onclick: () => {
          const goal = clean(of("geste").value, 160).replace(/[.?!\s]+$/, "");
          if (!goal) { told.replaceChildren(notice(t("Écris d'abord ce qu'il veut faire.", "First type what they want to do."))); return; }
          sender(t("Guidâge : ", "Guidâge: ") + goal, told);
        } }, t("Préparer le message", "Prepare the message")), told,
        el("p", { className: "petit" }, t("Il faut que « Un proche peut me montrer un geste » soit activé dans ses paramètres. Le lien ci-dessus le fait.", "“A loved one can show me how” must be turned on in their settings. The link above does it."))),
      ANDROID ? el("section", { className: "carte" }, el("h2", {}, t("Pour toi aussi ?", "For you too?")), el("a", { className: "bouton", href: "#installer=1", id: "pour_moi" }, t("Installer Guidâge ici", "Install Guidâge here"))) : ""
    );
  }

  /** Un lien d'installation ouvert sur un iPhone ou un ordinateur. */
  function elsewhere() {
    page.replaceChildren(el("h1", {}, t("Ouvre ce lien sur un téléphone Android", "Open this link on an Android phone")), el("p", {}, t("Guidâge marche sur les téléphones Android, pas sur celui-ci. Si tu prépares le téléphone d'un proche, envoie-lui ce lien.", "Guidâge works on Android phones, not on this one. If you are setting up a loved one's phone, send them this link.")),
      el("a", { className: "bouton", href: "#" }, t("Préparer un autre lien", "Prepare another link")));
  }

  /** La même page dans l'autre langue. Un lien qui règle la langue de Guidâge suit ce choix. */
  function other() {
    const to = t("en", "fr");
    document.getElementById("langue").href = where(to) + location.hash.replace(/(^#|&)langue=\w*/, "$1langue=" + to);
  }

  function render() {
    const l = read();
    other();
    document.documentElement.classList.toggle("grandes", l.lettres);
    aloud = l.voix;
    step = 1;
    if (!useful(l) && !l.installer) helper(); else if (!ANDROID) elsewhere(); else install1(l);
  }

  document.getElementById("pied").append(
    el("p", {}, t("Guidâge est gratuit et sans publicité. Cette page ne garde rien et n'envoie rien : tout est écrit dans le lien.", "Guidâge is free and has no ads. This page keeps nothing and sends nothing: everything is written in the link.")),
    el("p", {}, el("a", { href: "https://github.com/roginsquat290/guidage" }, t("Le code est public", "The code is public")), " · ", el("a", { href: "https://github.com/roginsquat290/guidage/blob/main/docs/CONFIDENTIALITE.md" + t("", "#privacy-policy-of-guidâge-short-version") }, t("Vie privée", "Privacy"))));
  addEventListener("hashchange", render);
  render();
})();
