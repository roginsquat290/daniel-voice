import { DurableObject } from "cloudflare:workers";
import { answer, probe } from "./relais.js";
import { Ledger } from "./compteur.js";

/** Un seul compteur pour tout le relais, rangé dans la petite base de données que Cloudflare lui donne. */
export class Compteur extends DurableObject {
  constructor(ctx, env) {
    super(ctx, env);
    const sql = ctx.storage.sql;
    sql.exec("CREATE TABLE IF NOT EXISTS c (k TEXT PRIMARY KEY, v TEXT)");
    this.ledger = new Ledger({
      get: (k) => sql.exec("SELECT v FROM c WHERE k = ?", k).toArray()[0]?.v,
      set: (k, v) => { sql.exec("INSERT INTO c (k, v) VALUES (?, ?) ON CONFLICT (k) DO UPDATE SET v = excluded.v", k, v); },
      clear: () => { sql.exec("DELETE FROM c"); }
    }, env.GEMINI_KEY, () => probe(env));
  }
  async take(person, address, most) {
    const refused = await this.ledger.take(person, address, most);
    // Rien ne reste après minuit, même si personne ne revient
    if (await this.ctx.storage.getAlarm() === null) await this.ctx.storage.setAlarm(this.ledger.midnight());
    return refused;
  }
  async alarm() {
    const next = this.ledger.sweep();
    if (next) await this.ctx.storage.setAlarm(next);
  }
  used() { return this.ledger.used(); }
  key() { return this.ledger.key(); }
}

export default {
  fetch: (request, env) => answer(request, env, env.COMPTEUR.get(env.COMPTEUR.idFromName("jour")))
};
