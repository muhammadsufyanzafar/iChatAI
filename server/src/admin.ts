import { currentAdmin, signInAdmin, signOutCookie } from "./auth";
import { count, openRouter } from "./chat";
import { FEATURES, loadConfig, logHistory, type Section, SECTIONS, saveSection } from "./config";
import { type Env, HttpError, json, readJson } from "./env";

const DAY_MS = 86_400_000;
const notFound = () => new HttpError(404, "not_found", "Not found");

export async function admin(req: Request, env: Env, url: URL): Promise<Response> {
  const [area, id, action] = url.pathname.slice("/admin/api/".length).split("/").map(decodeURIComponent);
  const write = req.method !== "GET";
  // Cookies are SameSite=Strict; the origin check covers browsers that ignore it.
  if (write && req.headers.get("origin") !== url.origin) throw new HttpError(403, "bad_origin", "Open the panel from its own address");

  if (area === "login" && write) {
    const { success } = await env.IP_LIMIT.limit({ key: `login:${req.headers.get("cf-connecting-ip") ?? ""}` });
    if (!success) throw new HttpError(429, "too_fast", "Too many attempts. Wait a minute.");
    const cookie = await signInAdmin(env, (await readJson(req, 10_000)).credential);
    return json({ ok: true }, 200, { "set-cookie": cookie });
  }
  if (area === "logout" && write) return json({ ok: true }, 200, { "set-cookie": signOutCookie });

  const email = await currentAdmin(req, env);
  if (area === "session") return json({ email, clientId: env.GOOGLE_WEB_CLIENT_ID });
  if (!email) throw new HttpError(401, "signed_out", "Sign in again");

  switch (`${req.method} ${area}`) {
    case "GET state": {
      const { config, versions } = await loadConfig(env, true);
      return json({ config, versions, featureKeys: FEATURES });
    }
    case "PUT config": {
      if (!SECTIONS.includes(id as Section)) throw notFound();
      const body = await readJson(req, 1_000_000);
      if (!Number.isInteger(body.version)) throw new HttpError(400, "bad_request", "version is required");
      return json({ version: await saveSection(env, id as Section, body.value, body.version as number, email) });
    }
    case "GET history": {
      const { results } = await env.DB.prepare("SELECT id, section, version, admin, created_at AS at, value FROM history ORDER BY id DESC LIMIT 100").all();
      return json({ history: results });
    }
    case "POST history": {
      const row = await env.DB.prepare("SELECT section, value FROM history WHERE id = ?").bind(Number(id)).first<{ section: Section; value: string }>();
      if (!row || action !== "restore" || !SECTIONS.includes(row.section)) throw notFound();
      const { versions } = await loadConfig(env, true);
      return json({ section: row.section, version: await saveSection(env, row.section, JSON.parse(row.value), versions[row.section], email) });
    }
    case "GET health": return json(await health(env, url));
    case "GET users": return json(await users(env, url.searchParams.get("q") ?? ""));
    case "POST users": return json(await changeUser(env, id ?? "", await readJson(req, 2_000), email));
    case "GET inbox": {
      const { results } = await env.DB.prepare("SELECT id, kind, uid, created_at AS at, title, model, body, excerpt, done FROM inbox ORDER BY done, id DESC LIMIT 200").all();
      return json({ inbox: results });
    }
    case "POST inbox": {
      const done = (await readJson(req, 100)).done === true ? 1 : 0;
      const { meta } = await env.DB.prepare("UPDATE inbox SET done = ? WHERE id = ?").bind(done, Number(id)).run();
      if (meta.changes === 0) throw notFound();
      return json({ ok: true });
    }
    case "POST test": return json(await testModel(env, (await readJson(req, 500)).model));
    default: throw notFound();
  }
}

// ---------------------------------------------------------------- health

