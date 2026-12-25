import { type Env, HttpError } from "./env";

// ---------------------------------------------------------------- shape

export interface Model {
  id: string;
  name: string;
  description: string;
  enabled: boolean;
  recommended: boolean;
  /** Credits charged per reply. */
  credits: number;
  /** Model tried when this one fails before replying; "" = none. */
  fallbackId: string;
  contextLength: number | null;
  maxOutputTokens: number | null;
  supportsVision: boolean | null;
  isFree: boolean | null;
}

export const FEATURES = [
  "images", "files", "memory", "savedPrompts", "checkIn", "ads", "subscription", "cloudBackup", "usage", "feedback",
] as const;
export type Feature = (typeof FEATURES)[number];

export interface Plan {
  id: string;
  /** Blank title / features = the app shows its own translated text. */
  title: string;
  price: string;
  period: "month" | "year";
  features: string[];
  popular: boolean;
  savePercent: number;
}

export interface Faq { question: string; answer: string; category: string }

export interface Config {
  models: Model[];
  features: Record<Feature, { enabled: boolean; percent: number }>;
  pricing: {
    /** 0 = no limit. */
    dailyMessages: number;
    perMinute: number;
    signupCredits: number;
    /** Most credits one install may bring over from the old, phone-only balance. */
    importCap: number;
    adReward: number;
    adDailyCap: number;
    /** Reward per day of the streak; its length is the length of the streak. */
    checkInRewards: number[];
    plans: Plan[];
  };
  content: {
    announcement: { enabled: boolean; title: string; body: string; url: string };
    /** Per language code; a language without entries uses the FAQs built into the app. */
    faqs: Record<string, Faq[]>;
    /** Markdown; blank = the text built into the app. */
    terms: string;
    update: { versionCode: number; versionName: string; minVersionCode: number; releaseDate: string; changelog: string[]; url: string };
  };
  service: { maintenance: boolean; message: string; appCheck: "off" | "report" | "enforce" };
}
export type Section = keyof Config;

/**
 * Most attachment data in one message (all photos and files together), told to the app.
 * shortcut: sized for the free plan's 10 ms of CPU per request; raise it after moving to the paid Workers plan.
 */
export const ATTACHMENT_BYTES = 3_000_000;

// ---------------------------------------------------------------- defaults: what the app did before it had a server

export const DEFAULTS: Config = {
  models: [
    {
      id: "openrouter/free", name: "Model A - Standard", description: "Fast, balanced performance", enabled: true, recommended: true,
      credits: 0, fallbackId: "", contextLength: 200_000, maxOutputTokens: null, supportsVision: true, isFree: true,
    },
  ],
  features: Object.fromEntries(FEATURES.map((f) => [f, { enabled: true, percent: 100 }])) as Config["features"],
  pricing: {
    dailyMessages: 50, perMinute: 10, signupCredits: 0, importCap: 500, adReward: 20, adDailyCap: 5,
    checkInRewards: [5, 10, 15, 20, 25, 30, 100],
    plans: [
      { id: "pro_annual", title: "", price: "$159.99", period: "year", features: [], popular: true, savePercent: 20 },
      { id: "pro_monthly", title: "", price: "$19.99", period: "month", features: [], popular: false, savePercent: 0 },
    ],
  },
  content: {
    announcement: { enabled: false, title: "", body: "", url: "" },
    faqs: {},
    terms: "",
    update: { versionCode: 0, versionName: "", minVersionCode: 0, releaseDate: "", changelog: [], url: "" },
  },
  service: { maintenance: false, message: "", appCheck: "report" },
};
export const SECTIONS = Object.keys(DEFAULTS) as Section[];

// ---------------------------------------------------------------- validation (the panel is trusted, typos are not)

const bad = (message: string): never => { throw new HttpError(422, "invalid_config", message); };

function obj(v: unknown, at: string): Record<string, unknown> {
  return typeof v === "object" && v !== null && !Array.isArray(v) ? (v as Record<string, unknown>) : bad(`${at} must be an object`);
}
function list<T>(v: unknown, at: string, max: number, item: (v: unknown, at: string) => T): T[] {
  if (!Array.isArray(v)) return bad(`${at} must be a list`);
  if (v.length > max) bad(`${at} can have at most ${max} entries`);
  return v.map((x, i) => item(x, `${at} ${i + 1}`));
}
function str(v: unknown, at: string, max: number, min = 0): string {
  if (typeof v !== "string") return bad(`${at} must be text`);
  const s = v.trim();
  if (s.length < min) bad(`${at} is required`);
  if (s.length > max) bad(`${at} is longer than ${max} characters`);
  return s;
}
function int(v: unknown, at: string, min: number, max: number): number {
  return Number.isInteger(v) && (v as number) >= min && (v as number) <= max ? (v as number) : bad(`${at} must be a whole number from ${min} to ${max}`);
}
const bool = (v: unknown, at: string): boolean => (typeof v === "boolean" ? v : bad(`${at} must be on or off`));
const orNull = <T>(v: unknown, read: (v: unknown) => T): T | null => (v === null || v === undefined || v === "" ? null : read(v));
function url(v: unknown, at: string): string {
  const s = str(v, at, 500);
  return s === "" || /^https:\/\/[^\s]+$/.test(s) ? s : bad(`${at} must start with https://`);
}

