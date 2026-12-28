#!/usr/bin/env node
/*
 * Refait toutes les images de la documentation de Daniel (README.md et docs/).
 *
 *   node docs/images/source/generer.mjs --captures DOSSIER [--sortie DOSSIER] [--seulement nom,nom]
 *
 *   --captures   écrans produits par DocCapturesTest (commande dans docs/DEVELOPPEMENT.md)
 *   --sortie     où écrire les PNG (par défaut : docs/images)
 *   --seulement  ne refaire que ces images
 *
 * Il faut Node et Playwright (Chromium). Avec pngquant, les images sont trois fois plus légères.
 * Les écrans sont les vrais ; ce qui les entoure (courrier, conversation, menu) est inventé et dessiné ici, sans marque.
 */
import { spawnSync } from "node:child_process";
import { existsSync, mkdirSync, writeFileSync } from "node:fs";
import { dirname, join, resolve } from "node:path";
import { fileURLToPath } from "node:url";
import { parseArgs } from "node:util";
import { barres, chromium, COULEUR, donnees, heure, icone, marque, ondes, STYLE, taille } from "./commun.mjs";

const ICI = dirname(fileURLToPath(import.meta.url));
const { values: options } = parseArgs({ options: { captures: { type: "string" }, sortie: { type: "string" }, seulement: { type: "string" } } });
if (!options.captures) { console.error("Usage : node generer.mjs --captures DOSSIER [--sortie DOSSIER] [--seulement nom,nom]"); process.exit(1); }
const CAPTURES = resolve(options.captures);
const SORTIE = resolve(options.sortie || join(ICI, ".."));
mkdirSync(join(SORTIE, "ecrans"), { recursive: true });

const capture = (nom) => {
  const f = join(CAPTURES, `${nom}.png`);
  if (!existsSync(f)) throw new Error(`Il manque ${nom}.png dans ${CAPTURES} : relancer DocCapturesTest`);
  return f;
};
const image = (nom, style = "", classe = "") => `<img class="${classe}" src="${donnees(capture(nom))}" style="${style}">`;

// ---------------------------------------------------------------- le téléphone et ce qu'il montre

const L = 1600;
/** Largeur d'un écran en dp, comme les captures (3 points par dp). */
const DP = 411;

