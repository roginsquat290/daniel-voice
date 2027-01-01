"use strict";
/*
 * La page d'aide de Guidoigt. Avec un lien préparé par un proche (#de=Claire&lettres=1…), elle installe l'application et lui passe les
 * réglages ; sans rien après l'adresse, elle prépare ce lien depuis n'importe quel téléphone ou ordinateur. Aucun serveur : tout est dans
 * le lien, lu par HelpLink.kt dans l'application. Ce qui vient du lien n'est jamais écrit que comme du texte.
 */
(() => {
  const APK = "https://raw.githubusercontent.com/roginsquat290/guidoigt/updates/Guidoigt.apk";
  const APP = "com.daniel.voice";
  const HERE = location.origin + location.pathname;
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
  const tidy = (t) => t.replace(/« /g, "«\u00a0").replace(/ ([»:?!])/g, "\u00a0$1");

  // ------------------------------------------------------------------ le lien

  const clean = (v, max) => (v || "").replace(/[\u0000-\u001f\u007f-\u009f]/g, " ").replace(/\s+/g, " ").trim().slice(0, max).trim();
  const KEY = /^[A-Za-z0-9_.\-]{20,200}$/;

  function read() {
    const q = new URLSearchParams(location.hash.slice(1));
    const on = (k) => q.get(k) === "1";
    const cle = clean(q.get("cle"), 300);
    return { de: clean(q.get("de"), 40), lettres: on("lettres"), voix: on("voix"), aide: on("aide"), ia: on("ia"), cle: KEY.test(cle) ? cle : "", pas: clean(q.get("pas"), 160), installer: on("installer"), absent: on("absent") };
  }
  const useful = (l) => Boolean(l.lettres || l.voix || l.aide || l.ia || l.cle || l.pas);
  const query = (l) => [["de", l.de], ["lettres", l.lettres && "1"], ["voix", l.voix && "1"], ["aide", l.aide && "1"], ["ia", l.ia && "1"], ["cle", l.cle], ["pas", l.pas]]
    .filter(([, v]) => v).map(([k, v]) => k + "=" + encodeURIComponent(v).replace(/[!'()*]/g, (c) => "%" + c.charCodeAt(0).toString(16).toUpperCase())).join("&");
  const link = (l) => HERE + "#" + query(l);
  /** Ouvre Guidoigt avec ces réglages. S'il n'est pas installé, le navigateur revient ici. */
  const open = (l) => "intent://aide?" + (query(l) || "ouvrir=1") + "#Intent;scheme=guidoigt;package=" + APP +
    ";S.browser_fallback_url=" + encodeURIComponent(HERE + "#" + (useful(l) ? query(l) : "installer=1") + "&absent=1") + ";end";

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
    u.lang = "fr-FR"; u.rate = 0.95;
    speechSynthesis.speak(u);
  }

  // ------------------------------------------------------------------ s'entraîner sur un dessin

  const hit = (text, kind = "choix") => ({ text, kind, hit: true });
  const no = (text, kind = "choix") => ({ text, kind });
  /** Ce qu'Android affiche, du téléchargement à l'ouverture. Les mots changent un peu d'un téléphone à l'autre. */
  const SCENES = [
    { title: "Télécharger Guidoigt.apk ?", note: "Ce fichier peut être dangereux.", say: "Touche « Télécharger quand même ».", lines: [no("Annuler"), hit("Télécharger quand même")] },
    { title: "Téléchargement terminé", note: "Guidoigt.apk", say: "Touche « Ouvrir ».", lines: [hit("Ouvrir")] },
    { title: "Pour ta sécurité", note: "Ton téléphone n'est pas autorisé à installer des applications de cette source.", say: "Touche « Paramètres ».", lines: [no("Annuler"), hit("Paramètres")] },
    { title: "Installer des applis inconnues", say: "Touche l'interrupteur, puis reviens en arrière.", lines: [hit("Autoriser cette source", "interrupteur")] },
    { title: "Guidoigt", note: "Veux-tu installer cette application ?", say: "Touche « Installer ».", lines: [no("Annuler"), hit("Installer")] },
    { title: "Guidoigt", note: "Application installée.", say: "Touche « Ouvrir ». C'est tout !", lines: [no("OK"), hit("Ouvrir")] }
  ];

  function rehearsal(onDone) {
    let at = 0;
    const bubble = el("p", { className: "bulle" }); bubble.setAttribute("aria-live", "polite");
    const screen = el("div", { className: "dessin" });
    function draw(say) {
      const s = SCENES[at];
      bubble.className = s ? "bulle" : "bulle fini";
      bubble.textContent = tidy(s ? `${at + 1} sur ${SCENES.length}. ${s.say}` : "Bravo ! Maintenant, fais la même chose pour de vrai.");
      screen.replaceChildren(...(s ? [el("strong", {}, s.title), s.note ? el("p", {}, s.note) : "", ...s.lines.map((l) =>
        l.hit ? el("button", { type: "button", className: l.kind, onclick: () => { at++; draw(true); if (at === SCENES.length) onDone(); } }, l.text) : el("span", { className: l.kind }, l.text))].filter(Boolean)
        : [el("div", { className: "coche" }, "✓")]));
      if (say && aloud) speak(bubble.textContent);
    }
    draw(false);
    return el("section", { className: "essai" }, bubble, screen, el("p", { className: "petit" }, "C'est un dessin pour t'entraîner. Rien ne change sur ton téléphone."));
  }

  // ------------------------------------------------------------------ la personne aidée

  let step = 1;

  function head(title, text, kids = []) {
    const h = el("h1", { tabIndex: -1 }, title);
    page.replaceChildren(
      el("div", { className: "haut" }, el("b", {}, `Étape ${step} sur 3`), canSpeak ? el("button", { type: "button", className: "court", onclick: () => { aloud = true; speak(title + " " + text); } }, "Écouter") : ""),
      h, el("p", {}, text), ...kids
    );
    window.scrollTo(0, 0);
    if (step > 1) { h.focus(); if (aloud) speak(title + " " + text); }
  }
  const go = (l, n) => { step = n; [install1, install2, install3][n - 1](l); };
  const notice = (text) => el("p", { className: "avis" }, text);
  const opener = (l, label, main) => el("a", { className: main ? "bouton principal" : "bouton", href: open(l), id: "ouvrir" }, label);
  /** Sans cela, Guidoigt ne saurait pas qui l'a installé : au premier lancement, il retrouve le lien copié, puis l'efface. */
  let kept = false;
  const keep = async (l) => { kept = false; kept = useful(l) && await copy(link(l)); };

  function download(l, label, main) {
    return el("a", { className: main ? "bouton principal" : "bouton", href: APK, id: "telecharger", onclick: () => { keep(l); setTimeout(() => go(l, 2), 400); } }, label);
  }

  function install1(l) {
    const get = download(l, "Télécharger Guidoigt", false);
    head(l.de ? `${l.de} t'aide à installer Guidoigt` : "Installe Guidoigt",
      "Guidoigt te montre où toucher sur ton téléphone. C'est gratuit. Entraîne-toi d'abord sur ce dessin : touche ce qui est entouré.", [
        l.absent ? notice("Guidoigt n'est pas encore sur ce téléphone. Installe-le d'abord.") : "",
        INSIDE ? notice("Si le téléchargement ne démarre pas, touche les trois points en haut, puis « Ouvrir dans le navigateur ».") : "",
        rehearsal(() => get.classList.add("principal")), get,
        el("p", { className: "petit" }, "Ton téléphone se méfie des fichiers : ces questions sont normales. N'y réponds oui que pour Guidoigt, et seulement depuis cette page."),
        opener(l, "J'ai déjà Guidoigt", false)
      ]);
  }

  function install2(l) {
    head("Installe-le", "Le téléchargement a commencé. Voici ce que tu vas toucher, dans l'ordre :", [
      el("ol", { id: "ordre" }, ...["« Télécharger quand même », si ton téléphone le demande.", "« Ouvrir », quand c'est téléchargé.", "« Paramètres », puis l'interrupteur, puis la flèche de retour.", "« Installer ».", "« Ouvrir ». C'est tout !"].map((x) => el("li", {}, x))),
      useful(l) ? el("p", { id: "copie" }, kept ? `J'ai copié les réglages de ${l.de || "ton proche"} sur ton téléphone. À sa première ouverture, Guidoigt les retrouve, puis efface la copie.`
        : `Ensuite, touche « C'est installé » : Guidoigt recevra les réglages de ${l.de || "ton proche"}.`) : "",
      el("button", { type: "button", className: "principal", id: "installe", onclick: () => go(l, 3) }, "C'est installé"),
      el("details", {}, el("summary", {}, "Je ne vois pas cela"),
        el("p", {}, "« Ouvrir » a disparu ? Ouvre l'application « Fichiers » ou « Mes fichiers », puis « Téléchargements », et touche « Guidoigt »."),
        el("p", {}, "Play Protect affiche un avertissement ? Touche « Plus de détails », puis « Installer quand même »."),
        download(l, "Télécharger de nouveau", false))
    ]);
  }

  function install3(l) {
    head("Ouvre Guidoigt", useful(l) ? "Touche ce bouton. Guidoigt te montre les réglages préparés pour toi : il ne te reste qu'à dire oui." : "Touche ce bouton : Guidoigt s'ouvre et t'accompagne.", [
      opener(l, "Ouvrir Guidoigt", true),
      el("button", { type: "button", onclick: () => go(l, 2) }, "Revenir en arrière")
    ]);
  }

  // ------------------------------------------------------------------ le proche

  /** Le partage du téléphone ou, sur un ordinateur, une copie. */
  function sender(text, out) {
    const show = async () => out.replaceChildren(el("p", { className: "avis" }, (await copy(text)) ? "C'est copié. Colle-le dans un message pour ton proche :" : "Copie ce texte dans un message pour ton proche :"), el("textarea", { rows: 5, readOnly: true, value: text }));
    if (navigator.share) navigator.share({ text }).catch((e) => { if (e.name !== "AbortError") show(); });
    else show();
  }

  function helper() {
    const text = (id, label, hint = "", max = 160) => [el("label", { htmlFor: id }, label), el("input", { type: "text", id, placeholder: hint, maxLength: max, autocomplete: "off" })];
    const box = (id, label) => el("label", { className: "choix" }, el("input", { type: "checkbox", id, checked: true }), label);
    const of = (id) => document.getElementById(id);
    const sent = el("div", { id: "lien" }); sent.setAttribute("aria-live", "polite");
    const told = el("div", { id: "message" }); told.setAttribute("aria-live", "polite");
    page.replaceChildren(
      el("h1", {}, "Aide un proche, même de loin"),
      el("p", { className: "slogan" }, "Installe-le une fois. Il leur montre mille fois."),
      el("p", {}, "Tes grands-parents te demandent souvent comment faire ? Guidoigt leur montre où toucher, à ta place. D'ici, prépare le téléphone Android d'un proche, ou montre-lui un geste."),
      el("section", { className: "carte" }, el("h2", {}, "Préparer son téléphone"), el("p", {}, "Il reçoit un lien. La page l'aide à installer Guidoigt, et les réglages sont déjà faits : il n'a plus qu'à dire oui."),
        ...text("de", "Ton prénom, pour qu'il te reconnaisse", "", 40), box("lettres", "De grandes lettres"), box("voix", "Les consignes lues à voix haute"), box("aide", "Je pourrai lui montrer des gestes à distance"), AI ? box("ia", "L'IA, pour répondre à toutes ses questions") : "",
        ...text("pas", "Un geste à lui montrer dès le début, si tu veux", "envoyer une photo sur WhatsApp"),
        el("details", { hidden: AI }, el("summary", {}, "Lui prêter une clé Gemini, l'IA de Google"),
          el("p", {}, "Guidoigt répondra alors à toutes ses questions. La clé sera écrite dans le lien : envoie-le seulement à cette personne. Elle sera aussi copiée sur son téléphone, le temps d'installer Guidoigt. Ses questions compteront dans ta limite gratuite, et tu pourras les voir."),
          el("label", { htmlFor: "cle" }, "Ta clé Gemini"), el("input", { type: "password", id: "cle", maxLength: 300, autocomplete: "off" })),
        el("button", { type: "button", className: "principal", id: "envoyer", onclick: () => {
          const key = of("cle").value.replace(/\s/g, "");
          const l = { de: clean(of("de").value, 40), lettres: of("lettres").checked, voix: of("voix").checked, aide: of("aide").checked, ia: AI && of("ia").checked, cle: key, pas: clean(of("pas").value, 160) };
          if (key && !KEY.test(key)) { sent.replaceChildren(notice("Cette clé n'est pas entière. Copie-la de nouveau, ou vide le champ.")); return; }
          if (!useful(l)) { sent.replaceChildren(notice("Choisis au moins un réglage.")); return; }
          sender(`Voici Guidoigt, l'application qui montre où toucher sur le téléphone. Ouvre ce lien depuis ton téléphone et laisse-toi guider : ${link(l)}`, sent);
        } }, "Envoyer le lien"), sent),
      el("section", { className: "carte" }, el("h2", {}, "Lui montrer un geste"),
        el("p", {}, "Il a déjà Guidoigt ? Écris ce qu'il veut faire. Envoie-lui le message par SMS, WhatsApp ou une autre messagerie : son Guidoigt lui montre où toucher."),
        ...text("geste", "Que veut-il faire ?", "envoyer une photo sur WhatsApp"),
        el("button", { type: "button", id: "preparer", onclick: () => {
          const goal = clean(of("geste").value, 160).replace(/[.?!\s]+$/, "");
          if (!goal) { told.replaceChildren(notice("Écris d'abord ce qu'il veut faire.")); return; }
          sender("Guidoigt : " + goal, told);
        } }, "Préparer le message"), told,
        el("p", { className: "petit" }, "Il faut que « Un proche peut me montrer un geste » soit activé dans ses paramètres. Le lien ci-dessus le fait.")),
      ANDROID ? el("section", { className: "carte" }, el("h2", {}, "Pour toi aussi ?"), el("a", { className: "bouton", href: "#installer=1", id: "pour_moi" }, "Installer Guidoigt ici")) : ""
    );
  }

  /** Un lien d'installation ouvert sur un iPhone ou un ordinateur. */
  function elsewhere() {
    page.replaceChildren(el("h1", {}, "Ouvre ce lien sur un téléphone Android"), el("p", {}, "Guidoigt marche sur les téléphones Android, pas sur celui-ci. Si tu prépares le téléphone d'un proche, envoie-lui ce lien."),
      el("a", { className: "bouton", href: "#" }, "Préparer un autre lien"));
  }

  function render() {
    const l = read();
    document.documentElement.classList.toggle("grandes", l.lettres);
    aloud = l.voix;
    step = 1;
    if (!useful(l) && !l.installer) helper(); else if (!ANDROID) elsewhere(); else install1(l);
  }

  document.getElementById("pied").append(
    el("p", {}, "Guidoigt est gratuit et sans publicité. Cette page ne garde rien et n'envoie rien : tout est écrit dans le lien."),
    el("p", {}, el("a", { href: "https://github.com/roginsquat290/guidoigt" }, "Le code est public"), " · ", el("a", { href: "https://github.com/roginsquat290/guidoigt/blob/main/docs/CONFIDENTIALITE.md" }, "Vie privée")));
  addEventListener("hashchange", render);
  render();
})();
