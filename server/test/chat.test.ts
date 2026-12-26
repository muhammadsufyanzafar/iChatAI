import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { waitOnExecutionContext } from "cloudflare:test";
import { ReplyWatcher } from "../src/chat";
import { DEFAULTS } from "../src/config";
import { as, call, configure, credits, env, failure, give, provider, reply, reset, sign, sse, token, userToken } from "./helpers";

beforeEach(reset);
afterEach(() => vi.restoreAllMocks());
const base = DEFAULTS.models[0]!;
const paid = { ...base, id: "x/paid", name: "Paid", credits: 2, isFree: false };
const ask = (uid: string, extra: Record<string, unknown> = {}, headers = {}) =>
  as(uid, "POST", "/v1/chat/completions", { model: base.id, stream: true, messages: [{ role: "user", content: "hi" }], ...extra }, headers);
const reason = (r: { data: () => any }) => r.data().error.metadata.reason;
const metric = (code: string) => env.DB.prepare("SELECT SUM(count) AS n FROM metrics WHERE code = ?").bind(code).first<number>("n");

it("streams the reply unchanged, using the server's key", async () => {
  const seen = provider(reply);
  const r = await ask("u");
  expect(r.text).toBe(await reply().text());
  expect(r.res.headers.get("x-model")).toBe(base.id);
  expect(seen[0]!.auth).toBe("Bearer sk-server-only");
  expect(await env.DB.prepare("SELECT code, count, prompt_tokens, completion_tokens FROM metrics WHERE model = ?").bind(base.id).first())
    .toEqual({ code: "ok", count: 1, prompt_tokens: 12, completion_tokens: 3 });
});

it("passes on only known fields and limits the length of the reply", async () => {
  const seen = provider(reply);
  await ask("u", { max_tokens: 999_999, temperature: 9, models: ["x/expensive"], tools: [{}], provider: { order: ["x"] }, plugins: [{ id: "web" }] });
  expect(Object.keys(seen[0]!.body).sort()).toEqual(["max_tokens", "messages", "model", "stream", "temperature", "usage"]);
  expect(seen[0]!.body).toMatchObject({ max_tokens: 8192, temperature: 2 });
});

describe("credits", () => {
  beforeEach(() => configure("models", [base, paid]));

  it("charges a finished reply", async () => {
    await give("u", 5);
    provider(reply);
    await ask("u", { model: paid.id });
    expect(await credits("u")).toBe(3);
    expect((await as("u", "GET", "/v1/me")).data().transactions[0]).toMatchObject({ type: "message:x/paid", amount: -2 });
  });

  it.each([
    ["the provider fails", failure(500)],
    ["the provider cannot be reached", () => { throw new TypeError("network"); }],
    ["the reply is empty", () => sse({ choices: [{ delta: { content: "" }, finish_reason: "stop" }] }, "[DONE]")],
    ["the reply breaks half-way", () => sse(token("Hel"), { error: { code: 502, message: "died" } })],
  ])("gives credits and the daily message back when %s", async (_, answer) => {
    await give("u", 5);
    provider(answer as () => Response);
    await ask("u", { model: paid.id });
    expect((await as("u", "GET", "/v1/me")).data()).toMatchObject({ credits: 5, usedToday: 0, transactions: [] });
  });

  it("charges a user who leaves after text arrived, and refunds one who leaves before", async () => {
    for (const [uid, first, left] of [["late", token("Hel"), 3], ["early", { choices: [{ delta: { role: "assistant" } }] }, 5]] as const) {
      await give(uid, 5);
      provider(() => new Response(new ReadableStream({
        start: (c) => c.enqueue(new TextEncoder().encode(`data: ${JSON.stringify(first)}\n\n`)),
        pull: (c) => new Promise((r) => setTimeout(() => { try { c.enqueue(new TextEncoder().encode(": ping\n\n")); } catch { /* cancelled */ } r(); }, 5)),
      }), { headers: { "content-type": "text/event-stream" } }));
      const r = await call("POST", "/v1/chat/completions", {
        settle: false, headers: { authorization: `Bearer ${await userToken(uid)}` },
        body: { model: paid.id, stream: true, messages: [{ role: "user", content: "hi" }] },
      });
      const reader = r.res.body!.getReader();
      await reader.read();
      await reader.cancel();
      await waitOnExecutionContext(r.ctx);
      expect(await credits(uid), uid).toBe(left);
    }
  });

  it("refuses when the balance is too low, without calling the provider", async () => {
    const seen = provider(reply);
    const r = await ask("u", { model: paid.id });
    expect([r.status, reason(r)]).toEqual([402, "out_of_credits"]);
    expect(seen).toHaveLength(0);
  });

  it("gives one free background summary per reply and no more", async () => {
    const seen = provider(reply);
    await give("u", 5);
    const summary = () => ask("u", { model: paid.id, max_tokens: 5_000 }, { "x-request-kind": "summary" });
    expect((await summary()).status).toBe(409);
    await ask("u", { model: paid.id });
    expect((await summary()).status).toBe(200);
    expect((await summary()).status).toBe(409);
    expect(await credits("u")).toBe(3);
    expect(seen.at(-1)!.body.max_tokens).toBe(700);
  });
});

