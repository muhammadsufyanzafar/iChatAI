import { beforeEach, describe, expect, it } from "vitest";
import { appConfig, type Config, DEFAULTS, featureOn, loadConfig, saveSection, SECTIONS, validate } from "../src/config";
import { as, configure, env, reset } from "./helpers";

beforeEach(reset);
const model = DEFAULTS.models[0]!;

it("ships defaults that pass its own validation", () => {
  for (const s of SECTIONS) expect(validate(s, DEFAULTS[s])).toEqual(DEFAULTS[s]);
});

describe("rejects configs that would break the app", () => {
  const cases: [string, keyof Config, unknown][] = [
    ["no models", "models", []],
    ["every model hidden", "models", [{ ...model, enabled: false }]],
    ["duplicate model", "models", [model, model]],
    ["malformed model id", "models", [{ ...model, id: "gemma" }]],
    ["negative price", "models", [{ ...model, credits: -1 }]],
    ["fractional price", "models", [{ ...model, credits: 1.5 }]],
    ["backup that does not exist", "models", [{ ...model, fallbackId: "a/b" }]],
    ["model that is its own backup", "models", [{ ...model, fallbackId: model.id }]],
    ["six-day streak", "pricing", { ...DEFAULTS.pricing, checkInRewards: [1, 2, 3, 4, 5, 6] }],
    ["zero messages per minute", "pricing", { ...DEFAULTS.pricing, perMinute: 0 }],
    ["update to a version that does not exist", "content", { ...DEFAULTS.content, update: { ...DEFAULTS.content.update, versionCode: 5, minVersionCode: 6 } }],
    ["script link", "content", { ...DEFAULTS.content, announcement: { enabled: true, title: "Hi", body: "", url: "javascript:alert(1)" } }],
    ["empty announcement", "content", { ...DEFAULTS.content, announcement: { enabled: true, title: " ", body: "", url: "" } }],
    ["unknown app check mode", "service", { ...DEFAULTS.service, appCheck: "maybe" }],
    ["wrong shape", "features", []],
  ];
  it.each(cases)("%s", (_, section, value) => expect(() => validate(section, value)).toThrow());
});

it("keeps the live config when a broken one is saved", async () => {
  await saveSection(env, "models", [{ ...model, name: "Good" }], 0, "a");
  await expect(saveSection(env, "models", [], 1, "a")).rejects.toMatchObject({ status: 422 });
  expect((await loadConfig(env)).config.models[0]!.name).toBe("Good");
});

it("lets only one of two open tabs win", async () => {
  await saveSection(env, "service", DEFAULTS.service, 0, "a");
  await saveSection(env, "service", { ...DEFAULTS.service, message: "first" }, 1, "a");
  await expect(saveSection(env, "service", { ...DEFAULTS.service, message: "second" }, 1, "b")).rejects.toMatchObject({ status: 409 });
  await expect(saveSection(env, "service", DEFAULTS.service, 0, "b")).rejects.toMatchObject({ status: 409 });
  expect((await loadConfig(env)).config.service.message).toBe("first");
});

it("fills in features that did not exist when the config was saved", () => {
  const { memory, ...older } = DEFAULTS.features;
  expect(validate("features", older).memory).toEqual(memory);
});

it("rolls a feature out gradually and keeps it for the users who have it", () => {
  const at = (percent: number) => ({ ...DEFAULTS, features: { ...DEFAULTS.features, files: { enabled: true, percent } } });
  const uids = Array.from({ length: 2_000 }, (_, i) => `user-${i}`);
  const on = (p: number) => uids.filter((u) => featureOn(at(p), "files", u));
  expect(on(0)).toHaveLength(0);
  expect(on(100)).toHaveLength(2_000);
  const quarter = on(25);
  expect(quarter.length).toBeGreaterThan(400);
  expect(quarter.length).toBeLessThan(600);
  const half = new Set(on(50));
  expect(quarter.every((u) => half.has(u))).toBe(true);
});

it("gives the app only what it needs", async () => {
  await configure("models", [{ ...model, fallbackId: "x/hidden" }, { ...model, id: "x/hidden", name: "Hidden", enabled: false }]);
  await configure("service", { maintenance: true, message: "Back at 5" });
  const r = await as("u1", "GET", "/v1/config?lang=ur");
  expect(r.data().models.map((m: { id: string }) => m.id)).toEqual([model.id]);
  expect(r.data().maintenance).toEqual({ message: "Back at 5" });
  for (const secret of ["sk-server-only", "hidden", "fallbackId", "appCheck", "importCap"]) expect(r.text).not.toContain(secret);
});

it("sends FAQs in the user's language only", () => {
  const faq = { question: "Q", answer: "A", category: "USING_AI" };
  const config = { ...DEFAULTS, content: { ...DEFAULTS.content, faqs: { ur: [faq] } } };
  expect(appConfig(config, "u", "ur").faqs).toEqual([faq]);
  expect(appConfig(config, "u", "en").faqs).toEqual([]);
});
