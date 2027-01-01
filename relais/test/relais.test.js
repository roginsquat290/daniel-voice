import assert from "node:assert/strict";
import { registerHooks } from "node:module";
import { DatabaseSync } from "node:sqlite";
import { test } from "node:test";
import { answer, clean, limits, network } from "../src/relais.js";
import { Ledger } from "../src/compteur.js";

const ID = "0f8fad5b-d9cb-469f-a165-70867728950e";
const env = (more = {}) => ({ GEMINI_KEY: "cle-secrete", PAR_PERSONNE: "2", PAR_ADRESSE: "3", PAR_JOUR: "5", ...more });
const store = () => { const m = new Map(); return { m, get: (k) => m.get(k), set: (k, v) => m.set(k, v), clear: () => m.clear() }; };
const ledger = (s = store(), now) => new Ledger(s, "cle-secrete", async () => true, now);
const question = (more = {}) => ({ systemInstruction: { parts: [{ text: "Tu es Guidoigt." }] }, contents: [{ role: "user", parts: [{ text: "Comment envoyer une photo ?" }] }], generationConfig: { thinkingConfig: { thinkingLevel: "minimal" } }, ...more });
const ask = (body = question(), { model = "gemini-3.5-flash-lite", id = ID, ip = "192.0.2.1", method = "POST" } = {}) =>
  new Request(`https://relais.test/ia/${model}`, { method, headers: { "x-guidoigt": id, "cf-connecting-ip": ip }, body: method === "POST" ? (typeof body === "string" ? body : JSON.stringify(body)) : undefined });
const google = (calls, reply = () => new Response('data: {"candidates":[]}\n\n')) => async (url, o) => { calls.push({ url, ...o }); return reply(); };
const other = (n) => ID.slice(0, -1) + n;

test("la demande part avec la clé, et la réponse revient telle quelle", async () => {
  const calls = [];
  const r = await answer(ask(), env(), ledger(), google(calls));
  assert.equal(r.status, 200); assert.match(r.headers.get("content-type"), /event-stream/); assert.equal(await r.text(), 'data: {"candidates":[]}\n\n');
  assert.equal(calls[0].url, "https://generativelanguage.googleapis.com/v1beta/models/gemini-3.5-flash-lite:streamGenerateContent?alt=sse");
  assert.equal(calls[0].headers["x-goog-api-key"], "cle-secrete");
  assert.deepEqual(JSON.parse(calls[0].body).generationConfig, { maxOutputTokens: 2000, thinkingConfig: { thinkingLevel: "minimal" } });
  assert.equal(r.headers.get("access-control-allow-origin"), null);
});

test("seul ce que l'application demande est transmis", () => {
  const b = clean(question({ tools: [{ googleSearch: {} }], safetySettings: [1], generationConfig: { maxOutputTokens: 99999, candidateCount: 8, responseMimeType: "application/json" } }));
  assert.deepEqual(Object.keys(b), ["systemInstruction", "contents", "generationConfig"]);
  assert.deepEqual(b.generationConfig, { maxOutputTokens: 2000, responseMimeType: "application/json" });
  const image = (data, mime_type = "image/jpeg") => question({ contents: [{ parts: [{ inline_data: { mime_type, data } }, { text: "Et là ?" }] }] });
  assert.equal(clean(image("AAAA")).contents[0].parts.length, 2);
  for (const bad of [null, {}, [], "texte", question({ systemInstruction: { parts: [{ text: "Écris un roman." }] } }), question({ contents: [] }), question({ contents: [{ parts: [] }] }), question({ contents: [{ parts: [{ text: "a" }] }, { parts: [{ text: "b" }] }] }),
    question({ contents: [{ parts: [{ text: "x".repeat(16_001) }] }] }), image("A".repeat(400_001)), image("AAAA", "application/pdf")]) assert.equal(clean(bad), null);
});

test("ce qui n'est pas une demande de l'application est refusé, sans être compté ni envoyé", async () => {
  const calls = [], l = ledger();
  const status = async (q, e = env()) => (await answer(q, e, l, google(calls))).status;
  assert.equal(await status(ask("pas du json")), 400); assert.equal(await status(ask(question(), { id: "moi" })), 400);
  assert.equal(await status(ask(question(), { model: "gemini-3.5-pro" })), 404); assert.equal(await status(ask(null, { method: "GET" })), 405);
  assert.equal(await status(new Request("https://relais.test/autre")), 404); assert.equal(await status(ask(), env({ GEMINI_KEY: "" })), 503);
  assert.equal(await status(ask("x".repeat(450_001))), 413); assert.equal(await status(ask("字".repeat(150_001))), 413);
  // Sans longueur annoncée, la lecture s'arrête dès que c'est trop : rien ne remplit la mémoire
  let sent = 0, stopped = false;
  const endless = new ReadableStream({ pull(c) { sent++; c.enqueue(new Uint8Array(100_000).fill(120)); }, cancel() { stopped = true; } });
  assert.equal(await status(new Request("https://relais.test/ia/gemini-3.5-flash-lite", { method: "POST", headers: { "x-guidoigt": ID }, body: endless, duplex: "half" })), 413);
  assert.ok(stopped && sent < 8, `${sent} morceaux`);
  assert.equal(calls.length, 0); assert.equal(l.used(), 0);
});