const STYLE_SCENE = `
  body { background: transparent; }
  .scene { position: relative; overflow: hidden; width: ${L}px; border-radius: 44px;
       background: linear-gradient(112deg, #5353F0 0%, #5560F4 34%, #3F86F4 72%, #22D3EE 118%); }
  .telephone { position: absolute; border-radius: 74px; background: #0A0C22; padding: 13px;
       box-shadow: 0 0 0 2.5px rgba(255,255,255,.30), 0 40px 100px rgba(8,10,40,.45); }
  .ecran { position: relative; width: 100%; height: 100%; border-radius: 62px; overflow: hidden; background: ${COULEUR.fond}; }
  .corps { position: absolute; left: 0; top: 0; width: ${DP}px; transform-origin: 0 0; }
  .corps > img { width: ${DP}px; }
  .etat { position: relative; z-index: 1; height: 32px; padding: 9px 24px 0; display: flex; align-items: center; gap: 5px; font-size: 14px; font-weight: 500; }
  .etat i { flex: 1; } .etat svg { width: 15px; height: 15px; }

  .dit { position: absolute; background: #fff; color: ${COULEUR.nuit}; font-weight: 500; line-height: 1.16; letter-spacing: -.005em; border-radius: 46px; border-bottom-left-radius: 10px;
       padding: 34px 48px 38px; box-shadow: 0 24px 60px rgba(8,10,40,.28); }
  .autre { position: absolute; background: rgba(255,255,255,.16); color: #fff; font-weight: 500; border-radius: 40px; border-bottom-left-radius: 10px; padding: 26px 42px 30px;
       box-shadow: inset 0 0 0 2px rgba(255,255,255,.22); }
  .grand { position: absolute; border-radius: 40px; background: ${COULEUR.nuit}; box-shadow: 0 0 0 2.5px rgba(255,255,255,.26), 0 34px 90px rgba(4,6,26,.55); }
  .pointe { position: absolute; border: 24px solid transparent; border-top-color: ${COULEUR.cyan}; border-bottom: 0; z-index: 1; }
  .flotte { position: absolute; filter: drop-shadow(0 0 1.5px rgba(255,255,255,.7)) drop-shadow(0 22px 44px rgba(4,6,26,.6)); }
  .disque { position: absolute; border-radius: 50%; background: ${COULEUR.nuit}; display: grid; place-items: center; box-shadow: 0 0 0 11px rgba(255,255,255,.14), 0 20px 56px rgba(8,10,40,.4); }
  .disque svg { width: 70%; height: 70%; }

  .appli { width: ${DP}px; height: 900px; background: #EEF0F8; color: #1B1E3C; font-size: 17px; display: flex; flex-direction: column; }
  .appli header { height: 60px; background: #fff; display: flex; align-items: center; gap: 12px; padding: 0 18px; font-weight: 500; font-size: 19px; }
  .appli header svg { width: 24px; } .appli header span { flex: 1; }
  .appli header b { width: 38px; height: 38px; border-radius: 50%; background: #C9CFE4; display: grid; place-items: center; font-weight: 500; font-size: 18px; }
  .appli p { align-self: flex-start; max-width: 300px; margin: 14px 16px 0; padding: 11px 16px; border-radius: 20px; background: #fff; line-height: 1.25; }
  .appli p.moi { align-self: flex-end; background: #D3DAEE; }
  .appli p u { color: #3B4BE0; }

  .feuille { position: absolute; background: #FDFDFB; color: #20243F; box-shadow: 0 26px 70px rgba(8,10,40,.38); border-radius: 6px; transform-origin: 0 0; }
  .feuille h3 { font-weight: 600; } .feuille i { display: block; background: #D5D8E4; border-radius: 6px; }

  .appel { width: ${DP}px; height: 900px; margin-top: -32px; background: linear-gradient(180deg, #232A7C, #0E1133 72%); display: flex; flex-direction: column; align-items: center; padding-top: 112px; }
  .appel b { width: 132px; height: 132px; border-radius: 50%; background: linear-gradient(135deg, #7C6CF8, #22D3EE); display: grid; place-items: center; font-size: 62px; font-weight: 500; }
  .appel strong { margin-top: 24px; font-size: 40px; font-weight: 500; } .appel em { margin-top: 6px; font-style: normal; font-size: 19px; color: ${COULEUR.lilas}; }
  .appel div { margin-top: 150px; display: flex; gap: 34px; }
  .appel span { width: 74px; height: 74px; border-radius: 50%; background: rgba(255,255,255,.13); display: grid; place-items: center; } .appel span svg { width: 32px; }
  .appel span.fin { background: #EF4444; } .appel span.fin svg { transform: rotate(135deg); }

  .etape { position: absolute; top: 60px; width: 468px; height: 520px; border-radius: 44px; background: ${COULEUR.nuit}; box-shadow: 0 0 0 2.5px rgba(255,255,255,.2), 0 24px 60px rgba(8,10,40,.35); }
  .etape b { position: absolute; left: 34px; top: 32px; width: 84px; height: 84px; border-radius: 50%; background: #fff; color: #4A4AE0; display: grid; place-items: center; font-size: 54px; font-weight: 600; }
  .etape .dessus { position: absolute; left: 0; right: 0; top: 110px; height: 260px; display: grid; place-items: center; align-content: center; }
  .etape strong { position: absolute; left: 0; right: 0; bottom: 44px; text-align: center; font-size: 62px; font-weight: 600; letter-spacing: -.01em; }
  .tuile { width: 188px; height: 188px; border-radius: 48px; background: linear-gradient(135deg, #5B5BF7, #22D3EE); display: grid; place-items: center; } .tuile svg { width: 112px; }
  .oui { position: absolute; left: 270px; top: 178px; width: 118px; height: 66px; border-radius: 33px; background: #34D399; box-shadow: 0 0 0 8px ${COULEUR.nuit}; } .oui i { position: absolute; right: 8px; top: 8px; width: 50px; height: 50px; border-radius: 50%; background: #fff; }
  .ondes { display: flex; gap: 14px; align-items: center; } .ondes i { width: 14px; border-radius: 7px; background: ${COULEUR.cyan}; }

  .zone { position: absolute; top: 60px; height: 720px; border-radius: 44px; padding: 42px 40px; background: ${COULEUR.nuit}; box-shadow: 0 24px 60px rgba(8,10,40,.35); }
  .zone.clair { background: rgba(255,255,255,.95); color: ${COULEUR.nuit}; }
  .zone h2 { display: flex; align-items: center; gap: 20px; font-size: 52px; font-weight: 600; letter-spacing: -.01em; margin-bottom: 18px; } .zone h2 svg { width: 62px; color: ${COULEUR.cyan}; } .zone.clair h2 svg { color: ${COULEUR.indigo}; }
  .ligne { display: flex; gap: 26px; margin-top: 36px; } .ligne > svg { flex: none; width: 54px; height: 54px; margin-top: 4px; color: ${COULEUR.cyan}; } .zone.clair .ligne > svg { color: ${COULEUR.indigo}; }
  .ligne p { font-size: 45px; font-weight: 500; line-height: 1.12; } .ligne small { display: block; margin-top: 8px; font-size: 36px; font-weight: 400; line-height: 1.18; color: ${COULEUR.lilas}; } .zone.clair small { color: #4A4F78; }

  .pied { position: absolute; left: 60px; right: 60px; bottom: 54px; height: 142px; border-radius: 44px; display: grid; place-items: center; font-size: 56px; font-weight: 600; background: rgba(255,255,255,.17); box-shadow: inset 0 0 0 2px rgba(255,255,255,.28); }

  .cas { position: absolute; left: 60px; right: 60px; height: 212px; display: flex; align-items: center; gap: 22px; } .cas > svg { flex: none; width: 88px; }
  .cas .si, .cas .alors { height: 100%; border-radius: 40px; display: flex; align-items: center; font-size: 50px; line-height: 1.14; font-weight: 500; }
  .cas .si { width: 690px; background: #fff; color: ${COULEUR.nuit}; gap: 30px; padding: 0 38px; } .cas .si svg { flex: none; width: 76px; color: ${COULEUR.indigo}; }
  .cas .alors { flex: 1; background: ${COULEUR.nuit}; padding: 0 44px; }

  .joindre { background: #fff; display: flex; justify-content: space-around; padding: 18px 8px 24px; color: #1B1E3C; }
  .joindre div { width: 96px; display: flex; flex-direction: column; align-items: center; gap: 6px; font-weight: 500; font-size: 17px; position: relative; }
  .joindre svg { width: 66px; height: 66px; padding: 18px; border-radius: 50%; background: #E3E6F2; color: #3A4068; }
  .vise::after { content: ""; position: absolute; inset: -9px; border: 4px solid ${COULEUR.cyan}; border-radius: 16px; background: rgba(34,211,238,.20); }

  .visage { position: absolute; top: 54px; width: 292px; text-align: center; } .visage img { margin: 0 auto; } .visage p { margin-top: 30px; font-size: 48px; font-weight: 500; white-space: nowrap; }
`;