describe("limits", () => {
  it("stops at the daily limit and says when it resets", async () => {
    await configure("pricing", { dailyMessages: 1 });
    provider(reply);
    await ask("u");
    const r = await ask("u");
    expect([r.status, reason(r)]).toEqual([429, "daily_limit"]);
    expect(Number(r.res.headers.get("x-ratelimit-reset"))).toBeGreaterThan(Date.now());
    expect((await ask("someone-else")).status).toBe(200);
  });

  it("slows down a flood", async () => {
    await configure("pricing", { perMinute: 2 });
    provider(reply);
    const all = [await ask("u"), await ask("u"), await ask("u")];
    expect(all.map((r) => r.status)).toEqual([200, 200, 429]);
    expect(all[2]!.res.headers.get("retry-after")).toMatch(/^\d+$/);
  });

  it("refuses blocked users, hidden models and maintenance", async () => {
    const seen = provider(reply);
    await give("bad", 0);
    await env.DB.prepare("UPDATE users SET blocked = 1 WHERE uid = 'bad'").run();
    expect(reason(await ask("bad"))).toBe("blocked");
    expect(reason(await ask("u", { model: "openai/gpt-pro" }))).toBe("model_unavailable");
    await configure("service", { maintenance: true, message: "Back soon" });
    const r = await ask("u");
    expect([r.status, r.data().error.message]).toEqual([503, "Back soon"]);
    expect(seen).toHaveLength(0);
  });
});

describe("backup model", () => {
  beforeEach(() => configure("models", [{ ...base, fallbackId: paid.id }, { ...paid, enabled: false }]));

  it("answers when the chosen model is down, at the chosen model's price", async () => {
    const seen = provider(failure(503), reply);
    const r = await ask("u");
    expect(r.status).toBe(200);
    expect(r.res.headers.get("x-model")).toBe(paid.id);
    expect(seen.map((s) => s.body.model)).toEqual([base.id, paid.id]);
    expect(await credits("u")).toBe(0);
    expect(await metric("provider_503")).toBe(1);
  });

  it("is not tried for a request no model would accept", async () => {
    const seen = provider(failure(400, "bad input"));
    expect((await ask("u")).status).toBe(400);
    expect(seen).toHaveLength(1);
  });

  it("is tried at the shared daily limit only if it is a paid model", async () => {
    const limit = failure(429, "Rate limit exceeded: free-models-per-day");
    let seen = provider(limit, reply);
    expect((await ask("u")).status).toBe(200);
    await configure("models", [{ ...base, fallbackId: paid.id }, { ...paid, isFree: true }]);
    seen = provider(limit, reply);
    const r = await ask("u");
    expect([r.status, reason(r), seen.length]).toEqual([429, "shared_daily_limit", 1]);
  });
});

describe("a slow provider", () => {
  // Resolves when the test says so, and fails when the server gives up, like a real connection.
  const slow = (signals: AbortSignal[]) => vi.spyOn(globalThis, "fetch").mockImplementation((_, init) => new Promise((resolve, reject) => {
    const signal = init!.signal!;
    signals.push(signal);
    signal.addEventListener("abort", () => reject(signal.reason));
    if (signals.length > 1) resolve(reply());
  }));
  const later = () => new Promise((r) => setImmediate(r));

  it("is replaced by the backup, whose reply is then never cut off", async () => {
    await configure("models", [{ ...base, fallbackId: paid.id }, paid]);
    const signals: AbortSignal[] = [];
    slow(signals);
    vi.useFakeTimers({ toFake: ["setTimeout", "clearTimeout"] });
    try {
      const pending = ask("u");
      for (let i = 0; i < 200 && signals.length === 0; i++) await later();
      vi.advanceTimersByTime(41_000);
      const r = await pending;
      expect([r.status, r.res.headers.get("x-model")]).toEqual([200, paid.id]);
      vi.advanceTimersByTime(600_000);
      expect(signals.map((s) => s.aborted)).toEqual([true, false]);
    } finally { vi.useRealTimers(); }
    expect(await metric("provider_timeout")).toBe(1);
  });
});

