import { byHour, byModel, diff, errorText, fromCatalogue, fromFirebaseJson, statusLine } from "./logic.js";

// ---------------------------------------------------------------- small DOM helpers

/** Builds an element. Text is always set as text, never as HTML, so user reports cannot inject anything. */
function h(tag, props, ...children) {
  const svg = ["svg", "path", "rect", "line", "text", "circle", "g"].includes(tag);
  const el = svg ? document.createElementNS("http://www.w3.org/2000/svg", tag) : document.createElement(tag);
  for (const [k, v] of Object.entries(props ?? {})) {
    if (v === undefined || v === null || v === false) continue;
    if (k.startsWith("on")) el.addEventListener(k.slice(2), v);
    else if (k === "value" || k === "checked" || k === "disabled" || k === "open") el[k] = v;
    else el.setAttribute(k, v === true ? "" : v);
  }
  return add(el, ...children);
}
/** Appends children, skipping the empty results of conditions. */
function add(el, ...children) {
  el.append(...children.flat().filter((c) => c !== null && c !== undefined && c !== false));
  return el;
}
const $ = (sel) => document.querySelector(sel);
const btn = (label, onclick, cls = "btn", props = {}) => h("button", { type: "button", class: cls, onclick, ...props }, label);
const ago = (ms) => {
  const min = Math.round((Date.now() - ms) / 60_000);
  if (min < 1) return "just now";
  if (min < 60) return `${min} min ago`;
  if (min < 1440) return `${Math.round(min / 60)} h ago`;
  return new Date(ms).toLocaleDateString(undefined, { day: "numeric", month: "short", year: "numeric" });
};
const num = (n) => Number(n).toLocaleString();

let toastTimer;
function toast(text) {
  $("#toast").textContent = text;
  clearTimeout(toastTimer);
  toastTimer = setTimeout(() => ($("#toast").textContent = ""), 5_000);
}

// ---------------------------------------------------------------- server

async function api(method, path, body) {
  let res;
  try {
    res = await fetch(`/admin/api/${path}`, {
      method, headers: body === undefined ? {} : { "content-type": "application/json" }, body: body === undefined ? undefined : JSON.stringify(body),
    });
  } catch {
    throw new Error("The server could not be reached. Check your connection and try again.");
  }
  const data = await res.json().catch(() => ({}));
  if (res.status === 401 && path !== "session") {
    // Unsaved edits stay in memory: signing in again brings them back.
    showLogin("Your session ended. Sign in again to continue.");
    throw new Error("Signed out");
  }
  if (!res.ok) throw new Error(data.error?.message ?? `The server answered with error ${res.status}`);
  return data;
}

// ---------------------------------------------------------------- state

const TITLES = { models: "Models", features: "Features", pricing: "Pricing", content: "Content", service: "Service" };
const state = { page: "health", email: "", clientId: "", saved: null, versions: null, draft: null, waiting: 0 };
const isDirty = (section) => JSON.stringify(state.draft[section]) !== JSON.stringify(state.saved[section]);

async function loadState() {
  const { config, versions } = await api("GET", "state");
  // Keep edits that were not saved yet.
  const kept = state.draft ? Object.fromEntries(Object.keys(TITLES).filter(isDirty).map((s) => [s, state.draft[s]])) : {};
  Object.assign(state, { saved: config, versions, draft: { ...structuredClone(config), ...kept } });
}

async function save(section) {
  const { version } = await api("PUT", `config/${section}`, { value: state.draft[section], version: state.versions[section] });
  state.versions[section] = version;
  await loadServerCopy(section);
  toast(`${TITLES[section]} saved. The app picks it up the next time it is opened.`);
}
/** After saving, show what the server kept (it trims spaces, for example). */
async function loadServerCopy(section) {
  const { config, versions } = await api("GET", "state");
  state.saved[section] = config[section];
  state.draft[section] = structuredClone(config[section]);
  state.versions[section] = versions[section];
  render();
}

// ---------------------------------------------------------------- form fields bound to the draft

const labelled = (label, control, hint) => h("label", { class: "field" }, h("span", null, label), control, hint && h("small", null, hint));
const text = (obj, key, label, hint, props = {}) =>
  labelled(label, h("input", { value: obj[key] ?? "", ...props, oninput: (e) => { obj[key] = e.target.value; drawSaveBar(); } }), hint);
const area = (obj, key, label, hint, props = {}) =>
  labelled(label, h("textarea", { value: obj[key] ?? "", ...props, oninput: (e) => { obj[key] = e.target.value; drawSaveBar(); } }), hint);
const lines = (obj, key, label, hint) =>
  labelled(label, h("textarea", { value: obj[key].join("\n"), oninput: (e) => { obj[key] = e.target.value.split("\n").map((l) => l.trim()).filter(Boolean); drawSaveBar(); } }), hint);