/** Un téléphone dont l'écran fait [l] points de large, posé en (x, y) ; [contenu] est écrit en dp. */
const telephone = ({ x, y, l = 600, h, contenu, clair = false, fond = "", dessus = "" }) => {
  const k = l / DP;
  return `<div class="telephone" style="left:${x - 13}px;top:${y}px;width:${l + 26}px;height:${h}px"><div class="ecran" style="${clair ? "background:#fff" : ""}">${fond}
    <div class="corps" style="transform:scale(${k})">${heure(clair ? "#1B1E3C" : "#fff")}${contenu}</div>${dessus}</div></div>`;
};

/** Ce que dit la personne. */
const dit = (texte, x, y, taillePolice = 62, l = 0) => `<div class="dit" style="left:${x}px;top:${y}px;font-size:${taillePolice}px;${l ? `width:${l}px` : ""}">${texte}</div>`;
const autre = (texte, x, y, taillePolice = 48) => `<div class="autre" style="left:${x}px;top:${y}px;font-size:${taillePolice}px">${texte}</div>`;

/** Un vrai morceau de l'écran, en grand. */
const grand = (nom, x, y, l, rayon) => {
  const t = taille(capture(nom)), h = (l * t.h) / t.l;
  return `<div class="grand" style="left:${x}px;top:${y}px;width:${l}px;height:${h}px;border-radius:${rayon}px">${image(nom, `width:${l}px;border-radius:${rayon}px`)}</div>`;
};
/** La vraie bulle, avec ce qu'elle affiche. Elle est un peu transparente : posée trois fois, elle ne laisse plus voir le texte de derrière. */
const bulle = (nom, x, y, zoom) => {
  const l = (taille(capture(nom)).l / 3) * zoom;
  return `<div class="flotte" style="left:${x}px;top:${y}px">${[0, 1, 2].map((i) => image(nom, `width:${l}px;${i ? "position:absolute;left:0;top:0" : ""}`)).join("")}</div>`;
};

