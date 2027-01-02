#!/usr/bin/env node
/*
 * Refait les images de la documentation de Guidâge et, avec --fiche, celles de la fiche Google Play.
 *
 *   node docs/images/source/generer.mjs --captures DOSSIER [--langue en] [--sortie DOSSIER] [--fiche DOSSIER]
 *
 *   --captures  écrans produits par ScreenCapturesTest (commande dans docs/DEVELOPPEMENT.md)
 *   --langue    en : les mêmes images en anglais, avec des captures faites en anglais
 *   --sortie    où écrire les images de la documentation (par défaut : docs/images, ou docs/images/en)
 *   --fiche     faire celles de Google Play à la place, dans ce dossier
 *
 * Il faut Node et Playwright (Chromium). Avec pngquant, ou Python et Pillow, les images sont plus légères.
 * Les écrans et la carte de guidage sont les vrais ; l'appli de messages est inventée et dessinée ici, sans marque.
 */
import { spawnSync } from "node:child_process";
import { existsSync, mkdirSync, readFileSync, writeFileSync } from "node:fs";
import { createRequire } from "node:module";
import { dirname, join, resolve } from "node:path";
import { fileURLToPath } from "node:url";
import { parseArgs } from "node:util";

const { chromium } = createRequire(import.meta.url)("playwright");
const ICI = dirname(fileURLToPath(import.meta.url)), DEPOT = resolve(ICI, "../../..");
const { values: o } = parseArgs({ options: { captures: { type: "string" }, langue: { type: "string", default: "fr" }, sortie: { type: "string" }, fiche: { type: "string" } } });
if (!o.captures) { console.error("Usage : node generer.mjs --captures DOSSIER [--langue en] [--sortie DOSSIER] [--fiche DOSSIER]"); process.exit(1); }
const ANGLAIS = o.langue === "en";
const t = (fr, en) => ANGLAIS ? en : fr;
const SORTIE = resolve(o.fiche || o.sortie || join(ICI, "..", t("", "en")));

const donnees = (f, type = "image/png") => `data:${type};base64,${readFileSync(f).toString("base64")}`;
const ecran = (nom, style = "") => {
  const f = join(resolve(o.captures), `${nom}.png`);
  if (!existsSync(f)) throw new Error(`Il manque ${f} : relance ScreenCapturesTest (commande dans docs/DEVELOPPEMENT.md).`);
  return `<img src="${donnees(f)}" style="${style}">`;
};
const marque = (nom) => readFileSync(join(DEPOT, `brand/${nom}.svg`), "utf8").replace(/<\?xml.*?\?>/, "");
const icone = (nom) => `<svg viewBox="0 0 24 24" fill="currentColor">${[...readFileSync(join(DEPOT, `app/src/main/res/drawable/${nom}.xml`), "utf8").matchAll(/android:pathData="([^"]+)"/g)].map((t) => `<path d="${t[1]}"/>`).join("")}</svg>`;

const C = { encre: "#12332B", sapin: "#1B6B50", corail: "#FF7A45", peche: "#FFD9C7", menthe: "#CFE6DA", papier: "#FBF6EC" };
/** Largeur d'un écran en dp, comme les captures. */
const DP = 411;

const STYLE = `
  @font-face { font-family: Outfit; font-weight: 100 900; src: url(${donnees(join(ICI, "police/Outfit-latin.woff2"), "font/woff2")}) format("woff2"); }
  * { box-sizing: border-box; margin: 0; padding: 0; } img, svg { display: block; }
  body { font-family: Outfit, sans-serif; color: ${C.encre}; background: transparent; }
  .dessin svg { width: 100%; height: auto; }
  .scene { position: relative; overflow: hidden; }
  .scene > * { position: absolute; }
  .telephone { border-radius: 74px; background: ${C.encre}; padding: 14px; box-shadow: 0 30px 70px rgba(18,51,43,.28); }
  .ecran { position: relative; width: 100%; height: 100%; border-radius: 60px; overflow: hidden; background: ${C.papier}; }
  .corps { position: absolute; left: 0; top: 0; width: ${DP}px; transform-origin: 0 0; } .corps > img { width: ${DP}px; }
  .barre { height: 30px; padding: 8px 26px 0; font-size: 14px; font-weight: 500; }
  .dit { background: ${C.encre}; color: #fff; font-weight: 500; line-height: 1.16; border-radius: 44px; border-bottom-left-radius: 10px; padding: 34px 46px 38px; }
  .appli { width: ${DP}px; background: #EFF1F0; font-size: 17px; display: flex; flex-direction: column; }
  .appli header { height: 60px; background: #fff; display: flex; align-items: center; gap: 12px; padding: 0 18px; font-weight: 500; font-size: 19px; }
  .appli header svg { width: 24px; } .appli header b { width: 38px; height: 38px; border-radius: 50%; background: #D5DAD8; display: grid; place-items: center; font-weight: 500; }
  .appli p { align-self: flex-start; max-width: 300px; margin: 14px 16px 0; padding: 11px 16px; border-radius: 20px; background: #fff; } .appli p.moi { align-self: flex-end; background: #DCE4E1; }
  .joindre { background: #fff; display: flex; justify-content: space-around; padding: 20px 8px 26px; }
  .joindre div { width: 96px; display: flex; flex-direction: column; align-items: center; gap: 6px; font-weight: 500; position: relative; }
  .joindre svg { width: 66px; height: 66px; padding: 18px; border-radius: 50%; background: #E6EAE8; color: #4B5B56; }
  .vise::after { content: ""; position: absolute; inset: -9px; border: 4px solid ${C.corail}; border-radius: 18px; background: rgba(255,122,69,.16); }
`;