/** Empty is null for optional numbers; the server explains it when a number is required. */
const number = (obj, key, label, hint, props = {}) =>
  labelled(label, h("input", { type: "number", inputmode: "numeric", min: 0, value: obj[key] ?? "", ...props, oninput: (e) => { obj[key] = e.target.value === "" ? null : Number(e.target.value); drawSaveBar(); } }), hint);
const toggle = (obj, key, label, hint, after) =>
  h("label", { class: "switch" }, h("input", { type: "checkbox", role: "switch", checked: obj[key], onchange: (e) => { obj[key] = e.target.checked; drawSaveBar(); after?.(); } }),
    h("span", null, h("b", null, label), hint && h("small", null, hint)));
const select = (obj, key, label, options, hint) =>
  labelled(label, h("select", { onchange: (e) => { obj[key] = JSON.parse(e.target.value); drawSaveBar(); } },
    options.map(([v, t]) => h("option", { value: JSON.stringify(v), selected: v === obj[key] }, t))), hint);

/** Buttons that reorder or remove an entry of a list. */
const listButtons = (list, i, name) => h("div", { class: "actions" },
  btn("Move up", () => { list.splice(i - 1, 0, ...list.splice(i, 1)); render(); }, "link", { disabled: i === 0 }),
  btn("Move down", () => { list.splice(i + 1, 0, ...list.splice(i, 1)); render(); }, "link", { disabled: i === list.length - 1 }),
  btn(`Remove ${name}`, () => { list.splice(i, 1); render(); }, "link"));

// ---------------------------------------------------------------- pages

const opened = new Set(); // which list entries stay open across re-renders

const pages = {
  health: { title: "Health", section: "service", draw: drawHealth },
  models: { title: "Models", section: "models", draw: drawModels },
  features: { title: "Features", section: "features", draw: drawFeatures },
  pricing: { title: "Pricing", section: "pricing", draw: drawPricing },
  content: { title: "Content", section: "content", draw: drawContent },
  users: { title: "Users", draw: drawUsers },
  inbox: { title: "Inbox", draw: drawInbox },
  history: { title: "History", draw: drawHistory },
};

