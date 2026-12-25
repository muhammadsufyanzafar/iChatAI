// The panel's calculations, kept free of page code so they can be tested (test/panel.test.ts).

/** Failure codes from src/chat.ts: what happened, and what the owner can do. Codes not listed here are not failures. */
export const errorText = {
  no_reply: ["The model sent no text", "People were not charged. If it happens often, choose another model or a backup."],
  provider_400: ["The model refused the request", "Often a photo sent to a model that cannot read photos."],
  provider_403: ["Blocked by the provider's content filter", "Usually caused by what the person wrote."],
  provider_404: ["Model not found", "It may have been retired. Check its ID, or hide it."],
  provider_timeout: ["The model took too long", "Set a backup model for it."],
  provider_429: ["The model is busy", "Free models are shared by everyone. Set a backup model."],
  provider_unreachable: ["OpenRouter could not be reached", "Usually passes by itself."],
  provider_credits: ["OpenRouter account out of money", "Add credits at openrouter.ai."],
  shared_daily_limit: ["Today's free AI replies are used up", "Buying credits at OpenRouter raises the daily limit. A paid backup model also helps."],
  server_key: ["OpenRouter rejected the key", "Set a new OPENROUTER_API_KEY. The setup guide shows how."],
  provider_500: ["The provider had an error", "Set a backup model."],
  provider_502: ["The provider had an error", "Set a backup model."],
  provider_503: ["No provider available for the model", "Set a backup model."],
  internal_error: ["The server itself failed", "Look at the logs in your Cloudflare dashboard."],
};

const isFailure = (m) => m.code in errorText || m.code.startsWith("provider_");
const isReply = (m) => m.code === "ok";
const sum = (list, f) => list.reduce((n, x) => n + f(x), 0);

/** One sentence that says whether the app works right now. */
export function statusLine({ metrics, key, thisHour }, maintenance) {
  if (maintenance) return { level: "off", title: "Maintenance mode is on", detail: "Nobody can send messages until you turn it off below." };
  if (key.state === "missing") return { level: "bad", title: "The app cannot answer yet", detail: "The OpenRouter key is not set. The setup guide shows how to add it." };
  if (key.state === "rejected") return { level: "bad", title: "The app cannot answer", detail: "OpenRouter rejects the key. Set a new one with the setup guide." };
  if (key.freeRequests && key.freeRequests.remaining <= 0) {
    return { level: "bad", title: "Today's free AI replies are used up", detail: "Free models start working again after midnight UTC. Paid models still answer." };
  }
  const recent = metrics.filter((m) => m.hour > thisHour - 3);
  const ok = sum(recent.filter(isReply), (m) => m.count);
  const failed = sum(recent.filter(isFailure), (m) => m.count);
  if (failed >= 3 && failed / (ok + failed) > 0.2) {
    return { level: "bad", title: `${Math.round((failed / (ok + failed)) * 100)}% of messages are failing`, detail: "Measured over the last 3 hours. The reasons are listed under What went wrong." };
  }
  if (key.state === "unreachable") return { level: "bad", title: "OpenRouter is not responding", detail: "The app depends on it for replies. This usually passes by itself." };
  if (ok + failed === 0) return { level: "off", title: "Ready, but quiet", detail: "No messages in the last 3 hours." };
  return { level: "good", title: "Everything is working", detail: `${ok} ${ok === 1 ? "reply" : "replies"} in the last 3 hours, ${failed} failed.` };
}

/** Chart columns: 24 single hours, or 28 blocks of 6 hours for 7 days. */
export function byHour({ metrics, hours, thisHour }) {
  const size = hours > 24 ? 6 : 1;
  const count = hours / size;
  return Array.from({ length: count }, (_, i) => {
    const from = thisHour - hours + 1 + i * size;
    const inside = metrics.filter((m) => m.hour >= from && m.hour < from + size);
    const at = new Date(from * 3_600_000);
    const time = at.toLocaleTimeString(undefined, { hour: "2-digit", minute: "2-digit" });
    const day = at.toLocaleDateString(undefined, { weekday: "short", day: "numeric" });
    return {
      label: size === 1 ? `${day}, ${time}` : `${day}, from ${time}`,
      tick: i % 4 === 0 ? (size === 1 ? time : day) : null,
      ok: sum(inside.filter(isReply), (m) => m.count),
      failed: sum(inside.filter(isFailure), (m) => m.count),
    };
  });
}

