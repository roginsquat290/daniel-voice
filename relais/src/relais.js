/*
 * Le relais de l'IA incluse. Il reçoit la demande d'un téléphone, la vérifie, y ajoute la clé Gemini et rend la réponse pendant qu'elle
 * s'écrit. Il ne garde ni la demande, ni la réponse, et n'écrit aucun journal. Sans dépendance : essayé par test/relais.test.js avec Node.
 */

const GEMINI = "https://generativelanguage.googleapis.com/v1beta/models";
/** Les deux modèles de l'application (Prefs.DEFAULT_MODEL et CloudAi.spareModel). */
const MODELS = ["gemini-3.5-flash-lite", "gemini-3.1-flash-lite"];
const MOST_BYTES = 450_000;
const MOST_TEXT = 16_000;
const MOST_IMAGE = 400_000;
/** Un trajet entier ou une longue réponse tient largement dedans. */
const MOST_OUT = 2_000;

/** Ce que l'application sait expliquer à la personne. [reason] : personne, adresse, jour, relais, demande. */
const fail = (status, reason, message) => Response.json({ error: { code: status, status: reason, message } }, { status, headers: { "cache-control": "no-store" } });

const text = (v) => typeof v === "string" ? v : "";

/** Refait la demande avec ce qui est permis, et rien d'autre : ni outil, ni autre réglage, ni conversation. Null si ce n'en est pas une. */
export function clean(body) {
  const system = (body?.systemInstruction?.parts ?? []).map((p) => text(p?.text)).join("\n");
  const turns = body?.contents;
  if (!system.includes("Guidoigt") || !Array.isArray(turns) || turns.length !== 1 || !Array.isArray(turns[0]?.parts)) return null;
  const parts = [];
  for (const p of turns[0].parts) {
    const image = p?.inline_data;
    if (image) {
      if (image.mime_type !== "image/jpeg" || !text(image.data) || image.data.length > MOST_IMAGE || parts.some((q) => q.inline_data)) return null;
      parts.push({ inline_data: { mime_type: "image/jpeg", data: image.data } });
    } else if (text(p?.text)) parts.push({ text: p.text });
  }
  const said = parts.map((p) => p.text ?? "").join("");
  if (!said || system.length + said.length > MOST_TEXT) return null;
  const asked = body.generationConfig ?? {};
  const config = { maxOutputTokens: MOST_OUT };
  if (asked.responseMimeType === "application/json") config.responseMimeType = "application/json";
  if (asked.thinkingConfig?.thinkingLevel === "minimal") config.thinkingConfig = { thinkingLevel: "minimal" };
  return { systemInstruction: { parts: [{ text: system }] }, contents: [{ role: "user", parts }], generationConfig: config };
}

/** Une adresse IPv6 change souvent, et une box en reçoit tout un réseau (/56) : ce sont ses 56 premiers bits qui comptent, « :: » déplié. « ::ffff:192.0.2.1 » est une adresse IPv4. */
export const network = (given) => {
  const ip = given.replace(/^::ffff:(?=\d+\.)/i, "");
  if (!ip.includes(":")) return ip;
  const [left, right] = ip.split("::").map((side) => side.split(":").filter(Boolean));
  const zeros = right ? Array(Math.max(0, 8 - left.length - right.length)).fill("0") : [];
  const groups = [...left, ...zeros, ...(right ?? [])];
  return [...groups.slice(0, 3), (groups[3] ?? "").padStart(4, "0").slice(0, 2)].join(":");
};

/** Le texte de la demande. Null s'il dépasse [MOST_BYTES] octets : la lecture s'arrête là, même si la longueur annoncée manque ou ment. */
async function read(request) {
  const pieces = new TextDecoder();
  let size = 0, said = "";
  for await (const piece of request.body ?? []) {
    size += piece.byteLength;
    if (size > MOST_BYTES) return null;
    said += pieces.decode(piece, { stream: true });
  }
  return said + pieces.decode();
}

const limit = (v, otherwise) => { const n = parseInt(v, 10); return n >= 0 ? n : otherwise; };
export const limits = (env) => ({ person: limit(env.PAR_PERSONNE, 60), address: limit(env.PAR_ADRESSE, 200), day: limit(env.PAR_JOUR, 500) });