let healthRange = "24h";
async function drawHealth(main) {
  const data = await api("GET", `health?range=${healthRange}`);
  const service = state.draft.service;
  const status = statusLine(data, state.saved.service.maintenance);
  const models = byModel(data.metrics);
  const failures = data.metrics.filter((m) => errorText[m.code]);
  const errors = Object.entries(Object.groupBy(failures, (m) => m.code)).map(([code, ms]) => [code, ms.reduce((n, m) => n + m.count, 0)]).sort((a, b) => b[1] - a[1]);
  const appCheck = (code) => data.metrics.filter((m) => m.model === "app-check" && m.code === code).reduce((n, m) => n + m.count, 0);
  const genuine = appCheck("genuine");
  const unverified = appCheck("unverified");
  const free = data.key.freeRequests;

  add(main,
    h("div", { class: "status" }, statusIcon(status.level), h("div", null, h("h1", null, status.title), h("p", { class: "muted" }, status.detail))),
    h("dl", { class: "facts" },
      free && fact("Free AI replies left today", `${num(free.remaining)} of ${num(free.limit)}`),
      data.key.spentToday !== undefined && data.key.spentToday !== null && fact("Spent on AI today", `$${Number(data.key.spentToday).toFixed(2)}`),
      data.key.limitRemaining !== undefined && data.key.limitRemaining !== null && fact("Left before your spending limit", `$${Number(data.key.limitRemaining).toFixed(2)}`),
      fact("People active today", `${num(data.totals.activeToday)} of ${num(data.totals.users)}`),
      fact("Credits people hold", num(data.totals.credits))),

    h("div", { class: "line" }, h("h2", null, "Replies"),
      h("select", { class: "auto", "aria-label": "Time range", onchange: (e) => { healthRange = e.target.value; render(); } },
        h("option", { value: "24h", selected: healthRange === "24h" }, "Last 24 hours"), h("option", { value: "7d", selected: healthRange === "7d" }, "Last 7 days"))),
    chart(byHour(data)),
    models.length > 0 && h("div", { class: "scroll gap" }, h("table", null,
      h("thead", null, h("tr", null, ["Model", "Answered", "Failed", "Average time", "Tokens"].map((t, i) => h("th", { class: i ? "n" : null, scope: "col" }, t)))),
      h("tbody", null, models.map((m) => h("tr", null, h("td", null, m.model), h("td", { class: "n" }, num(m.ok)), h("td", { class: "n" }, num(m.failed)),
        h("td", { class: "n" }, m.ok ? `${(m.latencyMs / m.ok / 1000).toFixed(1)} s` : "none"), h("td", { class: "n" }, num(m.tokens))))))),
    errors.length > 0 && [h("h2", null, "What went wrong"),
      h("div", { class: "rows" }, errors.map(([code, n]) => h("div", { class: "row line" }, h("div", null, h("h3", null, errorText[code][0]), h("span", { class: "muted small" }, errorText[code][1])), h("span", null, num(n)))))],

    h("h2", null, "Service"),
    toggle(service, "maintenance", "Maintenance mode", "Nobody can send messages. Saved chats and settings keep working."),
    text(service, "message", "Message shown during maintenance", "Leave empty for a standard message.", { maxlength: 300 }),
    select(service, "appCheck", "Block copies that are not your genuine app", [["report", "Only count them"], ["enforce", "Block them"], ["off", "Do not check"]],
      genuine + unverified === 0 ? "No messages checked yet. Keep this on “Only count them” until you see genuine copies here."
        : `In this period ${num(genuine)} messages came from genuine copies and ${num(unverified)} from others. Blocking also stops copies installed outside Google Play.`),

    h("h2", null, "Keys and setup"),
    h("p", { class: "muted" }, "Keys are stored by Cloudflare and are never shown here. The setup guide explains how to change one."),
    h("div", { class: "rows" }, Object.entries({
      OPENROUTER_API_KEY: "OpenRouter key, needed for every reply", SESSION_SECRET: "Panel sign-in secret", ADMIN_EMAILS: "Who can open this panel",
      GITHUB_TOKEN: "Optional: files feedback as GitHub issues", GITHUB_REPO: "Optional: the repository for those issues",
    }).map(([key, what]) => h("div", { class: "row line" }, h("div", null, h("h3", null, key), h("span", { class: "muted small" }, what)),
      h("span", { class: data.secrets[key] ? "good" : "muted" }, data.secrets[key] ? "Set" : "Not set")))),
  );
}
const fact = (label, value) => h("div", null, h("dt", null, label), h("dd", null, value));
const statusIcon = (level) => h("svg", { width: 26, height: 26, viewBox: "0 0 26 26", "aria-hidden": "true" },
  h("circle", { cx: 13, cy: 13, r: 13, fill: level === "good" ? "#0a8f1f" : level === "bad" ? "var(--bad)" : "var(--control)" }),
  h("path", { d: level === "good" ? "M7 13.5l4 4 8-9" : level === "bad" ? "M13 6.5v8M13 18.4v.2" : "M8 13h10", fill: "none", stroke: "#fff", "stroke-width": 2.6, "stroke-linecap": "round", "stroke-linejoin": "round" }));

/** Stacked columns: answered below, failed on top. */
function chart(points) {
  const W = 800, H = 200, L = 40, B = 24, T = 8;
  const top = Math.max(4, ...points.map((p) => p.ok + p.failed));
  const step = [1, 2, 5].flatMap((n) => [1, 10, 100, 1e3, 1e4, 1e5].map((m) => n * m)).sort((a, b) => a - b).find((s) => top / s <= 4) ?? top;
  const max = Math.ceil(top / step) * step;
  const y = (v) => H - B - (v / max) * (H - B - T);
  const slot = (W - L) / points.length;
  const w = Math.min(24, slot - 4);
  const column = (x, from, to, fill, round) => {
    if (to <= from) return null;
    const y1 = y(to), y0 = y(from) - (from > 0 ? 2 : 0), r = round ? Math.min(4, w / 2, Math.max(0, y0 - y1)) : 0;
    return y0 > y1 && h("path", { fill, d: `M${x} ${y0}V${y1 + r}q0 ${-r} ${r} ${-r}h${w - 2 * r}q${r} 0 ${r} ${r}V${y0}z` });
  };
  const tip = h("div", { class: "tip", hidden: true });
  const show = (p, i) => { tip.hidden = false; tip.textContent = `${p.label}\n${num(p.ok)} answered\n${num(p.failed)} failed`; tip.style.left = `${Math.min(88, Math.max(12, ((L + slot * (i + 0.5)) / W) * 100))}%`; tip.style.top = `${(y(p.ok + p.failed) / H) * 100 - 2}%`; };
  const hide = () => (tip.hidden = true);
  return h("div", null,
    h("div", { class: "legend" }, h("span", null, swatch("var(--bar)"), "Answered"), h("span", null, swatch("var(--bad)"), "Failed")),
    h("div", { class: "chart" },
      h("svg", { viewBox: `0 0 ${W} ${H}`, role: "group", "aria-label": "Answered and failed replies over time" },
        Array.from({ length: max / step + 1 }, (_, i) => i * step).map((v) => h("g", null,
          h("line", { class: "axis", x1: L, x2: W, y1: y(v), y2: y(v) }), h("text", { class: "tick", x: L - 8, y: y(v) + 4, "text-anchor": "end" }, num(v)))),
        points.map((p, i) => {
          const x = L + slot * i + (slot - w) / 2;
          return h("g", null,
            h("rect", { class: "hit", x: L + slot * i, y: T, width: slot, height: H - B - T, fill: "transparent", tabindex: 0, role: "img",
              "aria-label": `${p.label}: ${p.ok} answered, ${p.failed} failed`, onmouseenter: () => show(p, i), onmouseleave: hide, onfocus: () => show(p, i), onblur: hide }),
            h("g", { "pointer-events": "none" }, column(x, 0, p.ok, "var(--bar)", p.failed === 0), column(x, p.ok, p.ok + p.failed, "var(--bad)", true)),
            p.tick && h("text", { class: "tick", x: L + slot * (i + 0.5), y: H - 6, "text-anchor": "middle" }, p.tick));
        })), tip),
    h("details", { class: "small" }, h("summary", { class: "muted" }, "Show as a table"),
      h("div", { class: "scroll" }, h("table", null, h("thead", null, h("tr", null, h("th", { scope: "col" }, "Time"), h("th", { class: "n", scope: "col" }, "Answered"), h("th", { class: "n", scope: "col" }, "Failed"))),
        h("tbody", null, points.filter((p) => p.ok + p.failed > 0).map((p) => h("tr", null, h("td", null, p.label), h("td", { class: "n" }, num(p.ok)), h("td", { class: "n" }, num(p.failed)))))))));
}
function swatch(color) { const i = h("i"); i.style.background = color; return i; }

