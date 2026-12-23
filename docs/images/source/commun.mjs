/*
 * Ce que partagent les deux scripts d'images : generer.mjs (documentation, à côté) et docs/play/visuels/generer.mjs (fiche Google Play).
 *
 * Il faut Node et Playwright (Chromium). Rien n'est téléchargé : la police est dans police/, les icônes, les dessins et l'emblème
 * viennent du dépôt (app/src/main/res/drawable et brand).
 */
import { createRequire } from "node:module";
import { readFileSync } from "node:fs";
import { dirname, join, resolve } from "node:path";
import { fileURLToPath } from "node:url";

export const { chromium } = createRequire(import.meta.url)("playwright");
const ICI = dirname(fileURLToPath(import.meta.url));
export const DEPOT = resolve(ICI, "../../..");

export const donnees = (fichier, type = "image/png") => `data:${type};base64,${readFileSync(fichier).toString("base64")}`;
/** Largeur et hauteur d'un PNG, lues dans son en-tête. */
export const taille = (fichier) => { const b = readFileSync(fichier); return { l: b.readUInt32BE(16), h: b.readUInt32BE(20) }; };

/** Icône de l'appli (res/drawable, 24 dp, une seule couleur) en SVG. */
export const icone = (nom, style = "") => {
  const traits = [...readFileSync(join(DEPOT, `app/src/main/res/drawable/${nom}.xml`), "utf8").matchAll(/android:pathData="([^"]+)"/g)];
  return `<svg viewBox="0 0 24 24" fill="currentColor" style="${style}">${traits.map((t) => `<path d="${t[1]}"/>`).join("")}</svg>`;
};

/** Dessin de l'appli (res/drawable/ill_*.xml, sans dégradé) en SVG. */
export const dessin = (nom) => {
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
export const marque = (nom) => {
  const n = `m${++numero}-`;
  return readFileSync(join(DEPOT, `brand/${nom}.svg`), "utf8").replace(/id="/g, `id="${n}`).replace(/url\(#/g, `url(#${n}`);
};

export const COULEUR = { nuit: "#0E1133", fond: "#080A1E", indigo: "#5B5BF7", bleu: "#3B82F6", cyan: "#22D3EE", lilas: "#C9CCF5" };

export const STYLE = `
  @font-face { font-family: Outfit; font-weight: 100 900; src: url(${donnees(join(ICI, "police/Outfit-latin.woff2"), "font/woff2")}) format("woff2"); }
  * { box-sizing: border-box; margin: 0; padding: 0; }
  body { font-family: Outfit, sans-serif; color: #fff; overflow: hidden; position: relative; -webkit-font-smoothing: antialiased; }
  .plein { position: absolute; inset: 0; }
  img, svg { display: block; }
`;

/** Ondes de la voix : des cercles qui partent de (x, y). */
export const ondes = (l, h, x, y, rayons, trait) =>
  `<svg class="plein" viewBox="0 0 ${l} ${h}" width="${l}" height="${h}">${rayons.map((r, i) =>
    `<circle cx="${x}" cy="${y}" r="${r}" fill="#fff" fill-opacity=".035" stroke="#fff" stroke-opacity="${(0.2 - i * 0.03).toFixed(2)}" stroke-width="${trait}"/>`).join("")}</svg>`;

/** La voix : des barres rondes de [hauteurs], centrées sur [y]. */
export const barres = (hauteurs, x, y, pas, largeur) => hauteurs.map((h, i) =>
  `<i style="position:absolute;left:${x + i * pas}px;top:${y - h / 2}px;width:${largeur}px;height:${h}px;border-radius:${largeur}px;background:#fff"></i>`).join("");

/** L'heure, le réseau et la batterie, en haut d'un téléphone. */
export const heure = (couleur) => `<div class="etat" style="color:${couleur}"><span>9:30</span><i></i>${icone("ic_network")}
  <svg viewBox="0 0 24 24" fill="currentColor"><path d="M2 21 L21 2 V21 Z"/></svg>
  <svg viewBox="0 0 24 24" fill="currentColor"><path d="M8 4 h1.5 V2.8 a.8.8 0 0 1 .8-.8 h3.4 a.8.8 0 0 1 .8.8 V4 H16 a1.5 1.5 0 0 1 1.5 1.5 v15 A1.5 1.5 0 0 1 16 22 H8 a1.5 1.5 0 0 1-1.5-1.5 v-15 A1.5 1.5 0 0 1 8 4z"/></svg></div>`;
