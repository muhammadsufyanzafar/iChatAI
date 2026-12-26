import { isGenuineApp, requireUser } from "./auth";
import { ATTACHMENT_BYTES, type Config, featureOn, loadConfig, type Model } from "./config";
import { type Kind, reserve, settle } from "./credits";
import { type Env, HttpError, readJson } from "./env";

/** Attachments as base64 (4/3 of their size) plus room for the conversation. */
const MAX_CHAT_CHARS = Math.ceil((ATTACHMENT_BYTES * 4) / 3) + 1_000_000;
const MAX_REPLY_TOKENS = 8_192;
/** Wait for a reply to start. Two attempts fit inside the app's 90 s timeout. A reply that has started is never cut. */
const START_TIMEOUT_MS = 40_000;

export const openRouter = (env: Env, path: string, init: RequestInit = {}) =>
  fetch(`${env.OPENROUTER_BASE_URL ?? "https://openrouter.ai/api/v1"}/${path}`, {
    ...init,
    headers: {
      authorization: `Bearer ${env.OPENROUTER_API_KEY ?? ""}`,
      "content-type": "application/json",
      "http-referer": "com.zafar.ichatai",
      "x-title": "iChatAI",
    },
  });

/** Adds one event to the hourly health counters. */
export function count(env: Env, model: string, code: string, latencyMs = 0, promptTokens = 0, completionTokens = 0) {
  return env.DB.prepare(`INSERT INTO metrics (hour, model, code, count, latency_ms, prompt_tokens, completion_tokens) VALUES (?1, ?2, ?3, 1, ?4, ?5, ?6)
      ON CONFLICT DO UPDATE SET count = count + 1, latency_ms = latency_ms + ?4, prompt_tokens = prompt_tokens + ?5, completion_tokens = completion_tokens + ?6`)
    .bind(Math.floor(Date.now() / 3_600_000), model, code, latencyMs, promptTokens, completionTokens).run();
}

// ---------------------------------------------------------------- request

type Part = { type?: unknown; text?: unknown; image_url?: { url?: unknown }; file?: { filename?: unknown; file_data?: unknown } };

/** Accepts only the shapes the app sends. Attachments must be inline: remote URLs would make the provider fetch them. */
function checkMessages(messages: unknown): { images: boolean; files: boolean } {
  const bad = () => new HttpError(400, "bad_request", "Unsupported message format");
  if (!Array.isArray(messages) || messages.length === 0 || messages.length > 500) throw bad();
  const found = { images: false, files: false };
  for (const m of messages as { role?: unknown; content?: unknown }[]) {
    if (!["system", "user", "assistant"].includes(m?.role as string)) throw bad();
    if (typeof m.content === "string") continue;
    if (!Array.isArray(m.content)) throw bad();
    for (const p of m.content as Part[]) {
      if (p?.type === "text" && typeof p.text === "string") continue;
      if (p?.type === "image_url" && typeof p.image_url?.url === "string" && p.image_url.url.startsWith("data:image/")) found.images = true;
      else if (p?.type === "file" && typeof p.file?.file_data === "string" && p.file.file_data.startsWith("data:application/pdf;base64,")) found.files = true;
      else throw bad();
    }
  }
  return found;
}

const number = (v: unknown, fallback: number, min: number, max: number) =>
  Math.min(max, Math.max(min, typeof v === "number" && Number.isFinite(v) ? v : fallback));

function upstreamBody(body: Record<string, unknown>, model: Model, kind: Kind, files: boolean): string {
  const longest = kind === "summary" ? 700 : Math.min(MAX_REPLY_TOKENS, model.maxOutputTokens ?? MAX_REPLY_TOKENS);
  return JSON.stringify({
    model: model.id,
    messages: body.messages,
    temperature: number(body.temperature, 0.7, 0, 2),
    max_tokens: Math.trunc(number(body.max_tokens, 2_048, 16, longest)),
    stream: body.stream === true,
    usage: { include: true },
    // Named explicitly: the default engine for PDFs is a paid one.
    ...(files ? { plugins: [{ id: "file-parser", pdf: { engine: "cloudflare-ai" } }] } : {}),
  });
}

// ---------------------------------------------------------------- upstream

interface Failure { status: number; reason: string; message: string; headers: Record<string, string> }

async function readFailure(res: Response): Promise<Failure> {
  const text = await res.text().catch(() => "");
  let error: { message?: unknown; code?: unknown; metadata?: { headers?: Record<string, unknown> } } = {};
  try { error = JSON.parse(text).error ?? {}; } catch { /* not JSON: a proxy page */ }
  const message = typeof error.message === "string" ? error.message.slice(0, 300) : `Provider error ${res.status}`;
  const headers: Record<string, string> = {};
  const retryAfter = res.headers.get("retry-after");
  if (retryAfter) headers["retry-after"] = retryAfter;
  const reset = res.headers.get("x-ratelimit-reset") ?? error.metadata?.headers?.["X-RateLimit-Reset"];
  if (reset) headers["x-ratelimit-reset"] = String(reset);

  // 401 is our key, not the user's sign-in: never let the app think it was signed out.
  if (res.status === 401) return { status: 503, reason: "server_key", message: "The AI service is not configured correctly", headers };
  if (res.status === 402) return { status: 402, reason: "provider_credits", message, headers };
  if (res.status === 429 && /per[- ]day/i.test(message)) return { status: 429, reason: "shared_daily_limit", message, headers };
  return { status: res.status, reason: `provider_${res.status}`, message, headers };
}