const telephone = (x, y, l, h, contenu) => `<div class="telephone" style="left:${x}px;top:${y}px;width:${l + 28}px;height:${h}px"><div class="ecran"><div class="corps" style="transform:scale(${l / DP})"><div class="barre">9:30</div>${contenu}</div></div></div>`;
const rond = (x, y, r, couleur) => `<i style="left:${x - r}px;top:${y - r}px;width:${2 * r}px;height:${2 * r}px;border-radius:50%;background:${couleur}"></i>`;
const texte = (t, x, y, taille, graisse = 600, couleur = C.encre, l = 0) => `<div style="left:${x}px;top:${y}px;${l ? `width:${l}px;` : "white-space:nowrap;"}font-size:${taille}px;font-weight:${graisse};line-height:1.12;letter-spacing:-.012em;color:${couleur}">${t}</div>`;
const dessin = (nom, x, y, l) => `<div class="dessin" style="left:${x}px;top:${y}px;width:${l}px">${marque(nom)}</div>`;

/** La conversation inventée, le bouton entouré par le vrai anneau, et la vraie carte. */
const guidage = (vide = 0) => `<div class="appli"><header>${icone("ic_arrow_back")}<b>M</b><span>${t("Marie", "Mary")}</span></header>
  <p>${t("Tu me montres ton gâteau ?", "Will you show me your cake?")}</p><p class="moi">${t("Oui, je t’envoie une photo", "Yes, I’ll send you a photo")}</p><p>${t("Super, merci !", "Great, thank you!")}</p><div style="height:${vide}px"></div>
  <div style="padding:58px 20px 22px">${ecran("carte", "width:371px")}</div>
  <nav class="joindre"><div class="vise">${icone("ic_camera")}Photo</div><div>${icone("ic_pdf")}${t("Fichier", "File")}</div><div>${icone("ic_list")}Contact</div></nav></div>`;

const scene = (l, h, fond, contenu, rayon = 44) => `<div class="scene" style="width:${l}px;height:${h}px;background:${fond};border-radius:${rayon}px">${contenu}</div>`;

/** Pour ceux qui installent : les petits-enfants. Dans l'application, c'est « Ton téléphone, du bout du doigt ». */
const SLOGAN = t("Installe-le une fois.<br>Il leur montre mille fois.", "Install it once. It shows<br>them a thousand times.");
const POUR_EUX = t("L’appli qui montre à tes grands-parents<br>comment se servir de leur téléphone.", "The app that shows your grandparents<br>how to use their phone.");
const SIGNATURE = t("Ton téléphone,<br>du bout du doigt.", "Your phone,<br>at your fingertips.");

