/*
 * Les demandes du jour : par téléphone, par connexion, et en tout. Les numéros et les adresses ne sont pas gardés : seulement une
 * empreinte, faite avec un secret tiré au hasard chaque jour. À minuit (heure universelle), tout est effacé, même si personne ne revient.
 * Cloudflare garde encore de quoi restaurer cette base pendant 30 jours au plus. Le relais ne s'en sert pas.
 */

const hex = (bytes) => [...new Uint8Array(bytes)].map((b) => b.toString(16).padStart(2, "0")).join("");

/** [store] : get(nom), set(nom, valeur) et clear(). [probe] : demande à Google si la clé marche. [now] : l'heure, remplacée pendant les tests. */
export class Ledger {
  constructor(store, probe, now = Date.now) { this.store = store; this.probe = probe; this.now = now; this.checked = null; }

  day() { return new Date(this.now()).toISOString().slice(0, 10); }

  /** Le prochain minuit. */
  midnight() { const d = new Date(this.now()); return Date.UTC(d.getUTCFullYear(), d.getUTCMonth(), d.getUTCDate() + 1); }

  /** Réveillé à minuit : efface ce qui reste de la veille. Rend l'heure du prochain passage, ou null s'il ne reste rien. */
  sweep() {
    if (this.store.get("jour") !== this.day()) this.store.clear();
    return this.store.get("jour") ? this.midnight() : null;
  }

  today() {
    const day = this.day();
    if (this.store.get("jour") !== day) {
      this.store.clear();
      // Le jour en dernier : si une écriture rate, tout est refait à la demande suivante, et aucune empreinte ne se fait sans secret
      this.store.set("secret", hex(crypto.getRandomValues(new Uint8Array(16))));
      this.store.set("jour", day);
    }
  }

  async mark(kind, value) { return kind + ":" + hex(await crypto.subtle.digest("SHA-256", new TextEncoder().encode(this.store.get("secret") + kind + value))).slice(0, 24); }

  used() { this.today(); return Number(this.store.get("total") ?? 0); }

  /** Compte une demande. Rend null si elle est permise ; sinon la limite atteinte : personne, adresse ou jour. */
  async take(person, address, most) {
    let day, who, from;
    do {
      this.today();
      day = this.store.get("jour");
      who = await this.mark("personne", person);
      from = await this.mark("adresse", address);
      // À partir d'ici, rien n'attend : deux demandes ne peuvent pas se croiser. Si minuit vient de passer, les empreintes sont à refaire.
      this.today();
    } while (this.store.get("jour") !== day);
    const n = (k) => Number(this.store.get(k) ?? 0);
    if (n("total") >= most.day) return "jour";
    if (n(who) >= most.person) return "personne";
    if (address && n(from) >= most.address) return "adresse";
    for (const k of address ? ["total", who, from] : ["total", who]) this.store.set(k, String(n(k) + 1));
    return null;
  }

  /** L'état de la clé, demandé à Google au plus une fois par minute. */
  key() {
    if (!this.checked || this.now() - this.checked.at > 60_000) this.checked = { at: this.now(), works: this.probe() };
    return this.checked.works;
  }
}