const canFallBack = (f: Failure, backup: Model) =>
  f.reason === "shared_daily_limit" ? backup.isFree === false : [402, 404, 408, 429].includes(f.status) || f.status >= 500;

/** Sends to the chosen model, then to its backup when the failure is one another model could survive. */
async function callModels(env: Env, body: Record<string, unknown>, models: Model[], kind: Kind, files: boolean) {
  let failure: Failure | null = null;
  for (const model of models) {
    if (failure && !canFallBack(failure, model)) break;
    const start = new AbortController();
    const timer = setTimeout(() => start.abort(), START_TIMEOUT_MS);
    try {
      const res = await openRouter(env, "chat/completions", { method: "POST", body: upstreamBody(body, model, kind, files), signal: start.signal });
      if (res.ok && res.body) return { model, res };
      failure = await readFailure(res);
    } catch {
      failure = start.signal.aborted
        ? { status: 408, reason: "provider_timeout", message: "The model took too long to answer", headers: {} }
        : { status: 502, reason: "provider_unreachable", message: "The AI provider could not be reached", headers: {} };
    } finally {
      clearTimeout(timer);
    }
    await count(env, model.id, failure.reason);
  }
  const f = failure!;
  throw new HttpError(f.status, f.reason, f.message, f.headers);
}

// ---------------------------------------------------------------- reply

/**
 * Watches the reply without parsing every chunk. Quotes inside JSON strings are escaped, so these patterns can only
 * match real fields, never text written by the model.
 */
export class ReplyWatcher {
  private tail = "";
  private hasText = false;
  private failed = false;

  add(chunk: string) {
    const seen = this.tail.slice(-60) + chunk; // overlap, for fields split between two chunks
    this.hasText ||= /"content"\s*:\s*"[^"]/.test(seen);
    this.failed ||= /"error"\s*:\s*\{|"finish_reason"\s*:\s*"error"/.test(seen);
    this.tail = (this.tail + chunk).slice(-2_000);
  }
  get ok() { return this.hasText && !this.failed; }
  tokens(field: "prompt_tokens" | "completion_tokens") {
    return Number(this.tail.match(new RegExp(`"${field}"\\s*:\\s*(\\d+)`))?.[1] ?? 0);
  }
}

export async function chat(req: Request, env: Env, ctx: ExecutionContext): Promise<Response> {
  const started = Date.now();
  const [user, { config }] = await Promise.all([requireUser(req, env), loadConfig(env)]);
  if (config.service.maintenance) throw new HttpError(503, "maintenance", config.service.message || "Maintenance");
  await checkApp(req, env, ctx, config);

  const body = await readJson(req, MAX_CHAT_CHARS);
  const attached = checkMessages(body.messages);
  for (const kind of ["images", "files"] as const) {
    if (attached[kind] && !featureOn(config, kind, user.uid)) throw new HttpError(403, "feature_off", `Sending ${kind} is turned off`);
  }
  const model = config.models.find((m) => m.enabled && m.id === body.model);
  if (!model) throw new HttpError(404, "model_unavailable", "This model is no longer offered");
  const backup = config.models.find((m) => m.id === model.fallbackId);

  const kind: Kind = req.headers.get("x-request-kind") === "summary" ? "summary" : "chat";
  const cost = kind === "chat" ? model.credits : 0;
  await reserve(env, user.uid, config, cost, kind);

  let answer: Awaited<ReturnType<typeof callModels>>;
  try {
    answer = await callModels(env, body, backup ? [model, backup] : [model], kind, attached.files);
  } catch (e) {
    await settle(env, user.uid, cost, kind, model.id, false);
    throw e;
  }

  // The copy runs in waitUntil so a user who leaves mid-reply is still settled correctly.
  const { readable, writable } = new TransformStream<Uint8Array, Uint8Array>();
  ctx.waitUntil(relay(answer.res.body!, writable, async (watcher) => {
    await settle(env, user.uid, cost, kind, answer.model.id, watcher.ok);
    await count(env, answer.model.id, watcher.ok ? "ok" : "no_reply", Date.now() - started, watcher.tokens("prompt_tokens"), watcher.tokens("completion_tokens"));
  }));
  return new Response(readable, {
    headers: {
      "content-type": answer.res.headers.get("content-type") ?? "text/event-stream",
      "cache-control": "no-store",
      "x-model": answer.model.id,
    },
  });
}

async function relay(from: ReadableStream<Uint8Array>, to: WritableStream<Uint8Array>, done: (w: ReplyWatcher) => Promise<void>) {
  const reader = from.getReader();
  const writer = to.getWriter();
  const watcher = new ReplyWatcher();
  const decoder = new TextDecoder();
  try {
    for (;;) {
      const { value, done: end } = await reader.read();
      if (end) break;
      watcher.add(decoder.decode(value, { stream: true }));
      await writer.write(value);
    }
    await writer.close();
  } catch {
    // Either side went away: stop paying for tokens nobody reads.
    await reader.cancel().catch(() => {});
    await writer.abort().catch(() => {});
  }
  await done(watcher);
}

async function checkApp(req: Request, env: Env, ctx: ExecutionContext, config: Config) {
  const mode = config.service.appCheck;
  if (mode === "off") return;
  const genuine = await isGenuineApp(req, env);
  ctx.waitUntil(count(env, "app-check", genuine ? "genuine" : "unverified"));
  if (!genuine && mode === "enforce") throw new HttpError(403, "app_check", "This copy of the app could not be verified. Install it from the official source.");
}