function drawModels(main) {
  const models = state.draft.models;
  const heading = h("h1", null, "Models");
  add(main, heading, h("p", { class: "muted" }, "What people can choose in the app, in this order. New models appear without an app update."),
    h("div", { class: "rows" }, models.map((m, i) => h("details", { class: "row", open: opened.has(m), ontoggle: (e) => (e.target.open ? opened.add(m) : opened.delete(m)) },
      h("summary", null, h("h3", null, m.name || "New model"), h("span", { class: "id" }, m.id),
        h("span", { class: "end tags" }, m.recommended && h("span", { class: "tag" }, "Default"), !m.enabled && h("span", { class: "tag" }, "Hidden"),
          m.enabled && m.isFree === false && !m.credits && h("span", { class: "tag bad" }, "You pay, people do not"), h("span", { class: "muted" }, m.credits ? `${m.credits} credits` : "Free"))),
      h("div", { class: "inside" },
        toggle(m, "enabled", "Shown in the app", "Hidden models can still serve as a backup."),
        toggle(m, "recommended", "Default", "Marked as recommended and used by new installs. The first default in the list wins."),
        h("div", { class: "grid" }, text(m, "name", "Name in the app", null, { maxlength: 60 }), text(m, "description", "Short description", null, { maxlength: 160 })),
        h("div", { class: "grid" },
          number(m, "credits", "Credits per reply", "0 makes it free. Failed replies are never charged."),
          select(m, "fallbackId", "Backup model", [["", "None"], ...models.filter((x) => x !== m).map((x) => [x.id, x.name || x.id])], "Answers when this one fails, at this model's price. If the backup costs you money, so does each reply it gives.")),
        h("details", null, h("summary", null, "Technical details"), h("div", { class: "grid" },
          text(m, "id", "OpenRouter model ID", "For example google/gemma-4-31b-it:free"),
          number(m, "contextLength", "Context length (tokens)", "How much conversation it can read."),
          number(m, "maxOutputTokens", "Longest reply (tokens)", "Empty if unknown."),
          select(m, "supportsVision", "Reads photos", [[true, "Yes"], [false, "No"], [null, "Unknown"]]),
          select(m, "isFree", "Costs you", [[true, "Nothing"], [false, "Money per reply"], [null, "Unknown"]]))),
        h("div", { class: "actions" }, testButton(m.id)),
        listButtons(models, i, "model"))))),
    h("h2", null, "Add a model"), modelSearch(models),
    h("details", null, h("summary", null, "Import the old list from Firebase"),
      h("div", { class: "inside" }, h("p", { class: "muted" }, "Paste the value of ai_models from Firebase Remote Config. Any key inside it is thrown away here and never sent."),
        importBox(models))));
}

function testButton(id) {
  const out = h("span", { class: "small", role: "status" });
  const b = btn("Test this model", async () => {
    b.disabled = true;
    out.className = "small muted";
    out.textContent = "Asking for one short reply…";
    try {
      const r = await api("POST", "test", { model: id });
      out.className = `small ${r.ok ? "good" : "bad"}`;
      out.textContent = r.ok ? `Works. Answered in ${(r.ms / 1000).toFixed(1)} s${r.answeredBy && r.answeredBy !== id ? ` by ${r.answeredBy}` : ""}.` : `Failed: ${r.error}`;
    } catch (e) { out.className = "small bad"; out.textContent = e.message; }
    b.disabled = false;
  });
  return [b, out];
}