/** La vraie carte de « Montre-moi comment », de [l] points de large, posée sur [bas] ; sa pointe est tournée vers l'endroit entouré, en [px]. */
const carte = (nom, x, bas, l, px) => {
  const t = taille(capture(nom)), h = (l * t.h) / t.l;
  return `<i class="pointe" style="left:${px - 24}px;top:${bas - 3}px"></i>` + grand(nom, x, bas - h, l, (20 * 3 * l) / t.l);
};

const pageHtml = (contenu) => `<!doctype html><html lang="fr"><meta charset="utf-8"><style>${STYLE}${STYLE_SCENE}</style><body>${contenu}</body></html>`;
const scene = (h, contenu, cx = 1180, cy = h * 0.55) => pageHtml(`<div class="scene" style="height:${h}px">${ondes(L, h, cx, cy, [420, 590, 760, 930, 1100], 2.5)}${contenu}</div>`);

// ---------------------------------------------------------------- décors inventés

const conversation = (nom, lettre, messages) => `<div class="appli"><header>${icone("ic_arrow_back")}<b>${lettre}</b><span>${nom}</span></header>
  ${messages.map(([qui, texte]) => `<p class="${qui}">${texte}</p>`).join("")}</div>`;

/** Une facture d'eau : la société, la ville et les montants n'existent pas. */
const facture = `<div style="width:600px;height:860px;padding:46px 50px">
  <div style="display:flex;align-items:center;gap:16px;color:#2563B8"><svg viewBox="0 0 24 24" width="46" height="46" fill="currentColor"><path d="M12 2 C12 2 5 10 5 15 a7 7 0 0 0 14 0 C19 10 12 2 12 2 z"/></svg>
    <h3 style="font-size:29px;line-height:1.1">Régie des eaux<br>de Valmont</h3></div>
  <h3 style="margin-top:44px;font-size:32px">Votre facture d’eau</h3>
  ${[500, 470, 490, 300].map((w) => `<i style="width:${w}px;height:13px;margin-top:17px"></i>`).join("")}
  <div style="margin-top:38px;border:3px solid #2563B8;border-radius:12px;padding:22px 26px;font-size:25px;line-height:1.55;display:flex;justify-content:space-between"><div>Montant à payer<br>À payer avant le</div><div style="text-align:right;font-weight:600">64,20 €<br>15 janvier 2027</div></div>
  ${[500, 440, 480, 500, 360].map((w) => `<i style="width:${w}px;height:13px;margin-top:17px"></i>`).join("")}
  <div style="display:flex;gap:18px;margin-top:40px">${[150, 150, 164].map((w) => `<i style="width:${w}px;height:74px"></i>`).join("")}</div>
</div>`;