/** nom : [largeur, hauteur, contenu] */
const DOCS = {
  "guidage": [1600, 860, scene(1600, 860, C.papier, rond(1265, 470, 390, C.menthe) + dessin("embleme", 100, 70, 160) +
    texte("Guidâge", 96, 262, 160) + texte(SLOGAN, 100, 472, 74, 600, "#B23F14") + texte(POUR_EUX, 102, 672, 42, 400) + telephone(970, 80, 540, 1300, ecran("accueil")))],
  "telecharger": [660, 168, scene(660, 168, C.sapin, `<div style="left:44px;top:42px;width:84px;color:#fff">${icone("ic_download")}</div>` + texte(t("Télécharger", "Download"), 160, 24, 62, 600, "#fff") + texte(t("Guidâge, gratuit", "Guidâge, free"), 162, 98, 38, 400, "#D5E5DC"), 40)],
  "pas-a-pas": [1600, 900, scene(1600, 900, C.menthe, dessin("pas-a-pas", 110, 60, 250) + `<div class="dit" style="left:96px;top:380px;font-size:66px">${t("Comment envoyer<br>une photo ?", "How do I send<br>a photo?")}</div>` +
    texte(t("Guidâge entoure,<br>tu touches.", "Guidâge circles it,<br>you tap."), 100, 660, 62, 500) + telephone(930, 58, 560, 900, guidage()))],
  "tours-de-main": [1600, 820, scene(1600, 820, C.peche, dessin("tours-de-main", 100, 90, 330) + texte(t("Montre-le une fois.", "Show it once."), 100, 430, 84) + texte(t("Il le refait quand tu veux.", "It does it again, any time."), 102, 555, 58, 500) +
    telephone(930, 70, 560, 1300, ecran("tours")))],
  "reflexes": [1600, 820, scene(1600, 820, C.menthe, dessin("reflexes", 90, 110, 390) + texte(t("Quand… alors…", "When… then…"), 100, 430, 92) + texte(t("Et tu n’y penses plus.", "And it’s off your mind."), 102, 560, 62, 500) +
    telephone(930, 70, 560, 1400, ecran("reflexes")))],
  "aider": [1600, 820, scene(1600, 820, C.peche, `<div style="left:100px;top:96px;width:190px;color:${C.sapin}">${icone("ic_people")}</div>` + texte(t("Aide tes grands-parents,<br>même de loin.", "Help your grandparents,<br>even from afar."), 100, 330, 68) +
    texte(t("Un lien l’installe et le règle.<br>Ils n’ont plus qu’à dire oui.", "One link installs it and sets it up.<br>All they have to do is say yes."), 102, 530, t(54, 48), 500) + telephone(930, 70, 560, 1300, ecran("lien")))],
  // L'aperçu du lien dans une messagerie : c'est le grand-parent qui le voit
  [t("../aide/apercu", "../../aide/en/apercu")]: [1200, 630, scene(1200, 630, C.papier, rond(960, 330, 300, C.menthe) + dessin("embleme", 80, 84, 120) + texte("Guidâge", 76, 232, 128) + texte(SIGNATURE, 80, 410, 58, 500, "#B23F14") + dessin("pas-a-pas", 740, 110, 400), 0)],
  // Les écrans seuls illustrent les guides, qui sont en français
  ...Object.fromEntries((ANGLAIS ? [] : ["accueil", "reglage", "questions", "tours", "reflexe", "aider", "parametres"]).map((n) => [`ecrans/${n}`, [520, 0, `<div style="width:520px;border:2px solid #E2D8C4;border-radius:36px;overflow:hidden">${ecran(n, "width:100%")}</div>`]])),
};

const affiche = (titre, fond, contenu, taille = 104) => scene(1080, 1920, fond, `<h1 style="left:40px;right:40px;top:110px;text-align:center;font-size:${taille}px;line-height:1.06;font-weight:600;letter-spacing:-.015em">${titre}</h1>` + telephone(126, 440, 800, 2000, contenu), 0);
const FICHE = {
  "icone-512": [512, 512, scene(512, 512, C.encre, `<div class="dessin" style="left:0;top:0;width:512px">${marque("icone")}</div>`, 0)],
  "banniere-1024x500": [1024, 500, scene(1024, 500, C.papier, rond(900, 250, 290, C.menthe) + dessin("embleme", 64, 62, 104) + texte("Guidâge", 190, 56, 96) + texte(SLOGAN, 64, 212, 52, 600, "#B23F14") + texte(POUR_EUX, 65, 356, 30, 400) + dessin("pas-a-pas", 690, 50, 370), 0)],
  "1-pas-a-pas": [1080, 1920, affiche(t("Il te montre<br>où toucher", "It shows you<br>where to tap"), C.menthe, guidage(115))],
  "2-reponses": [1080, 1920, affiche(t("Les réponses<br>en images", "Answers<br>you can see"), C.papier, ecran("reponse"))],
  "3-tours-de-main": [1080, 1920, affiche(t("Montre-le une fois,<br>il le refait", "Show it once,<br>it does it again"), C.peche, ecran("tours"))],
  "4-reflexes": [1080, 1920, affiche(t("Quand… alors…<br>tout seul", "When… then…<br>on its own"), C.menthe, ecran("reflexes"))],
  "5-aider": [1080, 1920, affiche(t("Aide tes proches,<br>même de loin", "Help loved ones,<br>even from afar"), C.peche, ecran("lien"))],
};

const PILLOW = "import sys; from PIL import Image; f = sys.argv[1]; Image.open(f).convert('RGBA').quantize(256, method=Image.Quantize.FASTOCTREE, dither=Image.Dither.NONE).save(f, optimize=True)";
const alleger = (f) => { if (spawnSync("pngquant", ["--force", "--ext", ".png", "--quality", "80-98", f]).error) spawnSync("python3", ["-c", PILLOW, f]); };

const IMAGES = o.fiche ? FICHE : DOCS;
mkdirSync(join(SORTIE, o.fiche || ANGLAIS ? "." : "ecrans"), { recursive: true });
const navigateur = await chromium.launch();
const page = await navigateur.newPage();
for (const [nom, [l, h, contenu]] of Object.entries(IMAGES)) {
  await page.setViewportSize({ width: l, height: h || 800 });
  await page.setContent(`<!doctype html><html lang="${o.langue}"><meta charset="utf-8"><style>${STYLE}</style><body>${contenu}</body></html>`);
  await page.evaluate(() => document.fonts.ready);
  const f = join(SORTIE, `${nom}.png`);
  writeFileSync(f, await page.locator("body > *").first().screenshot({ omitBackground: !o.fiche }));
  // Google Play veut des images en couleurs vraies : seules celles de la documentation sont allégées
  if (!o.fiche) alleger(f);
  console.log(f);
}
await navigateur.close();