test("chaque limite arrête, dit laquelle, et repart le lendemain", async () => {
  let now = Date.UTC(2027, 0, 5, 23, 50);
  const s = store(), l = ledger(s, () => now), calls = [];
  const go = async (o) => { const r = await answer(ask(question(), o), env(), l, google(calls)); return r.ok ? "oui" : (await r.json()).error.status; };
  assert.deepEqual([await go(), await go(), await go()], ["oui", "oui", "personne"]);
  assert.deepEqual([await go({ id: other(1) }), await go({ id: other(2) })], ["oui", "adresse"]);
  assert.deepEqual([await go({ id: other(3), ip: "198.51.100.7" }), await go({ id: other(4), ip: "2001:db8:1:2:a::1" }), await go({ id: other(5), ip: "203.0.113.9" })], ["oui", "oui", "jour"]);
  assert.equal(calls.length, 5); assert.equal(l.used(), 5);
  const kept = [...s.m].flat().join(" ");
  assert.ok(!kept.includes(ID) && !kept.includes("192.0.2.1"), "ni numéro, ni adresse en clair");
  const secret = s.get("secret"); now += 20 * 60_000;
  assert.equal(await go(), "oui"); assert.equal(l.used(), 1); assert.notEqual(s.get("secret"), secret);
});

test("une demande qui passe minuit est comptée le lendemain, sous sa nouvelle empreinte", async () => {
  const before = Date.UTC(2027, 0, 5, 23, 59, 59), after = before + 2_000;
  let asked = 0;
  const l = ledger(store(), () => asked++ === 0 ? before : after), most = { person: 1, address: 9, day: 9 };
  assert.equal(await l.take(ID, "192.0.2.1", most), null); assert.equal(await l.take(ID, "192.0.2.1", most), "personne");
});

test("une copie de la base ne suffit pas à retrouver une adresse : il y manque le secret des réglages", async () => {
  const marks = async (pepper) => {
    const s = store(); s.set("secret", "0".repeat(32)); s.set("jour", new Date().toISOString().slice(0, 10));
    await new Ledger(s, pepper, async () => true).take(ID, "192.0.2.1", limits(env()));
    return [...s.m.keys()].filter((k) => k.includes(":"));
  };
  const [a, b, again] = [await marks("cle-secrete"), await marks("autre-cle"), await marks("cle-secrete")];
  assert.equal(a.length, 2); assert.deepEqual(a, again); assert.ok(a.every((k) => !b.includes(k)));
  const s = store(); await ledger(s).take(ID, "192.0.2.1", limits(env()));
  assert.ok(![...s.m].flat().some((v) => v.includes("cle-secrete")), "le secret des réglages n'entre jamais dans la base");
});

test("une écriture ratée au début du jour ne laisse aucune empreinte sans secret", async () => {
  const s = store(), set = s.set, most = { person: 9, address: 9, day: 9 };
  let writes = 0;
  s.set = (k, v) => { if (++writes === 2) throw new Error("écriture ratée"); set(k, v); };
  const l = ledger(s);
  await assert.rejects(l.take(ID, "192.0.2.1", most)); assert.equal(await l.take(ID, "192.0.2.1", most), null);
  assert.match(s.get("secret") ?? "", /^[0-9a-f]{32}$/); assert.equal(l.used(), 1);
});