async function health(env: Env, url: URL) {
  const hours = url.searchParams.get("range") === "7d" ? 168 : 24;
  const now = Date.now();
  const thisHour = Math.floor(now / 3_600_000);
  const [metrics, totals, key] = await Promise.all([
    env.DB.prepare("SELECT hour, model, code, count, latency_ms AS latencyMs, prompt_tokens AS promptTokens, completion_tokens AS completionTokens FROM metrics WHERE hour > ? ORDER BY hour")
      .bind(thisHour - hours).all(),
    env.DB.prepare("SELECT COUNT(*) AS users, COALESCE(SUM(last_seen > ?1), 0) AS activeToday, COALESCE(SUM(credits), 0) AS credits FROM users").bind(now - DAY_MS).first(),
    keyStatus(env),
  ]);
  return {
    hours, thisHour, metrics: metrics.results, totals, key,
    // Presence only. Values never leave the server.
    secrets: {
      OPENROUTER_API_KEY: !!env.OPENROUTER_API_KEY, SESSION_SECRET: !!env.SESSION_SECRET, ADMIN_EMAILS: !!env.ADMIN_EMAILS,
      GITHUB_TOKEN: !!env.GITHUB_TOKEN, GITHUB_REPO: !!env.GITHUB_REPO,
    },
  };
}

async function keyStatus(env: Env) {
  if (!env.OPENROUTER_API_KEY) return { state: "missing" };
  try {
    const res = await openRouter(env, "key", { signal: AbortSignal.timeout(8_000) });
    if (!res.ok) return { state: res.status === 401 ? "rejected" : "unreachable" };
    const { data } = (await res.json()) as { data: Record<string, unknown> };
    return {
      state: "ok",
      spentToday: data.usage_daily ?? null,
      limit: data.limit ?? null,
      limitRemaining: data.limit_remaining ?? null,
      freeRequests: data.free_model_daily_requests ?? null,
    };
  } catch {
    return { state: "unreachable" };
  }
}

/** One tiny real request, so the owner sees that a model works before showing it to users. */
async function testModel(env: Env, model: unknown) {
  if (typeof model !== "string" || !model) throw new HttpError(400, "bad_request", "model is required");
  const started = Date.now();
  try {
    const res = await openRouter(env, "chat/completions", {
      method: "POST", signal: AbortSignal.timeout(30_000),
      body: JSON.stringify({ model, messages: [{ role: "user", content: "Reply with the word OK." }], max_tokens: 200 }),
    });
    const data = (await res.json().catch(() => ({}))) as { error?: { message?: string }; model?: string; choices?: { error?: { message?: string } }[] };
    const error = data.error?.message ?? data.choices?.[0]?.error?.message ?? (res.ok && data.choices?.length ? null : `Error ${res.status}`);
    await count(env, model, error ? "test_failed" : "test_ok", Date.now() - started);
    return { ok: !error, ms: Date.now() - started, answeredBy: data.model ?? null, error };
  } catch {
    return { ok: false, ms: Date.now() - started, answeredBy: null, error: "No answer within 30 seconds" };
  }
}

// ---------------------------------------------------------------- users

async function users(env: Env, q: string) {
  const { results } = await env.DB.prepare(`SELECT uid, created_at AS createdAt, last_seen AS lastSeen, blocked, credits, messages, streak
      FROM users WHERE uid LIKE ? ESCAPE '\\' ORDER BY last_seen DESC LIMIT 100`)
    .bind(`${q.trim().replace(/[\\%_]/g, "\\$&")}%`).all();
  return { users: results };
}

async function changeUser(env: Env, uid: string, body: Record<string, unknown>, email: string) {
  const delta = body.credits ?? 0;
  if (!Number.isInteger(delta) || Math.abs(delta as number) > 1_000_000) throw new HttpError(422, "invalid", "Credits must be a whole number");
  if (body.blocked !== undefined && typeof body.blocked !== "boolean") throw new HttpError(422, "invalid", "blocked must be true or false");
  const [, changed] = await env.DB.batch([
    env.DB.prepare("INSERT INTO ledger (uid, type, amount, created_at) SELECT uid, 'admin', MAX(-credits, ?2), ?3 FROM users WHERE uid = ?1").bind(uid, delta, Date.now()),
    env.DB.prepare("UPDATE users SET credits = MAX(0, credits + ?2), blocked = COALESCE(?3, blocked) WHERE uid = ?1")
      .bind(uid, delta, body.blocked === undefined ? null : Number(body.blocked)),
  ]);
  if (changed!.meta.changes === 0) throw notFound();
  await logHistory(env, "user", 0, JSON.stringify({ uid, ...(delta ? { credits: delta } : {}), ...(body.blocked === undefined ? {} : { blocked: body.blocked }) }), email);
  return { ok: true };
}