const menu = `<div style="width:600px;height:900px;padding:60px 54px;background:#FBF6EA;color:#4A2C1A;text-align:center">
  <h3 style="font-size:46px;letter-spacing:.04em">MENU DEL GIORNO</h3><i style="width:120px;height:5px;margin:22px auto 34px;background:#B5532E"></i>
  ${[["Minestrone di verdure", "6,50"], ["Tagliatelle ai funghi porcini", "12,00"], ["Orata al forno con patate", "16,50"], ["Tiramisù della casa", "5,50"]].map(([plat, prix]) =>
    `<div style="display:flex;justify-content:space-between;font-size:29px;margin-top:34px;text-align:left"><span>${plat}</span><span style="font-weight:600">${prix}</span></div>`).join("")}
  <div style="margin-top:56px;font-size:22px;opacity:.75">Coperto 2,00 a persona</div></div>`;

const affiche = `<div style="width:600px;height:900px;padding:70px 50px;background:linear-gradient(165deg,#F97316,#DB2777 62%,#7C3AED);color:#fff;text-align:center;border-radius:6px">
  <div style="font-size:30px;letter-spacing:.22em;font-weight:500">SALLE DES FÊTES</div>
  <h3 style="font-size:104px;line-height:.98;margin-top:44px">CONCERT<br>DE JAZZ</h3>
  <svg viewBox="0 0 24 24" width="210" height="210" fill="#fff" style="margin:46px auto 0"><path d="M12 3 V13.55 A4 4 0 1 0 14 17 V7 h4 V3 z"/></svg>
  <div style="margin-top:44px;font-size:48px;font-weight:600;line-height:1.2">Samedi 13 mars<br>20 h</div></div>`;

/** Ce que la caméra voit : [quoi] posé sur une table, agrandi de [k]. */
const vue = (quoi, x, y, k, tourne = 0) => `<div class="plein" style="background:linear-gradient(160deg,#A98B6C,#7E6248)"><div class="feuille" style="left:${x}px;top:${y}px;transform:rotate(${tourne}deg) scale(${k})">${quoi}</div></div>`;

const lignes = (liste) => liste.map(([i, titre, detail]) => `<div class="ligne">${icone(i)}<p>${titre}<small>${detail}</small></p></div>`).join("");

// ---------------------------------------------------------------- les images