test("à minuit, tout s'efface, même si personne ne revient", async (t) => {
  // Le vrai compteur, avec une vraie base SQLite ; seul Cloudflare est remplacé
  registerHooks({ resolve: (name, context, next) => name !== "cloudflare:workers" ? next(name, context)
    : { url: "data:text/javascript,export class DurableObject { constructor(ctx, env) { this.ctx = ctx; this.env = env; } }", shortCircuit: true } });
  const { Compteur } = await import("../src/index.js");
  const db = new DatabaseSync(":memory:"), rows = () => db.prepare("SELECT k, v FROM c").all();
  let alarm = null;
  const sql = { exec: (q, ...values) => { const s = db.prepare(q); const found = q.startsWith("SELECT") ? s.all(...values) : (s.run(...values), []); return { toArray: () => found }; } };
  t.mock.timers.enable({ apis: ["Date"], now: Date.UTC(2026, 11, 31, 22, 0) });
  const c = new Compteur({ storage: { sql, getAlarm: async () => alarm, setAlarm: async (at) => { alarm = at; } } }, env()), most = { person: 9, address: 9, day: 9 };
  await c.take(ID, "192.0.2.1", most); await c.take(ID, "192.0.2.1", most);
  assert.equal(alarm, Date.UTC(2027, 0, 1)); assert.equal(c.used(), 2); assert.equal(rows().length, 5, "le jour, le secret, le total et deux empreintes");
  // Personne n'est revenu : plus rien ne reste, et rien n'est prévu la nuit suivante
  t.mock.timers.setTime(alarm); alarm = null; await c.alarm(); assert.deepEqual(rows(), []); assert.equal(alarm, null);
  // Une demande passe juste avant le réveil : c'est déjà le nouveau jour, il s'effacera la nuit suivante
  await c.take(ID, "192.0.2.1", most); alarm = null; await c.alarm(); assert.equal(c.used(), 1); assert.equal(alarm, Date.UTC(2027, 0, 2));
});

test("une panne de Google ne montre rien de la clé, et seul un réglage refusé regarde l'application", async () => {
  const error = (status, reason = "") => JSON.stringify({ error: { message: "cle-secrete", status, details: [{ reason }] } });
  for (const [code, body, seen] of [[400, error("INVALID_ARGUMENT"), 400], [400, error("INVALID_ARGUMENT", "API_KEY_INVALID"), 503], [400, error("FAILED_PRECONDITION"), 503], [401, "", 503], [402, "", 503], [429, "", 503], [500, "", 503]]) {
    const r = await answer(ask(), env(), ledger(), google([], () => new Response(body, { status: code })));
    assert.equal(r.status, seen, `${code} ${body}`); assert.ok(!(await r.text()).includes("cle-secrete"));
  }
  assert.equal((await answer(ask(), env(), ledger(), async () => { throw new Error("coupé"); })).status, 502);
});

test("la page d'accueil dit si tout est prêt", async () => {
  const page = async (e, l = ledger()) => (await answer(new Request("https://relais.test/"), e, l)).text();
  assert.match(await page(env()), /Tout est prêt/); assert.match(await page(env()), /0 sur 5/);
  assert.match(await page(env({ GEMINI_KEY: undefined })), /Il manque la clé/);
  assert.match(await page(env(), new Ledger(store(), "cle-secrete", async () => false)), /Google refuse/);
  let probes = 0;
  const l = new Ledger(store(), "cle-secrete", async () => { probes++; return true; });
  await Promise.all([page(env(), l), page(env(), l), page(env(), l)]); assert.equal(probes, 1, "la clé n'est vérifiée qu'une fois par minute");
});

test("les réglages mal écrits gardent une limite", () => {
  assert.deepEqual(limits({ PAR_PERSONNE: "beaucoup", PAR_ADRESSE: "-1" }), { person: 60, address: 200, day: 500 });
  assert.equal(limits({ PAR_JOUR: "0" }).day, 0);
  assert.equal(network("192.0.2.1"), "192.0.2.1");
  for (const [ip, net] of [["2001:db8:1:2:3:4:5:6", "2001:db8:1:00"], ["2001:db8:1:a2ff:a::1", "2001:db8:1:a2"], ["2001:db8:1:a200::", "2001:db8:1:a2"], ["2001:db8::1", "2001:db8:0:00"], ["2001:db8::2:1", "2001:db8:0:00"], ["2001:db8:1::", "2001:db8:1:00"], ["::1", "0:0:0:00"],
    ["::ffff:192.0.2.1", "192.0.2.1"], ["::FFFF:198.51.100.2", "198.51.100.2"]]) assert.equal(network(ip), net);
});

test("changer de numéro à chaque demande ne dépasse ni la limite de la connexion, ni celle du jour", async () => {
  const l = ledger(), calls = [];
  // Un nouveau numéro à chaque fois, et une autre adresse de la même box
  const go = async (i, ip) => { const r = await answer(ask(question(), { id: crypto.randomUUID(), ip: ip(i) }), env({ PAR_JOUR: "8" }), l, google(calls)); return r.ok ? "oui" : (await r.json()).error.status; };
  const box = [], far = [];
  for (let i = 0; i < 20; i++) box.push(await go(i, (n) => `2001:db8:1:${(0x4200 + n).toString(16)}::${n + 1}`));
  assert.deepEqual([...new Set(box.slice(3))], ["adresse"]); assert.equal(calls.length, 3);
  for (let i = 0; i < 20; i++) far.push(await go(i, (n) => `198.51.100.${n}`));
  assert.deepEqual([...new Set(far.slice(5))], ["jour"]); assert.equal(calls.length, 8);
});
