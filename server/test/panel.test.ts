import { describe, expect, it } from "vitest";
import { byHour, byModel, diff, errorText, fromCatalogue, fromFirebaseJson, statusLine } from "../public/admin/logic.js";
import { DEFAULTS, validate } from "../src/config";

const m = (code: string, count: number, extra = {}) => ({ hour: 1000, model: "a/b", code, count, latencyMs: 0, promptTokens: 0, completionTokens: 0, ...extra });
const health = (metrics: unknown[], key: object = { state: "ok" }) => ({ metrics, key, thisHour: 1000, hours: 24 }) as never;

describe("status sentence", () => {
  it.each([
    ["good", health([m("ok", 9), m("provider_503", 1)]), false],
    ["bad", health([m("ok", 5), m("provider_503", 5)]), false],
    ["bad", health([], { state: "missing" }), false],
    ["bad", health([m("ok", 9)], { state: "rejected" }), false],
    ["bad", health([m("ok", 9)], { state: "ok", freeRequests: { remaining: 0 } }), false],
    ["off", health([]), false],
    ["off", health([m("ok", 9)]), true],
    ["good", health([m("ok", 9), m("unverified", 500, { model: "app-check" }), m("provider_500", 50, { hour: 900 })]), false],
  ])("%s", (level, data, maintenance) => expect(statusLine(data, maintenance).level).toBe(level));
});

it("adds up replies per hour and per model without counting checks as messages", () => {
  const metrics = [m("ok", 3, { latencyMs: 3000, promptTokens: 10 }), m("no_reply", 1), m("ok", 2, { hour: 990 }), m("genuine", 9, { model: "app-check" }), m("test_ok", 1)];
  const hours = byHour(health(metrics));
  expect(hours).toHaveLength(24);
  expect(hours.at(-1)).toMatchObject({ ok: 3, failed: 1 });
  expect(hours.reduce((n, h) => n + h.ok, 0)).toBe(5);
  expect(byHour({ metrics, hours: 168, thisHour: 1000 } as never)).toHaveLength(28);
  expect(byModel(metrics)).toEqual([{ model: "a/b", ok: 5, failed: 1, latencyMs: 3000, tokens: 10 }]);
});

it("describes a change in words, matching models by id", () => {
  const [a, b] = [{ id: "a", credits: 0 }, { id: "b", credits: 0 }];
  expect(diff([a, b], [a, { ...b, credits: 2 }])).toEqual(["b, credits: 0 is now 2"]);
  expect(diff([a, b], [b, a])).toEqual(["list: order changed"]);
  expect(diff([a], [a, b])).toEqual(["b: added"]);
  expect(diff([a, b], [a])).toEqual(["b: removed"]);
  expect(diff({ x: 1 }, { x: 1 })).toEqual([]);
});

it("turns an OpenRouter entry into a model the server accepts", () => {
  const { model, price } = fromCatalogue({
    id: "google/gemma-4-31b-it:free", name: "Google: Gemma 4 31B (free)", context_length: 262144, architecture: { input_modalities: ["image", "text"] },
    pricing: { prompt: "0", completion: "0" }, top_provider: { max_completion_tokens: 32768 },
  });
  expect(model).toMatchObject({ name: "Gemma 4 31B", isFree: true, supportsVision: true, maxOutputTokens: 32768 });
  expect(price).toBe("Costs you nothing");
  expect(validate("models", [model])).toEqual([model]);
});

it("imports the old Firebase list and drops the keys inside it", () => {
  const old = JSON.stringify([{ id: "x/one", name: "One", description: "d", apiKey: "sk-secret", isRecommended: true }, { id: "x/one", name: "Again" }, { id: DEFAULTS.models[0]!.id, name: "Known" }]);
  const models = fromFirebaseJson(old, DEFAULTS.models);
  expect(models.map((x: { id: string }) => x.id)).toEqual(["x/one"]);
  expect(JSON.stringify(models)).not.toContain("sk-secret");
  expect(validate("models", models)).toHaveLength(1);
  expect(() => fromFirebaseJson("nope", [])).toThrow(/not valid JSON/);
});

it("explains every failure code the server can record", async () => {
  // @ts-expect-error Vite's raw import
  const source: string = (await import("../src/chat.ts?raw")).default;
  const codes = [...source.matchAll(/reason: "([a-z_]+)"/g)].map((x) => x[1]!);
  expect(codes.length).toBeGreaterThan(3);
  for (const code of [...codes, "no_reply", "internal_error"]) expect(errorText, code).toHaveProperty(code);
});