export function byModel(metrics) {
  const rows = new Map();
  for (const m of metrics) {
    if (m.model === "app-check" || m.model === "server" || !(isReply(m) || isFailure(m))) continue;
    const row = rows.get(m.model) ?? { model: m.model, ok: 0, failed: 0, latencyMs: 0, tokens: 0 };
    if (isReply(m)) { row.ok += m.count; row.latencyMs += m.latencyMs; row.tokens += m.promptTokens + m.completionTokens; } else row.failed += m.count;
    rows.set(m.model, row);
  }
  return [...rows.values()].sort((a, b) => b.ok + b.failed - a.ok - a.failed);
}

/** Readable differences between two saved versions. List entries are matched by id, so moving one is not "everything changed". */
export function diff(a, b, path = "") {
  if (JSON.stringify(a) === JSON.stringify(b)) return [];
  const show = (v) => { const s = typeof v === "string" ? `“${v}”` : JSON.stringify(v); return s.length > 120 ? `${s.slice(0, 120)}…` : s; };
  const plain = (v) => typeof v !== "object" || v === null;
  if (plain(a) || plain(b) || Array.isArray(a) !== Array.isArray(b)) return [`${path || "value"}: ${show(a)} is now ${show(b)}`];
  const name = (x, i) => (Array.isArray(a) ? String(x?.id ?? x?.question ?? i + 1) : i);
  const entries = (o) => new Map(Array.isArray(o) ? o.map((x, i) => [name(x, i), x]) : Object.entries(o));
  const [left, right] = [entries(a), entries(b)];
  const out = [];
  for (const key of new Set([...left.keys(), ...right.keys()])) {
    const at = path ? `${path}, ${key}` : key;
    if (!left.has(key)) out.push(plain(right.get(key)) ? `${at}: ${show(right.get(key))}` : `${at}: added`);
    else if (!right.has(key)) out.push(`${at}: removed`);
    else out.push(...diff(left.get(key), right.get(key), at));
  }
  return out.length ? out : [`${path || "list"}: order changed`];
}

// ---------------------------------------------------------------- models

const blank = { description: "", enabled: true, recommended: false, credits: 0, fallbackId: "", contextLength: null, maxOutputTokens: null, supportsVision: null, isFree: null };

export function fromCatalogue(m) {
  const [input, output] = [Number(m.pricing?.prompt), Number(m.pricing?.completion)];
  const isFree = input === 0 && output === 0;
  const dollars = (n) => `$${(n * 1e6).toFixed(2)}`;
  return {
    model: {
      ...blank, id: m.id, name: (m.name ?? m.id).replace(/^[^:]+: /, "").replace(/ \(free\)$/i, "").slice(0, 60), isFree,
      contextLength: m.context_length ?? null, maxOutputTokens: m.top_provider?.max_completion_tokens ?? null,
      supportsVision: (m.architecture?.input_modalities ?? []).includes("image"),
    },
    // Negative prices mean "depends on the model it picks".
    price: isFree ? "Costs you nothing" : input < 0 ? "Price varies" : `Costs you ${dollars(input)} in and ${dollars(output)} out per million tokens`,
  };
}

/** Reads the ai_models value older app versions used. Only known fields are copied, so keys inside it are dropped. */
export function fromFirebaseJson(text, existing) {
  let list;
  try { list = JSON.parse(text); } catch { throw new Error("This is not valid JSON. Copy the whole value, including the brackets."); }
  if (!Array.isArray(list)) throw new Error("Expected a list of models, starting with [");
  const models = list.map((m) => ({
    ...blank, id: String(m.id ?? "").trim(), name: String(m.name ?? m.id ?? "").slice(0, 60), description: String(m.description ?? "").slice(0, 160),
    recommended: m.isRecommended === true, contextLength: m.contextLength ?? null, maxOutputTokens: m.maxOutputTokens ?? null,
    supportsVision: m.supportsVision ?? null, isFree: m.isFree ?? null,
  })).filter((m, i, all) => m.id.includes("/") && ![...existing, ...all.slice(0, i)].some((x) => x.id === m.id));
  if (!models.length) throw new Error("No new models found in it.");
  return models;
}
