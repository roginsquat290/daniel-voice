#!/usr/bin/env node
/*
 * Refait tous les visuels de la fiche Google Play de Daniel : l'icône, la bannière et les captures habillées.
 *
 *   node generer.mjs --captures DOSSIER --sortie DOSSIER
 *
 *   --captures  images produites par ScreenCapturesTest et StoreCapturesTest (commande dans LISEZ-MOI.md)
 *   --sortie    où écrire les PNG (par défaut : ce dossier)
 *
 * Il faut Node et Playwright (Chromium). Rien n'est téléchargé : la police est dans police/, les icônes et l'emblème
 * viennent du dépôt (app/src/main/res/drawable et brand).
 */
import { createRequire } from "node:module";
import { existsSync, mkdirSync, readFileSync, writeFileSync } from "node:fs";
import { dirname, join, resolve } from "node:path";
import { fileURLToPath } from "node:url";
import { parseArgs } from "node:util";

const { chromium } = createRequire(import.meta.url)("playwright");
const ICI = dirname(fileURLToPath(import.meta.url));
const DEPOT = resolve(ICI, "../../..");

// ---------------------------------------------------------------- options

const { values: options } = parseArgs({ options: { captures: { type: "string" }, sortie: { type: "string" } } });
if (!options.captures) { console.error("Usage : node generer.mjs --captures DOSSIER [--sortie DOSSIER]"); process.exit(1); }
const CAPTURES = resolve(options.captures);
const SORTIE = resolve(options.sortie || ICI);
mkdirSync(SORTIE, { recursive: true });

// ---------------------------------------------------------------- outils

const donnees = (fichier, type) => `data:${type};base64,${readFileSync(fichier).toString("base64")}`;
/** Largeur et hauteur d'un PNG, lues dans son en-tête. */
const taille = (fichier) => { const b = readFileSync(fichier); return { l: b.readUInt32BE(16), h: b.readUInt32BE(20) }; };

/** Icône de l'appli (res/drawable, 24 dp, une seule couleur) en SVG. */
const icone = (nom, style = "") => {
  const traits = [...readFileSync(join(DEPOT, `app/src/main/res/drawable/${nom}.xml`), "utf8").matchAll(/android:pathData="([^"]+)"/g)];
  return `<svg viewBox="0 0 24 24" fill="currentColor" style="${style}">${traits.map((t) => `<path d="${t[1]}"/>`).join("")}</svg>`;
};

/** Dessin de l'appli (res/drawable/ill_*.xml, sans dégradé) en SVG. */
const dessin = (nom) => {
  const couleur = (c) => c ? `#${c.slice(3)}${c.slice(1, 3)}` : "none";           // #AARRGGBB chez Android, #RRGGBBAA ici
  const xml = readFileSync(join(DEPOT, `app/src/main/res/drawable/${nom}.xml`), "utf8");
  const lire = (balise) => (cle, defaut) => balise.match(new RegExp(`android:${cle}="([^"]*)"`))?.[1] ?? defaut;
  const corps = [...xml.matchAll(/<(\/?)(group|path)\b([^>]*)>/g)].map(([, fin, balise, reste]) => {
    const v = lire(reste);
    if (balise === "group") return fin ? "</g>" : `<g transform="translate(${v("translateX", 0)} ${v("translateY", 0)}) scale(${v("scaleX", 1)} ${v("scaleY", 1)})">`;
    return `<path d="${v("pathData")}" fill="${couleur(v("fillColor"))}" stroke="${couleur(v("strokeColor"))}" stroke-width="${v("strokeWidth", 0)}" stroke-linecap="${v("strokeLineCap", "butt")}" stroke-linejoin="${v("strokeLineJoin", "miter")}"/>`;
  }).join("");
  const v = lire(xml);
  return `<svg viewBox="0 0 ${v("viewportWidth")} ${v("viewportHeight")}">${corps}</svg>`;
};