it("never tells the app it is signed out when the server's own key is rejected", async () => {
  provider(failure(401, "No auth credentials found"));
  const r = await ask("u");
  expect([r.status, reason(r)]).toEqual([503, "server_key"]);
});

describe("attachments", () => {
  const image = { type: "image_url", image_url: { url: "data:image/jpeg;base64,AAAA" } };
  const pdf = { type: "file", file: { filename: "a.pdf", file_data: "data:application/pdf;base64,AAAA" } };
  const withParts = (...parts: unknown[]) => ({ messages: [{ role: "user", content: [{ type: "text", text: "look" }, ...parts] }] });

  it("forwards photos, and PDFs with the free reader", async () => {
    const seen = provider(reply);
    await ask("u", withParts(image));
    expect(seen[0]!.body.plugins).toBeUndefined();
    await ask("u", withParts(pdf));
    expect(seen[1]!.body.plugins).toEqual([{ id: "file-parser", pdf: { engine: "cloudflare-ai" } }]);
    expect(seen[1]!.body.messages[0].content[1]).toEqual(pdf);
  });

  it("obeys the feature switches", async () => {
    provider(reply);
    await configure("features", { files: { enabled: false, percent: 100 } });
    expect(reason(await ask("u", withParts(pdf)))).toBe("feature_off");
    expect((await ask("u", withParts(image))).status).toBe(200);
  });

  it.each([
    ["a remote image", withParts({ type: "image_url", image_url: { url: "https://evil.test/x.png" } })],
    ["another file type", withParts({ type: "file", file: { file_data: "data:text/html;base64,AAAA" } })],
    ["an unknown part", withParts({ type: "input_audio" })],
    ["an unknown role", { messages: [{ role: "tool", content: "x" }] }],
    ["no messages", { messages: [] }],
  ])("rejects %s", async (_, body) => {
    const seen = provider(reply);
    expect((await ask("u", body)).status).toBe(400);
    expect(seen).toHaveLength(0);
  });

  it("rejects an oversized request before reading it", async () => {
    provider(reply);
    const r = await ask("u", {}, { "content-length": "99999999" });
    expect(r.status).toBe(413);
  });
});

describe("genuine-app check", () => {
  const genuine = () => sign({ sub: "app" }, "https://firebaseappcheck.googleapis.com/123", "projects/123");

  it("only counts at first, and blocks once enforced", async () => {
    provider(reply);
    expect((await ask("u")).status).toBe(200);
    expect(await metric("unverified")).toBe(1);
    await configure("service", { appCheck: "enforce" });
    expect(reason(await ask("u"))).toBe("app_check");
    expect((await ask("u", {}, { "x-firebase-appcheck": await genuine() })).status).toBe(200);
    expect(reason(await ask("u", {}, { "x-firebase-appcheck": await userToken("u") }))).toBe("app_check");
  });
});

describe("ReplyWatcher", () => {
  const watch = (...chunks: string[]) => { const w = new ReplyWatcher(); chunks.forEach((c) => w.add(c)); return w; };

  it("sees text split across chunks", () => {
    expect(watch('data: {"choices":[{"delta":{"con', 'tent":"', 'Hi"}}]}').ok).toBe(true);
    expect(watch('{"delta":{"content":"', '"}}').ok).toBe(false);
  });
  it("is not fooled by a reply that talks about errors", () => {
    expect(watch(`data: ${JSON.stringify(token('{"error":{"code":500}} "finish_reason":"error"'))}`).ok).toBe(true);
  });
  it("reads non-streamed replies", () => {
    const w = watch('{"choices":[{"message":{"role":"assistant","content":"Hi"}}],"usage":{"prompt_tokens":7,"completion_tokens":2}}');
    expect([w.ok, w.tokens("prompt_tokens"), w.tokens("completion_tokens")]).toEqual([true, 7, 2]);
  });
});
