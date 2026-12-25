import { applyD1Migrations, createExecutionContext, waitOnExecutionContext } from "cloudflare:test";
import { env as rawEnv } from "cloudflare:workers";
import { exportJWK, generateKeyPair, SignJWT } from "jose";
import { vi } from "vitest";
import { clearConfigCache, type Config, DEFAULTS, type Section } from "../src/config";
import type { Env } from "../src/env";
import worker from "../src/index";

export const PROJECT = "demo-project";
export const ADMIN = "owner@example.com";
const keys = await generateKeyPair("RS256");
const otherKeys = await generateKeyPair("RS256");
const jwk = { ...(await exportJWK(keys.publicKey)), kid: "k1", alg: "RS256" };

export const env = {
  ...rawEnv,
  FIREBASE_PROJECT_ID: PROJECT,
  FIREBASE_PROJECT_NUMBER: "123",
  GOOGLE_WEB_CLIENT_ID: "client-id",
  OPENROUTER_API_KEY: "sk-server-only",
  SESSION_SECRET: "x".repeat(40),
  ADMIN_EMAILS: `${ADMIN}, second@example.com`,
  DEV_JWKS: JSON.stringify({ keys: [jwk] }),
} as unknown as Env;

export async function reset() {
  await applyD1Migrations(env.DB, (rawEnv as unknown as { TEST_MIGRATIONS: never }).TEST_MIGRATIONS);
  await env.DB.batch(["config", "history", "users", "ledger", "metrics", "inbox"].map((t) => env.DB.prepare(`DELETE FROM ${t}`)));
  clearConfigCache();
}

/** Stores a section directly, as the panel would. */
export async function configure<S extends Section>(section: S, change: Partial<Config[S]> | Config[S]) {
  const value = Array.isArray(change) ? change : { ...DEFAULTS[section], ...change };
  await env.DB.prepare("INSERT OR REPLACE INTO config VALUES (?, ?, 1)").bind(section, JSON.stringify(value)).run();
  clearConfigCache();
}

export const sign = (claims: Record<string, unknown>, iss: string, aud: string, { expired = false, wrongKey = false } = {}) =>
  new SignJWT(claims).setProtectedHeader({ alg: "RS256", kid: "k1" }).setIssuer(iss).setAudience(aud).setIssuedAt()
    .setExpirationTime(expired ? "-1h" : "1h").sign((wrongKey ? otherKeys : keys).privateKey);

export const userToken = (uid: string, provider = "anonymous", opts = {}) =>
  sign({ sub: uid, firebase: { sign_in_provider: provider } }, `https://securetoken.google.com/${PROJECT}`, PROJECT, opts);

export async function call(method: string, path: string, { headers = {}, body, settle = true, using = env }: {
  headers?: Record<string, string>; body?: unknown; settle?: boolean; using?: Env;
} = {}) {
  const ctx = createExecutionContext();
  const req = new Request(`https://api.test${path}`, { method, headers, body: body === undefined ? undefined : JSON.stringify(body) });
  const res = await worker.fetch(req, using, ctx);
  // Read first: a streamed reply only finishes once somebody reads it.
  const text = settle ? await res.text() : "";
  if (settle) await waitOnExecutionContext(ctx);
  const data = () => JSON.parse(text);
  return { res, status: res.status, text, data, ctx };
}

export const as = async (uid: string, method: string, path: string, body?: unknown, headers: Record<string, string> = {}) =>
  call(method, path, { body, headers: { authorization: `Bearer ${await userToken(uid)}`, ...headers } });

export const credits = async (uid: string) =>
  (await env.DB.prepare("SELECT credits FROM users WHERE uid = ?").bind(uid).first<number>("credits"));
export const give = (uid: string, amount: number) =>
  env.DB.prepare("INSERT INTO users (uid, created_at, last_seen, credits) VALUES (?1, 0, 0, ?2) ON CONFLICT DO UPDATE SET credits = ?2").bind(uid, amount).run();

export const sse = (...events: unknown[]) =>
  new Response(events.map((e) => `data: ${typeof e === "string" ? e : JSON.stringify(e)}\n\n`).join(""), { headers: { "content-type": "text/event-stream" } });
export const token = (content: string) => ({ choices: [{ delta: { content } }] });
export const reply = () => sse(token("Hel"), token("lo"), { choices: [{ delta: {}, finish_reason: "stop" }], usage: { prompt_tokens: 12, completion_tokens: 3 } }, "[DONE]");

/** Replaces the AI provider. Returns the requests it received. */
export function provider(...answers: ((body: any) => Response | Promise<Response>)[]) {
  const seen: { url: string; auth: string | null; body: any }[] = [];
  vi.spyOn(globalThis, "fetch").mockImplementation(async (input, init) => {
    const req = new Request(input as RequestInfo, init as RequestInit);
    const text = await req.text();
    const body = text ? JSON.parse(text) : null;
    seen.push({ url: req.url, auth: req.headers.get("authorization"), body });
    return (answers[seen.length - 1] ?? answers.at(-1)!)(body);
  });
  return seen;
}
export const failure = (status: number, message = "nope", headers = {}) => () =>
  new Response(JSON.stringify({ error: { code: status, message } }), { status, headers });