let catalogue; // OpenRouter's public list, loaded once by the browser
function modelSearch(models) {
  const results = h("div", { class: "rows" });
  const search = async (e) => {
    const q = e.target.value.trim().toLowerCase();
    if (q.length < 2) return results.replaceChildren();
    try {
      catalogue ??= (await (await fetch("https://openrouter.ai/api/v1/models")).json()).data.map(fromCatalogue);
    } catch {
      return results.replaceChildren(h("p", { class: "bad" }, "OpenRouter's model list could not be loaded. Try again in a moment."));
    }
    if (e.target.value.trim().toLowerCase() !== q) return; // a newer search is under way
    const found = catalogue.filter((m) => `${m.model.id} ${m.model.name}`.toLowerCase().includes(q)).slice(0, 12);
    results.replaceChildren(...(found.length ? found.map(({ model, price }) => {
      const added = models.some((m) => m.id === model.id);
      return h("div", { class: "row line" },
        h("div", null, h("h3", null, model.name), h("div", { class: "id" }, model.id), h("div", { class: "muted small" }, [price, model.supportsVision ? "reads photos" : "text only"].join(", "))),
        btn(added ? "Added" : "Add", () => { const m = { ...model }; models.push(m); opened.add(m); render(); }, "btn", { disabled: added }));
    }) : [h("p", { class: "muted" }, "No model matches. Try part of the name, such as gemma or free.")]));
  };
  return h("div", null, labelled("Search OpenRouter", h("input", { type: "search", placeholder: "gemma, free, vision…", oninput: search }), "Photos need a model that reads photos. PDFs and text files work with all of them."), results);
}

function importBox(models) {
  const input = h("textarea", { "aria-label": "Old ai_models value", autocomplete: "off", spellcheck: "false" });
  return h("div", null, input, h("div", { class: "actions" }, btn("Import", () => {
    try {
      const added = fromFirebaseJson(input.value, models);
      input.value = "";
      models.push(...added);
      render();
      toast(`${added.length} models added. Check them, then save.`);
    } catch (e) { toast(e.message); }
  })));
}

const FEATURE_TEXT = {
  images: ["Photos", "Send photos from the camera or gallery."], files: ["Files", "Send PDF and text files."],
  memory: ["Memory", "Facts the assistant remembers between chats."], savedPrompts: ["Saved prompts", "A library of reusable prompts."],
  checkIn: ["Daily check-in", "Credits for opening the app every day."], ads: ["Ads for credits", "Watch an ad, earn credits."],
  subscription: ["Pro plans page", "Shows the plans from Pricing. It does not take payments yet."], cloudBackup: ["Google Drive backup", "Back up and restore chats."],
  usage: ["Usage statistics", "Shows people their own usage."], feedback: ["Feedback form", "Messages arrive in your Inbox."],
};
function drawFeatures(main) {
  add(main, h("h1", null, "Features"), h("p", { class: "muted" }, "Turn parts of the app on or off, for everyone or for some people first. Raising the share keeps a feature for everyone who already has it."),
    h("div", { class: "rows" }, Object.entries(state.draft.features).map(([key, f]) => {
      const share = number(f, "percent", "Share of people (%)", null, { max: 100 });
      share.hidden = !f.enabled;
      return h("div", { class: "row line" }, toggle(f, "enabled", FEATURE_TEXT[key]?.[0] ?? key, FEATURE_TEXT[key]?.[1], () => (share.hidden = !f.enabled)), share);
    })));
}