/** [nom, hauteur, contenu, largeur si ce n'est pas L] */
const IMAGES = [
  // Présentation : l'emblème, le nom, ce qu'est Daniel, et son accueil
  ["daniel", 860, () => scene(860, `
    <div class="disque" style="left:96px;top:92px;width:196px;height:196px">${marque("daniel-embleme")}</div>
    <div style="position:absolute;left:330px;top:104px;font-size:148px;font-weight:600;letter-spacing:-.015em">Daniel</div>
    <div style="position:absolute;left:96px;top:350px;width:820px;font-size:61px;font-weight:600;line-height:1.15;letter-spacing:-.01em">Le copilote de ton téléphone</div>
    <div style="position:absolute;left:96px;top:442px;width:760px;font-size:50px;font-weight:400;line-height:1.24">Il écoute, voit, agit<br>et veille sur ton Android</div>
    ${telephone({ x: 962, y: 70, l: 540, h: 1200, contenu: image("accueil") })}
    ${bulle("bulle-ecoute", 590, 668, 2.05)}`)],

  // Il écoute : une phrase, et c'est fait
  ["il-ecoute", 900, () => scene(900, `
    ${telephone({ x: 940, y: 80, l: 560, h: 1200, contenu: `<div class="appel"><b>M</b><strong>Marie</strong><em>Appel en cours</em><div><span>${icone("ic_mic")}</span><span>${icone("ic_volume")}</span><span class="fin">${icone("ic_phone")}</span></div></div>` })}
    ${dit("« Daniel, appelle Marie »", 90, 96, 66)}
    ${autre("« Monte le son »", 90, 322)}${autre("« Mets un réveil à 7 heures »", 90, 458)}${autre("« Baisse la luminosité »", 90, 594)}
    ${bulle("bulle-appelle", 730, 640, 2.6)}`)],

  // Il voit : un courrier sous la caméra, expliqué avec des mots simples
  ["il-voit", 900, () => scene(900, `
    ${telephone({ x: 950, y: 66, l: 540, h: 838, contenu: image("camera-vise"), fond: vue(facture, 52, 92, .74, -2) })}
    ${dit("« Daniel, explique<br>ce courrier »", 90, 110, 66)}
    ${grand("courrier-reponse", 90, 446, 880, 56)}`)],

  // Il agit, après accord
  ["il-agit", 900, () => scene(900, `
    ${telephone({ x: 950, y: 66, l: 540, h: 1200, clair: true, contenu: conversation("Paul", "P", [["", "Tu manges avec nous dimanche ?"], ["moi", "Oui, avec plaisir"], ["", "Super ! Tu arrives à quelle heure ?"]]) })}
    ${dit("« Envoie un SMS à Paul : j’arrive<br>à 12 h 30 avec le dessert »", 90, 84, 54)}
    ${grand("question", 90, 372, 880, 46)}`)],

  // Il veille : un message louche
  ["il-veille", 900, () => scene(900, `
    ${telephone({ x: 950, y: 66, l: 540, h: 1200, clair: true, contenu: conversation("Numéro inconnu", "?", [["", "Votre colis est en attente. Réglez 1,95 € de frais avant ce soir : <u>colis-en-attente.example/payer</u>"]]) })}
    ${dit("« Daniel, c’est une arnaque ? »", 90, 78, 58)}
    ${grand("verdict", 90, 268, 880, 50)}`)],

  // Installer : trois gestes
  ["installation", 640, () => scene(640, `
    ${[
      ["1", "Télécharge", `<div class="tuile">${icone("ic_download")}</div>`],
      ["2", "Autorise", `<div class="tuile">${icone("ic_mic")}</div><div class="oui"><i></i></div>`],
      ["3", "Dis « Daniel »", `<div style="display:flex;align-items:center;gap:22px"><div class="ondes">${[46, 92, 60].map((h) => `<i style="height:${h}px"></i>`).join("")}</div>${image("visage-listening", "width:216px")}<div class="ondes">${[60, 92, 46].map((h) => `<i style="height:${h}px"></i>`).join("")}</div></div>`],
    ].map(([n, titre, dessus], i) => `<div class="etape" style="left:${60 + i * 506}px"><b>${n}</b><div class="dessus">${dessus}</div><strong>${titre}</strong></div>`).join("")}`, 800, 320)],

  // Montre-moi comment : il explique, tu fais le geste
  ["montre-moi", 900, () => scene(900, `
    ${telephone({ x: 950, y: 66, l: 540, h: 838, clair: true, contenu: `<div style="height:436px;overflow:hidden">${conversation("Marie", "M", [["", "Tu me montres ton gâteau ?"], ["moi", "Oui, je t’envoie une photo"], ["", "Super, merci !"]])}</div>
      <nav class="joindre"><div class="vise">${icone("ic_camera")}Photo</div><div>${icone("ic_document")}Fichier</div><div>${icone("ic_face")}Contact</div></nav>` })}
    ${dit("« Montre-moi comment<br>envoyer une photo »", 90, 150, 64)}
    ${carte("carte-montre", 470, 672, 690, 1046)}`)],

  // Dépanner : il cherche la cause, puis demande avant de corriger
  ["il-depanne", 900, () => scene(900, `
    ${telephone({ x: 950, y: 66, l: 540, h: 1200, contenu: image("depannage") })}
    ${dit("« Je n’entends pas<br>mes appels »", 90, 150, 66)}
    ${bulle("bulle-corrige", 90, 500, 2.7)}`)],

  // Vie privée : ce qui reste, ce qui part
  ["vie-privee", 1010, () => scene(1010, `
    <div class="zone" style="left:60px;width:750px">
      <h2>${icone("ic_smartphone")}Reste sur ton téléphone</h2>
      ${lignes([["ic_mic", "Le mot « Daniel »", "Reconnu sans internet"], ["ic_shield", "Message collé à vérifier", "Analysé sans internet"], ["ic_folder", "Carnet d’adresses, fichiers", "Jamais envoyés"], ["ic_bookmark", "Ce que Daniel retient", "Effaçable à tout moment"]])}
    </div>
    <div class="zone clair" style="left:840px;width:700px">
      <h2>${icone("ic_web")}Passe par internet</h2>
      ${lignes([["ic_volume", "Ta demande à voix haute", "Par la reconnaissance vocale de ton téléphone, souvent Google"], ["ic_ai", "Ce que tu confies à une IA", "Seulement si tu ajoutes ta clé"], ["ic_search", "Tes recherches", "Dans tes applis habituelles"]])}
    </div>
    <div class="pied">Ni compte, ni serveur, ni publicité, ni suivi</div>`, 800, 490)],

  // L'IA : trois cas
  ["ia", 800, () => scene(800, `
    ${[["ic_bolt", "Daniel connaît<br>la phrase", "Il le fait tout de suite,<br>sans IA"], ["ic_shield", "Banque, santé,<br>mots de passe", "L’IA du téléphone,<br>ou rien ne part"], ["ic_ai", "Tout le reste", "L’IA que tu as choisie"]].map(([i, si, alors], n) => `
      <div class="cas" style="top:${62 + n * 232}px"><div class="si">${icone(i)}<p>${si}</p></div>${icone("ic_chevron_right")}<div class="alors">${alors}</div></div>`).join("")}`, 800, 400)],

  // L'image d'un lien partagé (GitHub : Settings > General > Social preview), sans coins ronds
  ["partage", 640, () => pageHtml(`<div class="scene" style="width:1280px;height:640px;border-radius:0">${ondes(1280, 640, 960, 340, [330, 460, 600, 740, 880], 2)}
    <div class="disque" style="left:76px;top:78px;width:150px;height:150px">${marque("daniel-embleme")}</div>
    <div style="position:absolute;left:258px;top:86px;font-size:114px;font-weight:600;letter-spacing:-.015em">Daniel</div>
    <div style="position:absolute;left:76px;top:282px;width:660px;font-size:48px;font-weight:600;line-height:1.15;letter-spacing:-.01em">Le copilote de ton téléphone</div>
    <div style="position:absolute;left:76px;top:354px;width:620px;font-size:40px;font-weight:400;line-height:1.24">Il écoute, voit, agit<br>et veille sur ton Android</div>
    ${telephone({ x: 790, y: 62, l: 400, h: 900, contenu: image("accueil") })}
    ${bulle("bulle-ecoute", 520, 520, 1.5)}</div>`), 1280],

  // Le bouton de la page d'accueil
  ["telecharger", 176, () => pageHtml(`<div style="width:900px;height:176px;border-radius:88px;background:linear-gradient(100deg,#5353F0,#3F86F4 78%,#22B8E6);display:flex;align-items:center;justify-content:center;gap:26px;font-size:72px;font-weight:600;letter-spacing:-.01em">${icone("ic_download", "width:84px")}Télécharger Daniel</div>`), 900],

  // Les cinq visages de la bulle
  ["visages", 440, () => pageHtml(`<div class="scene" style="height:440px;background:${COULEUR.nuit}">
    ${[["waiting", "Au repos"], ["listening", "Il t’écoute"], ["thinking", "Il réfléchit"], ["speaking", "Il parle"], ["paused", "En pause"]].map(([v, nom], i) => `<div class="visage" style="left:${50 + i * 302}px">${image(`visage-${v}`, "width:226px")}<p>${nom}</p></div>`).join("")}</div>`)],
];