const SAYS = {
  personne: "La limite du jour est atteinte pour ce téléphone.",
  adresse: "Trop de demandes depuis cette connexion aujourd'hui.",
  jour: "L'IA incluse a atteint sa limite du jour."
};

/** [counter] : compte les demandes ([Compteur]). [send] : fetch, remplacé pendant les tests. */
export async function answer(request, env, counter, send = fetch) {
  const path = new URL(request.url).pathname;
  if (path === "/" && request.method === "GET") return state(env, counter);
  const model = path.match(/^\/ia\/([a-z0-9.-]+)$/)?.[1];
  if (!model) return fail(404, "demande", "Rien ici.");
  if (request.method !== "POST") return fail(405, "demande", "POST seulement.");
  if (!MODELS.includes(model)) return fail(404, "demande", "Modèle inconnu.");
  const person = request.headers.get("x-guidoigt") ?? "";
  if (!/^[0-9a-f]{8}(-[0-9a-f]{4}){3}-[0-9a-f]{12}$/.test(person)) return fail(400, "demande", "Il manque le numéro du téléphone.");
  if (!env.GEMINI_KEY) return fail(503, "relais", "Le relais n'a pas de clé.");
  const raw = Number(request.headers.get("content-length")) > MOST_BYTES ? null : await read(request);
  if (raw === null) return fail(413, "demande", "Demande trop longue.");
  let body = null;
  try { body = clean(JSON.parse(raw)); } catch { /* ce n'est pas du JSON */ }
  if (!body) return fail(400, "demande", "Demande illisible.");

  // Le numéro est tiré au hasard par le téléphone, pour ne rien dire de lui : il partage l'IA entre les personnes, mais n'arrête pas un abus.
  // C'est le rôle des deux autres limites : la connexion, que donne Cloudflare et que l'on ne choisit pas, et le total du jour.
  const refused = await counter.take(person, network(request.headers.get("cf-connecting-ip") ?? ""), limits(env));
  if (refused) return fail(429, refused, SAYS[refused]);

  let r;
  try {
    r = await send(`${GEMINI}/${model}:streamGenerateContent?alt=sse`, { method: "POST", headers: { "content-type": "application/json", "x-goog-api-key": env.GEMINI_KEY }, body: JSON.stringify(body) });
  } catch {
    return fail(502, "relais", "Google ne répond pas.");
  }
  if (!r.ok) {
    const why = await r.text().catch(() => "");
    // Ce modèle refuse un réglage : l'application réessaie sans lui. Le reste, une clé refusée (400 aussi) comprise, ne regarde que la personne qui tient le relais.
    const ours = r.status === 400 && why.includes("INVALID_ARGUMENT") && !why.includes("API_KEY");
    return ours ? fail(400, "demande", "Gemini refuse cette demande.") : fail(503, "relais", `Gemini n'est pas disponible (${r.status}).`);
  }
  return new Response(r.body, { headers: { "content-type": "text/event-stream; charset=utf-8", "cache-control": "no-store" } });
}

/** La clé marche-t-elle ? Google le dit sans rien faire payer. */
export async function probe(env, send = fetch) {
  try { return (await send(`${GEMINI}?pageSize=1`, { headers: { "x-goog-api-key": env.GEMINI_KEY } })).ok; } catch { return false; }
}

/** La page d'accueil du relais : de quoi vérifier, depuis un téléphone, que tout est prêt. */
async function state(env, counter) {
  const key = !env.GEMINI_KEY ? "Il manque la clé Gemini : ajoute GEMINI_KEY dans les réglages du relais."
    : await counter.key() ? "Tout est prêt : la clé Gemini marche." : "Google refuse la clé Gemini, ou ne répond pas.";
  const page = `<!doctype html><html lang="fr"><meta charset="utf-8"><meta name="viewport" content="width=device-width"><title>Relais de Guidoigt</title>` +
    `<body style="font:20px/1.5 system-ui;max-width:32rem;margin:2rem auto;padding:0 1rem;background:#FBF6EC;color:#12332B"><h1>Relais de Guidoigt</h1><p>${key}</p><p>Demandes aujourd'hui : ${await counter.used()} sur ${limits(env).day}.</p></body></html>`;
  return new Response(page, { headers: { "content-type": "text/html; charset=utf-8", "cache-control": "no-store", "content-security-policy": "default-src 'none'; style-src 'unsafe-inline'" } });
}