function drawPricing(main) {
  const p = state.draft.pricing;
  const rewards = p.checkInRewards;
  add(main, h("h1", null, "Pricing"), h("p", { class: "muted" }, "Credits, limits and plans. The price of a reply is set per model, on the Models page."),
    h("h2", null, "Limits per person"),
    h("div", { class: "grid" }, number(p, "dailyMessages", "Messages per day", "0 means no limit."), number(p, "perMinute", "Messages per minute", "Stops floods and automated abuse.", { min: 1 })),
    h("h2", null, "Earning credits"),
    h("div", { class: "grid" }, number(p, "signupCredits", "Welcome credits", "Given once to each new install."), number(p, "adReward", "Credits per ad"), number(p, "adDailyCap", "Rewarded ads per day")),
    h("p", null, "Daily check-in, by day of the streak"),
    h("div", { class: "actions" }, rewards.map((r, i) => number(rewards, i, `Day ${i + 1}`))),
    number(p, "importCap", "Old balance limit", "Most credits a person can bring over from app versions that kept the balance on the phone."),
    h("h2", null, "Plans shown in the app"),
    h("p", { class: "muted" }, "Display only. Charging money needs Google Play billing, which is not connected yet."),
    h("div", { class: "rows" }, p.plans.map((q, i) => h("details", { class: "row", open: opened.has(q), ontoggle: (e) => (e.target.open ? opened.add(q) : opened.delete(q)) },
      h("summary", null, h("h3", null, q.title || (q.period === "year" ? "Yearly plan" : "Monthly plan")), h("span", { class: "end" }, q.price)),
      h("div", { class: "inside" },
        h("div", { class: "grid" }, text(q, "price", "Price", null, { maxlength: 30 }), select(q, "period", "Billed every", [["month", "Month"], ["year", "Year"]]), number(q, "savePercent", "Saving shown (%)", "0 hides it.", { max: 99 })),
        text(q, "title", "Title", "Empty uses the app's own translated title.", { maxlength: 60 }),
        lines(q, "features", "Benefits, one per line", "Empty uses the app's own translated list."),
        toggle(q, "popular", "Highlight as best value"),
        listButtons(p.plans, i, "plan"))))),
    h("div", { class: "actions" }, btn("Add a plan", () => { const q = { id: `plan_${Date.now()}`, title: "", price: "", period: "month", features: [], popular: false, savePercent: 0 }; p.plans.push(q); opened.add(q); render(); })));
}

const LANGUAGES = { en: "English", ar: "Arabic", de: "German", es: "Spanish", fr: "French", hi: "Hindi", it: "Italian", pt: "Portuguese", ur: "Urdu", zh: "Chinese" };
const FAQ_CATEGORIES = [["GETTING_STARTED", "Getting started"], ["ACCOUNT_BILLING", "Account and billing"], ["USING_AI", "Using AI"], ["TROUBLESHOOTING", "Troubleshooting"]];
let faqLang = "en";
function drawContent(main) {
  const c = state.draft.content;
  const faqs = c.faqs[faqLang];
  add(main, h("h1", null, "Content"), h("p", { class: "muted" }, "Text the app shows. Anything left empty uses the text built into the app."),
    h("h2", null, "Announcement"),
    toggle(c.announcement, "enabled", "Show it above the chat", "People can dismiss it. Changing the text shows it again."),
    text(c.announcement, "title", "Title", null, { maxlength: 80 }), area(c.announcement, "body", "Text", null, { maxlength: 600 }),
    text(c.announcement, "url", "Link", "Optional. Starts with https://", { type: "url" }),

    h("h2", null, "App update notice"),
    h("div", { class: "grid" },
      number(c.update, "versionCode", "Latest version code", "People on a lower code are offered the update. 0 turns it off."),
      text(c.update, "versionName", "Latest version name", "For example 2.4.0", { maxlength: 30 }),
      number(c.update, "minVersionCode", "Oldest allowed version code", "Lower versions must update before they can continue."),
      text(c.update, "releaseDate", "Release date", null, { maxlength: 40 })),
    text(c.update, "url", "Download link", "Empty opens your Google Play page.", { type: "url" }),
    lines(c.update, "changelog", "What is new, one per line"),

    h("h2", null, "Questions and answers"),
    labelled("Language", h("select", { onchange: (e) => { faqLang = e.target.value; render(); } }, Object.entries(LANGUAGES).map(([k, v]) => h("option", { value: k, selected: k === faqLang }, `${v}${c.faqs[k]?.length ? " (yours)" : ""}`)))),
    !faqs?.length
      ? h("div", null, h("p", { class: "muted" }, `The app shows its built-in ${LANGUAGES[faqLang]} answers.`), btn("Edit the built-in answers", async () => {
          try {
            c.faqs[faqLang] = await (await fetch(`faqs/faqs${faqLang === "en" ? "" : `_${faqLang}`}.json`)).json();
            render();
          } catch { toast("The built-in answers could not be loaded."); }
        }))
      : h("div", null, h("div", { class: "rows" }, faqs.map((f, i) => h("details", { class: "row", open: opened.has(f), ontoggle: (e) => (e.target.open ? opened.add(f) : opened.delete(f)) },
          h("summary", null, h("h3", { dir: "auto" }, f.question || "New question")),
          h("div", { class: "inside" }, text(f, "question", "Question", null, { dir: "auto" }), area(f, "answer", "Answer", null, { dir: "auto" }), select(f, "category", "Group", FAQ_CATEGORIES), listButtons(faqs, i, "question"))))),
        h("div", { class: "actions" }, btn("Add a question", () => { const f = { question: "", answer: "", category: "GETTING_STARTED" }; faqs.push(f); opened.add(f); render(); }),
          btn("Go back to the built-in answers", () => { delete c.faqs[faqLang]; render(); }, "link"))),

    h("h2", null, "Terms of service"),
    area(c, "terms", "Terms", "Supports **bold**, headings with # and lists with -. Shown in every language."));
}

