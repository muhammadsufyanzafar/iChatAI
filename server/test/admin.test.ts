import { afterEach, beforeEach, expect, it, vi } from "vitest";
import { DEFAULTS } from "../src/config";
import worker from "../src/index";
import { ADMIN, as, call, credits, env, failure, give, provider, reset, sign, userToken } from "./helpers";

let cookie = "";
beforeEach(async () => {
  await reset();
  const credential = await sign({ email: ADMIN, email_verified: true }, "https://accounts.google.com", "client-id");
  const r = await call("POST", "/admin/api/login", { body: { credential }, headers: { origin: "https://api.test", "cf-connecting-ip": crypto.randomUUID() } });
  cookie = r.res.headers.get("set-cookie")!.split(";")[0]!;
});
afterEach(() => vi.restoreAllMocks());
const panel = (method: string, path: string, body?: unknown, origin = "https://api.test") =>
  call(method, `/admin/api/${path}`, { body, headers: { cookie, origin } });
const model = DEFAULTS.models[0]!;

it("adds a model that the app then offers, with no app change", async () => {
  const added = { ...model, id: "google/gemma-4-31b-it:free", name: "Gemma", recommended: false };
  expect((await panel("PUT", "config/models", { value: [model, added], version: 0 })).data()).toEqual({ version: 1 });
  expect((await as("u", "GET", "/v1/config")).data().models.map((m: { name: string }) => m.name)).toEqual([model.name, "Gemma"]);
});

it("explains a rejected save and logs nothing", async () => {
  const r = await panel("PUT", "config/models", { value: [], version: 0 });
  expect([r.status, r.data().error.message]).toEqual([422, "At least one model must be shown in the app"]);
  expect((await panel("GET", "history")).data().history).toEqual([]);
});

it("undoes a change from the history", async () => {
  await panel("PUT", "config/service", { value: { ...DEFAULTS.service, message: "one" }, version: 0 });
  await panel("PUT", "config/service", { value: { ...DEFAULTS.service, message: "two" }, version: 1 });
  const { history } = (await panel("GET", "history")).data();
  expect(history).toHaveLength(3); // the original comes first
  expect(history[0].admin).toBe(ADMIN);
  expect((await panel("POST", `history/${history[1].id}/restore`, {})).data()).toEqual({ section: "service", version: 3 });
  expect((await panel("GET", "state")).data().config.service.message).toBe("one");
  await panel("POST", `history/${history[2].id}/restore`, {});
  expect((await panel("GET", "state")).data().config.service).toEqual(DEFAULTS.service);
});

it("refuses changes sent from another website", async () => {
  expect((await panel("PUT", "config/service", { value: DEFAULTS.service, version: 0 }, "https://evil.test")).status).toBe(403);
  expect((await panel("POST", "users/u", { credits: 5 }, "")).status).toBe(403);
});

it("adjusts and blocks users, and records who did it", async () => {
  await give("abc", 10);
  await give("xyz", 0);
  expect((await panel("GET", "users?q=ab")).data().users.map((u: { uid: string }) => u.uid)).toEqual(["abc"]);
  expect((await panel("GET", "users?q=%25")).data().users).toEqual([]); // a typed % is not a wildcard
  await panel("POST", "users/abc", { credits: 15, blocked: true });
  await panel("POST", "users/abc", { credits: -100 });
  expect(await credits("abc")).toBe(0);
  expect((await as("abc", "GET", "/v1/me")).data()).toMatchObject({ blocked: true, transactions: [{ type: "admin", amount: -25 }, { type: "admin", amount: 15 }] });
  expect((await panel("GET", "history")).data().history).toHaveLength(2);
  expect((await panel("POST", "users/nobody", { credits: 1 })).status).toBe(404);
  expect((await panel("POST", "users/abc", { credits: "lots" })).status).toBe(422);
});

it("shows health without ever showing a key", async () => {
  provider(() => Response.json({ data: { usage_daily: 0.5, limit: 10, limit_remaining: 9.5, free_model_daily_requests: { used: 3, limit: 50, remaining: 47 } } }));
  const r = await panel("GET", "health");
  expect(r.data()).toMatchObject({ key: { state: "ok", spentToday: 0.5, freeRequests: { remaining: 47 } }, secrets: { OPENROUTER_API_KEY: true, GITHUB_TOKEN: false } });
  const state = await panel("GET", "state");
  for (const secret of [env.OPENROUTER_API_KEY!, env.SESSION_SECRET!]) expect(r.text + state.text).not.toContain(secret);
  provider(failure(401));
  expect((await panel("GET", "health")).data().key).toEqual({ state: "rejected" });
});

it("tests a model before users see it", async () => {
  provider(() => Response.json({ model: "a/b", choices: [{ message: { content: "OK" } }] }));
  expect((await panel("POST", "test", { model: "a/b" })).data()).toMatchObject({ ok: true, answeredBy: "a/b" });
  provider(failure(404, "No endpoints found"));
  expect((await panel("POST", "test", { model: "a/b" })).data()).toMatchObject({ ok: false, error: "No endpoints found" });
});

it("collects reports and feedback, limits spam and files feedback on GitHub when set up", async () => {
  const seen = provider(() => new Response("{}", { status: 201 }));
  expect((await as("u", "POST", "/v1/reports", { title: "Harmful", model: "a/b", excerpt: "<img src=x>", body: "why" })).status).toBe(200);
  expect((await as("u", "POST", "/v1/reports", { title: "Harmful" })).status).toBe(400);
  await as("u", "POST", "/v1/feedback", { title: "Idea", body: "More themes" });
  expect(seen).toHaveLength(0);
  await call("POST", "/v1/feedback", {
    using: { ...env, GITHUB_TOKEN: "gh-secret", GITHUB_REPO: "o/r" }, body: { title: "Idea", body: "Text" },
    headers: { authorization: `Bearer ${await userToken("u")}` },
  });
  expect(seen[0]).toMatchObject({ url: "https://api.github.com/repos/o/r/issues", body: { title: "Idea", labels: ["feedback"] } });
  for (let i = 0; i < 8; i++) await as("u", "POST", "/v1/feedback", { title: "Idea", body: "Text" });
  expect((await as("u", "POST", "/v1/feedback", { title: "Idea", body: "Text" })).status).toBe(429);

  const { inbox } = (await panel("GET", "inbox")).data();
  const report = inbox.find((i: { kind: string }) => i.kind === "report");
  expect(report).toMatchObject({ title: "Harmful", model: "a/b", excerpt: "<img src=x>", done: 0 });
  await panel("POST", `inbox/${report.id}`, { done: true });
  expect((await panel("GET", "inbox")).data().inbox.at(-1)).toMatchObject({ id: report.id, done: 1 });
});

it("cleans up old health numbers every night", async () => {
  await env.DB.prepare("INSERT INTO metrics (hour, model, code, count) VALUES (1, 'a', 'ok', 1), (?, 'a', 'ok', 1)").bind(Math.floor(Date.now() / 3_600_000)).run();
  await worker.scheduled({} as ScheduledController, env);
  expect(await env.DB.prepare("SELECT COUNT(*) AS n FROM metrics").first("n")).toBe(1);
});

it("answers unknown addresses with a plain 404 and public health without a sign-in", async () => {
  expect((await call("GET", "/v1/health")).data()).toEqual({ ok: true });
  expect((await call("GET", "/wp-login.php")).status).toBe(404);
  expect((await as("u", "GET", "/v1/nope")).status).toBe(404);
});