/** De vrais écrans, ou un morceau, avec des coins ronds et un bord fin : [image, capture, ce que voit la caméra]. */
const ECRANS = [
  ["premiers-pas", "premier-lancement"], ["autorisations", "autorisations"], ["bulle-aide", "bulle-aide"], ["accueil", "accueil-boutons"],
  ["voix", "voix"], ["cle-gemini", "cle-gemini"], ["questions", "questions"], ["reponse", "reponse"], ["numero", "numero"],
  ["courrier", "camera-courrier", vue(facture, 78, 150, 1.12, -2)], ["traduction", "camera-traduction", vue(menu, 110, 126, .92, 1.5)], ["agenda", "camera-agenda", vue(affiche, 116, 150, .98, -2)],
  ["applis", "applis"], ["mission", "taches-mission"], ["journal", "journal"], ["regarde-moi", "taches-regarde"], ["automatisations", "automatisations"],
  ["verifier", "verifier"], ["entretien", "entretien"], ["bilan", "bilan"], ["fichiers", "fichiers"], ["memoire", "memoire"],
];
/** Deux points d'image par dp : net une fois affiché à la taille d'un téléphone. */
const ECRAN_L = 2 * DP;
const ecran = (nom, h, fond = "") => pageHtml(`<div style="position:relative;width:${ECRAN_L}px;height:${h}px;border-radius:44px;overflow:hidden;background:${COULEUR.fond}">${fond}
  <img src="${donnees(capture(nom))}" style="position:absolute;left:0;top:0;width:${ECRAN_L}px"><div class="plein" style="border-radius:44px;box-shadow:inset 0 0 0 3px rgba(125,133,206,.55)"></div></div>`);