/** SVG de la marque, avec ses identifiants rendus uniques (deux dégradés « g » dans une page se marcheraient dessus). */
let numero = 0;
const marque = (nom) => {
  const n = `m${++numero}-`;
  return readFileSync(join(DEPOT, `brand/${nom}.svg`), "utf8").replace(/id="/g, `id="${n}`).replace(/url\(#/g, `url(#${n}`);
};

const COULEUR = { nuit: "#0E1133", fond: "#080A1E", indigo: "#5B5BF7", bleu: "#3B82F6", cyan: "#22D3EE", lilas: "#C9CCF5" };

const STYLE = `
  @font-face { font-family: Outfit; font-weight: 100 900; src: url(${donnees(join(ICI, "police/Outfit-latin.woff2"), "font/woff2")}) format("woff2"); }
  * { box-sizing: border-box; margin: 0; padding: 0; }
  body { font-family: Outfit, sans-serif; color: #fff; overflow: hidden; position: relative; -webkit-font-smoothing: antialiased; }
  .plein { position: absolute; inset: 0; }
  img, svg { display: block; }
`;

/** Ondes de la voix : des cercles qui partent de (x, y). */
const ondes = (l, h, x, y, rayons, trait) =>
  `<svg class="plein" viewBox="0 0 ${l} ${h}" width="${l}" height="${h}">${rayons.map((r, i) =>
    `<circle cx="${x}" cy="${y}" r="${r}" fill="#fff" fill-opacity=".035" stroke="#fff" stroke-opacity="${(0.2 - i * 0.03).toFixed(2)}" stroke-width="${trait}"/>`).join("")}</svg>`;

// ---------------------------------------------------------------- captures habillées (1080 x 1920)

const L = 1080, H = 1920;
/** Le téléphone dessiné : largeur de l'écran, et points de l'image pour un dp (les captures de la fiche font 420 dp de large). */
const ECRAN = 824, LARGEUR_DP = 420, DP = ECRAN / LARGEUR_DP, GAUCHE = (L - ECRAN) / 2;
const HAUT = 440;                       // haut du téléphone
const DEBUT = 16 + 30 * DP;             // de là au haut de la capture : le bord du téléphone et l'heure

const places = existsSync(join(CAPTURES, "fiche.json")) ? JSON.parse(readFileSync(join(CAPTURES, "fiche.json"), "utf8")) : {};
const manques = new Set();
const capture = (nom) => { const f = join(CAPTURES, `${nom}.png`); return existsSync(f) ? f : null; };

/** La capture faite pour la fiche ou, à défaut, celle de l'écran ordinaire. */
const ecran = (nom, secours) => {
  const f = capture(nom);
  if (!f) manques.add(nom);
  const s = f ?? capture(secours);
  if (!s) throw new Error(`Ni ${nom}.png ni ${secours}.png dans ${CAPTURES}`);
  return `<img src="${donnees(s, "image/png")}">`;
};

/** Un morceau de l'écran, agrandi à l'endroit où il est. [libre] : sa découpe est transparente, l'ombre suit ses formes. */
const loupe = (nom, { zoom = 1.2, dx = 0, dy = 0, rayon = 18, libre = false, haut = HAUT } = {}) => {
  const f = capture(nom), p = places[nom];
  if (!f || !p) { manques.add(nom); return ""; }
  const k = ECRAN / p.ecran;
  const l = p.largeur * k * zoom, h = p.hauteur * k * zoom;
  const x = GAUCHE + (p.x + p.largeur / 2) * k - l / 2 + dx, y = haut + DEBUT + (p.y + p.hauteur / 2) * k - h / 2 + dy;
  return `<img class="loupe ${libre ? "libre" : ""}" src="${donnees(f, "image/png")}" style="left:${x}px;top:${y}px;width:${l}px;border-radius:${libre ? 0 : rayon * DP * zoom}px">`;
};

/** Ce que Daniel affiche par-dessus une appli : la bulle ou une fenêtre (vraies vues, 4 points par dp). À défaut, la copie de elements/. */
const dessus = (nom, x, y, zoom) => {
  const f = capture(nom) ?? (manques.add(nom), join(ICI, `elements/${nom}.png`));
  const l = (taille(f).l / 4) * DP * zoom;
  return `<img class="dessus" src="${donnees(f, "image/png")}" style="left:${x ?? L / 2 - l / 2}px;top:${y}px;width:${l}px">`;
};

/** La bulle, sur un disque opaque : au repos elle est un peu transparente, et ce qu'il y a derrière gênerait la lecture. */
const bulle = (nom, x, y, zoom) => {
  const d = 52 * DP * zoom;
  return `<div class="disque" style="left:${x + 1}px;top:${y + 1}px;width:${d - 2}px;height:${d - 2}px"></div>${dessus(nom, x, y, zoom)}`;
};

const heure = (couleur) => `<div class="etat" style="color:${couleur}"><span>9:30</span><i></i>${icone("ic_network")}
  <svg viewBox="0 0 24 24" fill="currentColor"><path d="M2 21 L21 2 V21 Z"/></svg>
  <svg viewBox="0 0 24 24" fill="currentColor"><path d="M8 4 h1.5 V2.8 a.8.8 0 0 1 .8-.8 h3.4 a.8.8 0 0 1 .8.8 V4 H16 a1.5 1.5 0 0 1 1.5 1.5 v15 A1.5 1.5 0 0 1 16 22 H8 a1.5 1.5 0 0 1-1.5-1.5 v-15 A1.5 1.5 0 0 1 8 4z"/></svg></div>`;

const STYLE_FICHE = `
  body { width: ${L}px; height: ${H}px; background: linear-gradient(168deg, #5353F0 0%, #5359F2 30%, #3F86F4 62%, #22D3EE 108%); }
  h1 { position: absolute; left: 60px; right: 60px; top: 104px; height: 256px; display: flex; align-items: center; justify-content: center;
       font-weight: 600; font-size: 118px; line-height: 1.06; letter-spacing: -.012em; text-align: center; }
  .telephone { position: absolute; left: ${GAUCHE - 16}px; width: ${ECRAN + 32}px; height: 2200px; border-radius: 96px; background: #0A0C22;
       box-shadow: 0 0 0 3px rgba(255,255,255,.30), 0 50px 130px rgba(8,10,40,.50); }
  .ecran { position: absolute; left: 16px; top: 16px; width: ${ECRAN}px; bottom: 0; border-radius: 82px; overflow: hidden; background: ${COULEUR.fond}; }
  .ecran > img { width: 100%; }
  .etat { height: ${30 * DP}px; padding: ${8 * DP}px ${22 * DP}px 0; display: flex; align-items: center; gap: ${5 * DP}px; font-size: ${14 * DP}px; font-weight: 500; }
  .etat i { flex: 1; } .etat svg { width: ${15 * DP}px; height: ${15 * DP}px; }
  .loupe { position: absolute; box-shadow: 0 0 0 2.5px rgba(255,255,255,.22), 0 26px 80px rgba(4,6,26,.75); }
  .loupe.libre { box-shadow: none; filter: drop-shadow(0 0 1.5px rgba(255,255,255,.6)) drop-shadow(0 22px 34px rgba(4,6,26,.8)); }
  .dessus { position: absolute; filter: drop-shadow(0 0 1.5px rgba(255,255,255,.55)) drop-shadow(0 22px 40px rgba(4,6,26,.65)); }
  .disque { position: absolute; border-radius: 50%; background: #3A3FA8; }
  .alerte { position: absolute; width: 124px; height: 124px; border-radius: 50%; background: #FBBF24; color: ${COULEUR.nuit}; display: grid; place-items: center; box-shadow: 0 0 0 10px #1B1C20, 0 20px 50px rgba(4,6,26,.6); }
  .alerte svg { width: 68px; margin-top: -6px; }
  .medaillon { position: absolute; left: 50%; transform: translate(-50%, -50%); height: 250px; border-radius: 125px; background: ${COULEUR.nuit}; display: grid; place-items: center;
       box-shadow: 0 0 0 10px rgba(255,255,255,.14), 0 24px 60px rgba(8,10,40,.45); }
  .medaillon svg { display: block; width: 100%; height: auto; }
  .voix { position: absolute; width: 16px; border-radius: 8px; background: #fff; transform: translateY(-50%); }
  .appli { width: ${LARGEUR_DP}px; height: 715px; transform: scale(${DP}); transform-origin: 0 0; background: #EEF0F8; color: #1B1E3C; font-size: 17px; display: flex; flex-direction: column; }
  .appli header { height: 60px; background: #fff; display: flex; align-items: center; gap: 12px; padding: 0 18px; font-weight: 500; font-size: 19px; }
  .appli header svg { width: 24px; } .appli header span { flex: 1; }
  .appli header b { width: 38px; height: 38px; border-radius: 50%; background: #C9CFE4; display: grid; place-items: center; font-weight: 500; font-size: 18px; }
  .appli p { align-self: flex-start; margin: 14px 16px 0; padding: 11px 16px; border-radius: 20px; background: #fff; }
  .appli p.moi { align-self: flex-end; background: #D3DAEE; }
  .appli footer { margin-top: auto; background: #fff; padding: 10px 14px; display: flex; align-items: center; gap: 12px; }
  .appli footer div { flex: 1; height: 46px; border-radius: 23px; background: #EEF0F8; color: #5F6588; display: flex; align-items: center; padding: 0 18px; }
  .appli footer svg { width: 26px; color: #5F6588; }
  .appli nav { background: #fff; display: flex; justify-content: space-around; padding: 26px 12px 60px; }
  .appli nav div { width: 96px; display: flex; flex-direction: column; align-items: center; gap: 8px; font-weight: 500; font-size: 18px; position: relative; }
  .appli nav svg { width: 84px; height: 84px; padding: 23px; border-radius: 50%; background: #E3E6F2; color: #3A4068; }
  .appli .vise::after { content: ""; position: absolute; inset: -14px; border: 4px solid ${COULEUR.cyan}; border-radius: 16px; background: rgba(34,211,238,.20); }
`;

/** Une image : le titre, le téléphone et son écran, puis ce qui passe par-dessus. [voile] : assombrit l'écran pour faire ressortir un morceau. */
const fiche = ({ titre, contenu, avant = "", haut = HAUT, clair = false, voile = "" }) => `<!doctype html><html lang="fr"><meta charset="utf-8"><style>${STYLE}${STYLE_FICHE}</style><body>
  ${ondes(L, H, L / 2, haut + 520, [560, 720, 880, 1040, 1200], 3)}
  <h1>${titre}</h1>
  <div class="telephone" style="top:${haut}px"><div class="ecran" style="${clair ? "background:#fff" : ""}">${heure(clair ? "#1B1E3C" : "#fff")}${contenu}<div class="plein" style="background:${voile}"></div></div></div>
  ${avant}
</body></html>`;

/** Un disque bleu nuit à cheval sur le haut du téléphone. */
const medaillon = (y, largeur, image, taille) => `<div class="medaillon" style="top:${y}px;width:${largeur}px"><div style="width:${taille}px">${image}</div></div>`;

/** La voix : des barres de chaque côté du disque de l'emblème. */
const voix = (y, d) => [-1, 1].flatMap((sens) => [34, 76, 132, 84, 156, 104, 60, 28].map((h, i) =>
  `<i class="voix" style="height:${h}px;top:${y}px;left:${L / 2 - 8 + sens * (d / 2 + 46 + i * 34)}px"></i>`)).join("");

/** Une appli de messages sans marque, écrite ici pour les mises en scène (mesures en dp). */
const messages = ([recu, reponse, suite], bas = "") => `<div class="appli">
  <header>${icone("ic_arrow_back")}<b>M</b><span>Marie</span>${icone("ic_phone")}</header>
  <p>${recu}</p><p class="moi">${reponse}</p><p>${suite}</p>${bas}</div>`;

const SCENES = [
  { fichier: "1-daniel-s-en-occupe", html: () => fiche({
    titre: "Parle, Daniel<br>s’en occupe", haut: 640,
    contenu: ecran("fiche-accueil", "01-accueil-suite"),
    avant: voix(535, 250) + medaillon(535, 250, marque("daniel-embleme"), 175),
  }) },
  { fichier: "2-parle-ou-ecris", html: () => fiche({
    titre: "Parle<br>ou écris", voile: "rgba(8,10,30,.3)",
    contenu: ecran("fiche-ecrire", "01-accueil-suite"),
    avant: loupe("fiche-ecrire-champ", { zoom: 1.22, dx: 14, dy: 8, libre: true }) + loupe("fiche-ecrire-parler", { zoom: 1.24, dx: -36, dy: 26 }),
  }) },
  { fichier: "3-il-demande-avant-d-agir", html: () => fiche({
    titre: "Il demande<br>avant d’agir", voile: "linear-gradient(rgba(8,10,30,.25) 540px, rgba(8,10,30,.985) 640px 845px, rgba(8,10,30,.35) 875px)",
    contenu: ecran("fiche-depannage", "03-entretien-suite2"),
    avant: loupe("fiche-depannage-bouton", { rayon: 14 }) + bulle("fiche-bulle-corrige", 48, 1110, 1.68),
  }) },
  { fichier: "4-il-te-montre-ou-toucher", html: () => fiche({
    titre: "Il te montre<br>où toucher", clair: true,
    contenu: messages(["Tu me montres ton gâteau ?", "Oui, je t’envoie une photo", "Super, merci !"], `<footer><div>Message…</div>${icone("ic_send")}</footer>
      <nav><div class="vise">${icone("ic_camera")}Photo</div><div>${icone("ic_document")}Fichier</div><div>${icone("ic_face")}Contact</div></nav>`),
    avant: bulle("fiche-bulle-montre", 48, 1090, 1.94),
  }) },
  { fichier: "5-message-louche", html: () => fiche({
    titre: "Message louche ?<br>Il vérifie", voile: "rgba(8,10,30,.45)",
    contenu: ecran("fiche-arnaque", "03-entretien-suite2"),
    avant: loupe("fiche-arnaque-verdict", { zoom: 1.2, dy: 40 }) + loupe("fiche-arnaque-message", { zoom: 1.1, rayon: 14, dy: 150 }),
  }) },
  { fichier: "6-il-suit-tes-regles", html: () => fiche({
    titre: "Il suit<br>tes règles",
    contenu: ecran("fiche-regles", "08-automatisations"),
    avant: loupe("fiche-regles-titre", { zoom: 1.26, rayon: 16 }),
  }) },
  { fichier: "6b-il-suit-tes-regles", html: () => fiche({
    titre: "Il suit<br>tes règles", haut: 640,
    contenu: ecran("fiche-regles", "08-automatisations"),
    avant: medaillon(535, 430, dessin("ill_quand_alors"), 290) + loupe("fiche-regles-titre", { zoom: 1.26, rayon: 16, haut: 640 }),
  }) },
  { fichier: "7-cherche-dans-tes-applis", html: () => fiche({
    titre: "Cherche dans<br>tes applis",
    contenu: ecran("fiche-applis", "09-mes-applications"),
    avant: loupe("fiche-applis-une", { rayon: 16 }),
  }) },
  { fichier: "8-un-telephone-en-forme", html: () => fiche({
    titre: "Un téléphone<br>en forme",
    contenu: ecran("fiche-entretien", "03-entretien"),
    avant: loupe("fiche-entretien-bilan"),
  }) },
  { fichier: "variante-3-carte", html: () => fiche({
    titre: "Il demande<br>avant d’agir", clair: true,
    contenu: messages(["Tu viens dimanche ?", "Oui, avec plaisir", "Tu arrives à quelle heure ?"]),
    avant: dessus("fiche-question", null, 1130, 1.24),
  }) },
];

// ---------------------------------------------------------------- icône (512 x 512)

/** L'icône de l'appli, sans coins arrondis (Google les découpe) et avec l'emblème un peu plus grand, au centre. */
const iconePlay = () => {
  const svg = marque("daniel-icone").replace('rx="116"', "")
    .replace(/(<circle[^>]*\/>)([\s\S]*)<\/svg>/, '$1<g transform="translate(256 258) scale(1.32) translate(-277 -268)">$2</g></svg>');
  return `<!doctype html><meta charset="utf-8"><style>${STYLE} svg { width: 512px; height: 512px; }</style><body>${svg}</body>`;
};

// ---------------------------------------------------------------- bannière (1024 x 500)

const barres = (hauteurs, x, y, pas, largeur) => hauteurs.map((h, i) =>
  `<i style="position:absolute;left:${x + i * pas}px;top:${y - h / 2}px;width:${largeur}px;height:${h}px;border-radius:${largeur}px;background:#fff"></i>`).join("");

const STYLE_BANNIERE = `
  body { width: 1024px; height: 500px; background: linear-gradient(115deg, #5B5BF7 0%, #5560F7 38%, #3F86F4 70%, #22D3EE 112%); }
  h1 { position: absolute; left: 0; right: 0; top: 66px; text-align: center; font-weight: 600; font-size: 80px; letter-spacing: -.012em; line-height: 1.06; }
  .disque { position: absolute; border-radius: 50%; background: ${COULEUR.nuit}; display: grid; place-items: center; box-shadow: 0 0 0 10px rgba(255,255,255,.14), 0 18px 50px rgba(8,10,40,.4); }
  .disque svg { width: 70%; height: 70%; }
  .geste { position: absolute; border-radius: 50%; background: #fff; color: #4A4AE0; display: grid; place-items: center; box-shadow: 0 10px 30px rgba(8,10,40,.28); }
  .geste svg { width: 54%; height: 54%; }
`;

/** De gauche à droite : on parle, Daniel écoute, c'est fait. Rien d'important à moins de 80 points du bord. */
const banniere = () => {
  const cy = 312;
  return `<!doctype html><html lang="fr"><meta charset="utf-8"><style>${STYLE}${STYLE_BANNIERE}</style><body>
    ${ondes(1024, 500, 512, cy, [190, 290, 390, 490, 590], 2)}
    <h1>Parle, Daniel s’en occupe</h1>
    ${barres([22, 46, 84, 56, 104, 72, 40], 122, cy, 34, 14)}
    <div class="disque" style="left:${512 - 108}px;top:${cy - 108}px;width:216px;height:216px">${marque("daniel-embleme")}</div>
    ${["ic_phone", "ic_alarm", "ic_camera"].map((g, i) => `<div class="geste" style="left:${664 + i * 90}px;top:${cy - 38}px;width:76px;height:76px">${icone(g)}</div>`).join("")}
  </body></html>`;
};

// ---------------------------------------------------------------- rendu

const navigateur = await chromium.launch();
const page = await navigateur.newPage();
async function rendre(nom, l, h, html) {
  await page.setViewportSize({ width: l, height: h });
  await page.setContent(html, { waitUntil: "load" });
  await page.evaluate(() => document.fonts.ready);
  const png = await page.screenshot({ type: "png" });
  writeFileSync(join(SORTIE, `${nom}.png`), png);
  console.log(`${nom}.png  ${l} x ${h}  ${Math.round(png.length / 1024)} Ko`);
}
await rendre("icone-512", 512, 512, iconePlay());
await rendre("banniere-1024x500", 1024, 500, banniere());
for (const s of SCENES) await rendre(s.fichier, L, H, s.html());
await navigateur.close();

if (manques.size) console.warn(`\nCaptures de la fiche absentes de ${CAPTURES} : ${[...manques].join(", ")}.\nElles viennent de StoreCapturesTest (voir LISEZ-MOI.md). Remplacées par les écrans ordinaires.`);