const validators: { [S in Section]: (v: unknown) => Config[S] } = {
  models(v) {
    const models = list(v, "Model", 50, (x, at) => {
      const m = obj(x, at);
      const id = str(m.id, `${at} ID`, 120, 1);
      if (!/^~?[\w.-]+\/[\w.:-]+$/.test(id)) bad(`${at} ID must look like provider/model`);
      return {
        id,
        name: str(m.name, `${at} name`, 60, 1),
        description: str(m.description ?? "", `${at} description`, 160),
        enabled: bool(m.enabled, `${at} "Shown in app"`),
        recommended: bool(m.recommended ?? false, `${at} "Default"`),
        credits: int(m.credits, `${at} credits`, 0, 1000),
        fallbackId: str(m.fallbackId ?? "", `${at} backup`, 120),
        contextLength: orNull(m.contextLength, (n) => int(n, `${at} context length`, 512, 10_000_000)),
        maxOutputTokens: orNull(m.maxOutputTokens, (n) => int(n, `${at} longest reply`, 64, 1_000_000)),
        supportsVision: orNull(m.supportsVision, (b) => bool(b, `${at} "Reads images"`)),
        isFree: orNull(m.isFree, (b) => bool(b, `${at} "Free"`)),
      };
    });
    const ids = new Set(models.map((m) => m.id));
    if (ids.size !== models.length) bad("Two models have the same ID");
    if (!models.some((m) => m.enabled)) bad("At least one model must be shown in the app");
    for (const m of models) {
      if (m.fallbackId && (m.fallbackId === m.id || !ids.has(m.fallbackId))) bad(`The backup of ${m.name} must be another model in this list`);
    }
    return models;
  },
  features(v) {
    const o = obj(v, "Features");
    return Object.fromEntries(FEATURES.map((f) => {
      const x = obj(o[f] ?? DEFAULTS.features[f], f);
      return [f, { enabled: bool(x.enabled, f), percent: int(x.percent, `${f} share of users`, 0, 100) }];
    })) as Config["features"];
  },
  pricing(v) {
    const p = obj(v, "Pricing");
    const rewards = list(p.checkInRewards, "Check-in day", 7, (n, at) => int(n, at, 0, 10_000));
    if (rewards.length !== 7) bad("Check-in needs a reward for each of the 7 days");
    return {
      dailyMessages: int(p.dailyMessages, "Messages per day", 0, 100_000),
      perMinute: int(p.perMinute, "Messages per minute", 1, 120),
      signupCredits: int(p.signupCredits, "Welcome credits", 0, 100_000),
      importCap: int(p.importCap, "Old balance limit", 0, 1_000_000),
      adReward: int(p.adReward, "Ad reward", 0, 10_000),
      adDailyCap: int(p.adDailyCap, "Ads per day", 0, 100),
      checkInRewards: rewards,
      plans: list(p.plans, "Plan", 10, (x, at) => {
        const q = obj(x, at);
        return {
          id: str(q.id, `${at} ID`, 40, 1),
          title: str(q.title ?? "", `${at} title`, 60),
          price: str(q.price, `${at} price`, 30, 1),
          period: q.period === "month" || q.period === "year" ? q.period : bad(`${at} period must be month or year`),
          features: list(q.features ?? [], `${at} benefit`, 12, (f, a) => str(f, a, 120, 1)),
          popular: bool(q.popular ?? false, `${at} "Best value"`),
          savePercent: int(q.savePercent ?? 0, `${at} saving`, 0, 99),
        };
      }),
    };
  },
  content(v) {
    const c = obj(v, "Content");
    const a = obj(c.announcement, "Announcement");
    const u = obj(c.update, "Update notice");
    const enabled = bool(a.enabled, "Announcement");
    const update = {
      versionCode: int(u.versionCode, "Latest version code", 0, 2_000_000_000),
      versionName: str(u.versionName, "Latest version name", 30),
      minVersionCode: int(u.minVersionCode, "Oldest allowed version code", 0, 2_000_000_000),
      releaseDate: str(u.releaseDate, "Release date", 40),
      changelog: list(u.changelog, "Change", 30, (s, at) => str(s, at, 300, 1)),
      url: url(u.url, "Download link"),
    };
    // Otherwise every user is told to update to a version that does not exist.
    if (update.minVersionCode > update.versionCode) bad("The oldest allowed version cannot be newer than the latest version");
    return {
      announcement: {
        enabled,
        title: str(a.title, "Announcement title", 80, enabled ? 1 : 0),
        body: str(a.body, "Announcement text", 600),
        url: url(a.url, "Announcement link"),
      },
      faqs: Object.fromEntries(Object.entries(obj(c.faqs, "FAQs")).map(([lang, faqs]) => {
        if (!/^[a-z]{2}$/.test(lang)) bad(`"${lang}" is not a two-letter language code`);
        return [lang, list(faqs, `FAQ (${lang})`, 60, (x, at) => {
          const f = obj(x, at);
          return { question: str(f.question, `${at} question`, 200, 1), answer: str(f.answer, `${at} answer`, 2000, 1), category: str(f.category, `${at} category`, 40, 1) };
        })];
      })),
      terms: str(c.terms, "Terms", 60_000),
      update,
    };
  },
  service(v) {
    const s = obj(v, "Service");
    const mode = s.appCheck;
    return {
      maintenance: bool(s.maintenance, "Maintenance"),
      message: str(s.message, "Maintenance message", 300),
      appCheck: mode === "off" || mode === "report" || mode === "enforce" ? mode : bad("App check must be off, report or enforce"),
    };
  },
};
export const validate = <S extends Section>(section: S, value: unknown): Config[S] => validators[section](value);