// ---------------------------------------------------------------- rendu

const voulues = options.seulement?.split(",");
const alleger = spawnSync("pngquant", ["--version"]).status === 0;
if (!alleger) console.warn("pngquant est absent : les images seront plus lourdes.");
const navigateur = await chromium.launch();
const page = await navigateur.newPage();
async function rendre(nom, l, h, html) {
  if (voulues && !voulues.includes(nom)) return;
  await page.setViewportSize({ width: l, height: h });
  await page.setContent(html, { waitUntil: "load" });
  await page.evaluate(() => document.fonts.ready);
  let png = await page.screenshot({ type: "png", omitBackground: true });
  if (alleger) {
    const r = spawnSync("pngquant", ["--quality=70-98", "--speed=1", "--strip", "-"], { input: png, maxBuffer: 1 << 26 });
    if (r.status === 0) png = r.stdout;
  }
  writeFileSync(join(SORTIE, `${nom}.png`), png);
  console.log(`${nom}.png  ${l} x ${h}  ${Math.round(png.length / 1024)} Ko`);
}
for (const [nom, h, html, l = L] of IMAGES) await rendre(nom, l, h, html());
for (const [nom, source, fond] of ECRANS) {
  const t = taille(capture(source)), h = Math.round((ECRAN_L * t.h) / t.l);
  await rendre(`ecrans/${nom}`, ECRAN_L, h, ecran(source, h, fond));
}
await navigateur.close();