let userQuery = "";
async function drawUsers(main) {
  const list = h("div", { class: "rows" });
  const load = async () => {
    const { users } = await api("GET", `users?q=${encodeURIComponent(userQuery)}`);
    list.replaceChildren(...(users.length ? users.map(userRow) : [h("p", { class: "muted" }, userQuery ? "No user ID starts with that." : "Nobody has used this server yet.")]));
  };
  add(main, h("h1", null, "Users"), h("p", { class: "muted" }, "Each install has an anonymous ID. Chats are stored only on people's phones, so they are not here."),
    labelled("Find by user ID", h("input", { type: "search", value: userQuery, oninput: (e) => { userQuery = e.target.value; load().catch((x) => toast(x.message)); } }), "Reports and feedback in the Inbox link to the user."), list);
  await load();

  function userRow(u) {
    const change = h("input", { type: "number", "aria-label": "Credits to add or remove", placeholder: "+10 or -10" });
    const apply = async (body, done) => { try { await api("POST", `users/${encodeURIComponent(u.uid)}`, body); toast(done); await load(); } catch (e) { toast(e.message); } };
    return h("details", { class: "row" },
      h("summary", null, h("h3", null, u.uid.slice(0, 10)), u.blocked === 1 && h("span", { class: "tag bad" }, "Blocked"),
        h("span", { class: "end muted" }, `${num(u.credits)} credits, ${num(u.messages)} messages, seen ${ago(u.lastSeen)}`)),
      h("div", { class: "inside" }, h("p", { class: "id" }, `${u.uid}, joined ${new Date(u.createdAt).toLocaleDateString()}, check-in streak ${u.streak}`),
        h("div", { class: "actions" }, change, btn("Change credits", () => { const n = Math.trunc(Number(change.value)); if (n) apply({ credits: n }, "Credits changed."); })),
        btn(u.blocked ? "Unblock" : "Block from sending messages", () => apply({ blocked: !u.blocked }, u.blocked ? "Unblocked." : "Blocked."), "btn")));
  }
}

async function drawInbox(main) {
  const { inbox } = await api("GET", "inbox");
  state.waiting = inbox.filter((i) => !i.done).length;
  drawNav();
  add(main, h("h1", null, "Inbox"), h("p", { class: "muted" }, "Replies people reported, and their feedback. Google Play expects you to look at reports."),
    inbox.length === 0 ? h("p", null, "Nothing here yet.") : h("div", { class: "rows" }, inbox.map((i) => h("details", { class: "row", open: !i.done },
      h("summary", null, h("h3", null, i.kind === "report" ? `Reported reply: ${i.title}` : i.title), i.done === 1 && h("span", { class: "tag" }, "Done"), h("span", { class: "end muted" }, ago(i.at))),
      h("div", { class: "inside" }, i.excerpt && h("blockquote", { dir: "auto" }, i.excerpt), i.body && h("p", { dir: "auto" }, i.body), i.model && h("p", { class: "id" }, `Written by ${i.model}`),
        h("div", { class: "actions" },
          btn(i.done ? "Mark as open" : "Mark as done", async () => { try { await api("POST", `inbox/${i.id}`, { done: !i.done }); render(); } catch (e) { toast(e.message); } }),
          i.uid && btn("Show the user", () => { userQuery = i.uid; go("users"); }, "link")))))));
}

async function drawHistory(main) {
  const { history } = await api("GET", "history");
  add(main, h("h1", null, "History"), h("p", { class: "muted" }, "Every change, newest first. Restoring brings a section back to how it was after that change."),
    history.length === 0 ? h("p", null, "No changes yet.") : h("div", { class: "rows" }, history.map((entry, i) => {
      const value = JSON.parse(entry.value);
      const isUser = entry.section === "user";
      const older = history.slice(i + 1).find((x) => x.section === entry.section);
      const changes = isUser ? diff({}, value) : older ? diff(JSON.parse(older.value), value) : null;
      return h("details", { class: "row" },
        h("summary", null, h("h3", null, isUser ? "User changed" : `${TITLES[entry.section]} changed`), h("span", { class: "end muted" }, ago(entry.at))),
        h("div", { class: "inside" }, h("p", { class: "small muted" }, `By ${entry.admin}`),
          changes === null ? h("p", null, "How it was before the first change.") : changes.length === 0 ? h("p", null, "Saved without differences.")
            : h("ul", { class: "small" }, changes.slice(0, 40).map((c) => h("li", null, c)), changes.length > 40 && h("li", null, `and ${changes.length - 40} more`)),
          !isUser && btn("Restore this version", async () => {
            if (!confirm(`Bring ${TITLES[entry.section]} back to this version? The app will use it right away.`)) return;
            try {
              await api("POST", `history/${entry.id}/restore`, {});
              await loadServerCopy(entry.section);
              toast(`${TITLES[entry.section]} restored.`);
            } catch (e) { toast(e.message); }
          })));
    })));
}

