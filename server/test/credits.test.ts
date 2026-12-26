import { afterEach, beforeEach, expect, it, vi } from "vitest";
import { DEFAULTS } from "../src/config";
import { reserve } from "../src/credits";
import { as, call, configure, credits, env, give, reset, userToken } from "./helpers";

beforeEach(reset);
afterEach(() => vi.useRealTimers());
const at = (iso: string) => vi.useFakeTimers({ now: new Date(iso), toFake: ["Date"] });
const ledger = async (uid: string) => (await as(uid, "GET", "/v1/me")).data().transactions.map((t: { type: string; amount: number }) => [t.type, t.amount]);

it("gives welcome credits once", async () => {
  await configure("pricing", { signupCredits: 30 });
  await as("u", "GET", "/v1/me");
  expect((await as("u", "GET", "/v1/me")).data().credits).toBe(30);
  expect(await ledger("u")).toEqual([["signup", 30]]);
});

it("grows the check-in reward over a 7-day streak, then starts again", async () => {
  const got: number[] = [];
  for (let d = 1; d <= 8; d++) {
    at(`2026-06-0${d}T12:00:00Z`);
    const before = (await credits("u")) ?? 0;
    got.push((await as("u", "POST", "/v1/checkin", { tzOffsetMinutes: 0 })).data().credits - before);
  }
  expect(got).toEqual([5, 10, 15, 20, 25, 30, 100, 5]);
  expect((await ledger("u"))[0]).toEqual(["checkin:1", 5]);
});

it("breaks the streak after a missed day", async () => {
  at("2026-06-01T12:00:00Z");
  await as("u", "POST", "/v1/checkin", { tzOffsetMinutes: 0 });
  at("2026-06-03T12:00:00Z");
  const r = await as("u", "POST", "/v1/checkin", { tzOffsetMinutes: 0 });
  expect(r.data()).toMatchObject({ streak: 1, credits: 10 });
});

it("allows one check-in a day, however often it is sent and whatever the phone's clock says", async () => {
  at("2026-06-01T12:00:00Z");
  const all = await Promise.all(Array.from({ length: 5 }, () => as("u", "POST", "/v1/checkin", { tzOffsetMinutes: 0 })));
  expect(all.filter((r) => r.status === 200)).toHaveLength(1);
  await as("u", "POST", "/v1/checkin", { tzOffsetMinutes: 840 }); // next local day: allowed once …
  for (const tz of [0, -720, 840, 99_999]) expect((await as("u", "POST", "/v1/checkin", { tzOffsetMinutes: tz })).status).toBe(409); // … then never back
  expect(await credits("u")).toBe(15);
});

it("caps ad rewards per day", async () => {
  await configure("pricing", { adDailyCap: 2, adReward: 20 });
  at("2026-06-01T12:00:00Z");
  const all = await Promise.all(Array.from({ length: 4 }, () => as("u", "POST", "/v1/rewards/ad")));
  expect(all.map((r) => r.status).sort()).toEqual([200, 200, 429, 429]);
  expect(await credits("u")).toBe(40);
  at("2026-06-02T12:00:00Z");
  expect((await as("u", "POST", "/v1/rewards/ad")).data()).toMatchObject({ credits: 60, adsLeft: 1 });
});

it("brings the phone's old balance over once, up to the limit", async () => {
  await configure("pricing", { importCap: 100 });
  expect((await as("u", "POST", "/v1/me/import", { credits: 80 })).data()).toMatchObject({ credits: 80, imported: true });
  expect((await as("u", "POST", "/v1/me/import", { credits: 80 })).data().credits).toBe(80);
  expect((await as("greedy", "POST", "/v1/me/import", { credits: 999_999 })).data().credits).toBe(100);
  for (const bad of [-5, 1.5, "80", null]) expect((await as("x", "POST", "/v1/me/import", { credits: bad })).status).toBe(400);
});

it("moves an install's balance into the Google account exactly once", async () => {
  await give("phone", 70);
  await give("google", 5);
  const merge = async () => call("POST", "/v1/me/merge", {
    headers: { authorization: `Bearer ${await userToken("google", "google.com")}` }, body: { idToken: await userToken("phone") },
  });
  expect((await merge()).data().credits).toBe(75);
  expect((await merge()).data().credits).toBe(75);
  expect(await credits("phone")).toBe(0);
  // Two Google accounts must not be able to swallow each other.
  const wrong = await call("POST", "/v1/me/merge", {
    headers: { authorization: `Bearer ${await userToken("google", "google.com")}` }, body: { idToken: await userToken("other", "google.com") },
  });
  expect(wrong.status).toBe(400);
});

it("never spends the same credit twice", async () => {
  await give("u", 3);
  const config = { ...DEFAULTS, pricing: { ...DEFAULTS.pricing, perMinute: 100 } };
  const tries = await Promise.allSettled(Array.from({ length: 10 }, () => reserve(env, "u", config, 1, "chat")));
  expect(tries.filter((t) => t.status === "fulfilled")).toHaveLength(3);
  expect(await credits("u")).toBe(0);
});

it("deletes everything about an account", async () => {
  await as("u", "POST", "/v1/checkin", { tzOffsetMinutes: 0 });
  await as("u", "POST", "/v1/reports", { title: "Offensive", excerpt: "text" });
  expect((await as("u", "DELETE", "/v1/me")).status).toBe(200);
  for (const table of ["users", "ledger", "inbox"]) {
    expect(await env.DB.prepare(`SELECT COUNT(*) AS n FROM ${table} WHERE uid = 'u'`).first("n"), table).toBe(0);
  }
});