// ---------------------------------------------------------------- storage

export interface Loaded { config: Config; versions: Record<Section, number> }

const CACHE_MS = 15_000;
let cached: { at: number; value: Loaded } | null = null;
export const clearConfigCache = () => { cached = null; };

export async function loadConfig(env: Env, fresh = false): Promise<Loaded> {
  if (!fresh && cached && Date.now() - cached.at < CACHE_MS) return cached.value;
  const { results } = await env.DB.prepare("SELECT section, value, version FROM config").all<{ section: Section; value: string; version: number }>();
  const config = structuredClone(DEFAULTS);
  const versions = Object.fromEntries(SECTIONS.map((s) => [s, 0])) as Loaded["versions"];
  for (const row of results) {
    if (!SECTIONS.includes(row.section)) continue;
    // Validating on read fills in fields added by a newer server version.
    Object.assign(config, { [row.section]: validate(row.section, JSON.parse(row.value)) });
    versions[row.section] = row.version;
  }
  cached = { at: Date.now(), value: { config, versions } };
  return cached.value;
}

/** Saves a section if it is still at `baseVersion`, so two open tabs cannot overwrite each other. */
export async function saveSection(env: Env, section: Section, value: unknown, baseVersion: number, admin: string): Promise<number> {
  const clean = JSON.stringify(validate(section, value));
  const next = baseVersion + 1;
  const write = baseVersion === 0
    ? env.DB.prepare("INSERT INTO config (section, value, version) VALUES (?1, ?2, ?3) ON CONFLICT DO NOTHING").bind(section, clean, next)
    : env.DB.prepare("UPDATE config SET value = ?2, version = ?3 WHERE section = ?1 AND version = ?3 - 1").bind(section, clean, next);
  const { meta } = await write.run();
  if (meta.changes !== 1) throw new HttpError(409, "conflict", "Someone saved this section after you opened it. Reload to see the latest version.");
  // The first save also records what was there before, so it can be undone like any other.
  if (baseVersion === 0) await logHistory(env, section, 0, JSON.stringify(DEFAULTS[section]), "iChatAI (original)");
  await logHistory(env, section, next, clean, admin);
  clearConfigCache();
  return next;
}

export const logHistory = (env: Env, section: string, version: number, value: string, admin: string) =>
  env.DB.prepare("INSERT INTO history (section, version, value, admin, created_at) VALUES (?, ?, ?, ?, ?)")
    .bind(section, version, value, admin, Date.now()).run();

// ---------------------------------------------------------------- what the app sees

/** Stable 0–99 bucket, so a user keeps a feature while its share grows. */
function bucket(text: string): number {
  let h = 0x811c9dc5;
  for (let i = 0; i < text.length; i++) h = Math.imul(h ^ text.charCodeAt(i), 0x01000193);
  return (h >>> 0) % 100;
}

export function featureOn(config: Config, feature: Feature, uid: string): boolean {
  const f = config.features[feature];
  return f.enabled && bucket(`${feature}:${uid}`) < f.percent;
}

export function appConfig(config: Config, uid: string, lang: string) {
  const { models, pricing, content, service } = config;
  return {
    models: models.filter((m) => m.enabled).map(({ enabled, fallbackId, ...m }) => m),
    features: Object.fromEntries(FEATURES.map((f) => [f, featureOn(config, f, uid)])),
    pricing: {
      dailyMessages: pricing.dailyMessages, adReward: pricing.adReward, adDailyCap: pricing.adDailyCap,
      checkInRewards: pricing.checkInRewards, plans: pricing.plans,
    },
    announcement: content.announcement.enabled ? content.announcement : null,
    faqs: content.faqs[lang] ?? [],
    terms: content.terms,
    update: content.update,
    maintenance: service.maintenance ? { message: service.message } : null,
    attachmentBytes: ATTACHMENT_BYTES,
  };
}