// ---------------------------------------------------------------- frame

function drawNav() {
  $("nav")?.replaceChildren(...Object.entries(pages).map(([key, p]) => h("button", { type: "button", "aria-current": key === state.page ? "page" : null, onclick: () => go(key) }, p.title,
    p.section && isDirty(p.section) ? h("span", { class: "dot", role: "img", "aria-label": "unsaved changes" }) : key === "inbox" && state.waiting > 0 ? h("span", { class: "badge" }, String(state.waiting)) : null)));
}

function drawSaveBar(error) {
  drawNav();
  const section = pages[state.page].section;
  const bar = $(".save");
  bar.hidden = !section || !isDirty(section);
  if (bar.hidden) return;
  const saveButton = btn("Save changes", async () => {
    saveButton.disabled = true;
    try { await save(section); } catch (e) { drawSaveBar(e.message); }
  }, "btn primary");
  bar.replaceChildren(h("span", { class: `msg ${error ? "bad" : ""}`, role: error ? "alert" : null }, error ?? `Unsaved changes in ${TITLES[section]}`),
    btn("Discard", () => { state.draft[section] = structuredClone(state.saved[section]); render(); }), saveButton);
}

function go(page) { location.hash = page; }

let drawing = 0;
async function render() {
  const turn = ++drawing;
  const page = pages[state.page];
  const fresh = h("main", { tabindex: -1 });
  drawNav();
  drawSaveBar();
  try {
    await page.draw(fresh);
  } catch (e) {
    if (e.message === "Signed out") return;
    fresh.replaceChildren(h("h1", null, page.title), h("p", { class: "bad" }, e.message), btn("Try again", render));
  }
  if (turn !== drawing) return; // the owner already moved on
  document.title = `${page.title} | iChatAI control panel`;
  const y = scrollY;
  $("main").replaceWith(fresh);
  scrollTo(0, y);
}

function showFrame() {
  $("#app").replaceChildren(h("div", { class: "frame" },
    h("header", { class: "side" }, h("div", { class: "brand" }, h("img", { src: "icon.png", alt: "" }), "iChatAI"), h("nav", { "aria-label": "Sections" }),
      h("div", { class: "who" }, h("div", null, state.email), btn("Sign out", async () => { await api("POST", "logout", {}); location.reload(); }, "link"))),
    h("main")), h("div", { class: "save" }));
  route();
}

function route() {
  const page = location.hash.slice(1);
  state.page = pages[page] ? page : "health";
  scrollTo(0, 0);
  render();
  $("nav [aria-current]").scrollIntoView({ block: "nearest", inline: "center" });
}

function showLogin(message = "Only the owner's Google account can open it.") {
  const slot = h("div", { class: "g" });
  const note = h("p", { class: "muted", role: "status" }, message);
  $("#app").replaceChildren(h("div", { class: "login" }, h("img", { src: "icon.png", alt: "" }), h("h1", null, "iChatAI control panel"), note, slot));
  if (!state.clientId) { note.textContent = "GOOGLE_WEB_CLIENT_ID is not set on the server yet. The setup guide shows how."; return; }
  const ready = () => {
    google.accounts.id.initialize({
      client_id: state.clientId,
      callback: async ({ credential }) => {
        try { await api("POST", "login", { credential }); await start(); } catch (e) { note.className = "bad"; note.textContent = e.message; }
      },
    });
    google.accounts.id.renderButton(slot, { theme: "outline", size: "large", text: "signin_with" });
  };
  if (window.google?.accounts) return ready();
  document.head.append(h("script", { src: "https://accounts.google.com/gsi/client", onload: ready, onerror: () => { note.textContent = "Google sign-in could not be loaded. Check your connection or ad blocker, then reload."; } }));
}

async function start() {
  const { email, clientId } = await api("GET", "session");
  Object.assign(state, { email, clientId });
  if (!email) return showLogin();
  await loadState();
  api("GET", "inbox").then(({ inbox }) => { state.waiting = inbox.filter((i) => !i.done).length; drawNav(); }).catch(() => {});
  showFrame();
}

addEventListener("hashchange", () => state.saved && route());
addEventListener("beforeunload", (e) => { if (state.saved && Object.keys(TITLES).some(isDirty)) e.preventDefault(); });
start().catch((e) => $("#app").replaceChildren(h("div", { class: "login" }, h("h1", null, "The panel could not start"), h("p", { class: "bad" }, e.message), btn("Try again", () => location.reload()))));
