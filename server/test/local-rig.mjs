// Runs the server without any real account: a fake AI provider plus test-only sign-in keys.
//   1. node test/local-rig.mjs      2. npx wrangler d1 migrations apply DB --local && npx wrangler dev
// Prints nothing secret. Tokens for tests are written to .wrangler/rig.json.
import { randomBytes } from "node:crypto";
import { existsSync, mkdirSync, readFileSync, writeFileSync } from "node:fs";
import { createServer } from "node:http";
import { exportJWK, exportPKCS8, generateKeyPair, importPKCS8, SignJWT } from "jose";

const vars = new URL("../.dev.vars", import.meta.url);
const rigFile = new URL("../.wrangler/rig.json", import.meta.url);
mkdirSync(new URL("../.wrangler/", import.meta.url), { recursive: true });

let rig = existsSync(rigFile) ? JSON.parse(readFileSync(rigFile, "utf8")) : null;
if (!rig) {
  if (existsSync(vars)) throw new Error(".dev.vars already exists and was not made by this rig. Move it away first.");
  const keys = await generateKeyPair("RS256", { extractable: true });
  rig = { privateKey: await exportPKCS8(keys.privateKey), session: randomBytes(32).toString("hex") };
  const jwks = JSON.stringify({ keys: [{ ...(await exportJWK(keys.publicKey)), kid: "k1", alg: "RS256" }] });
  writeFileSync(vars, [
    "FIREBASE_PROJECT_ID=demo-project", "FIREBASE_PROJECT_NUMBER=123", "GOOGLE_WEB_CLIENT_ID=demo-client", "OPENROUTER_API_KEY=fake",
    "OPENROUTER_BASE_URL=http://127.0.0.1:8788/api/v1", "ADMIN_EMAILS=owner@example.com", `SESSION_SECRET=${rig.session}`, `DEV_JWKS='${jwks}'`, "",
  ].join("\n"));
}
const key = await importPKCS8(rig.privateKey, "RS256");
const user = (uid) => new SignJWT({ sub: uid, firebase: { sign_in_provider: "anonymous" } }).setProtectedHeader({ alg: "RS256", kid: "k1" })
  .setIssuer("https://securetoken.google.com/demo-project").setAudience("demo-project").setExpirationTime("12h").sign(key);
rig.admin = await new SignJWT({ email: "owner@example.com" }).setProtectedHeader({ alg: "HS256" }).setExpirationTime("12h").sign(new TextEncoder().encode(rig.session));
rig.users = Object.fromEntries(await Promise.all(["demo-user", "second-user"].map(async (u) => [u, await user(u)])));
writeFileSync(rigFile, JSON.stringify(rig));

createServer(async (req, res) => {
  const chunks = [];
  for await (const c of req) chunks.push(c);
  if (req.url.endsWith("/key")) {
    res.setHeader("content-type", "application/json");
    return res.end(JSON.stringify({ data: { usage_daily: 0.12, limit: 10, limit_remaining: 9.88, free_model_daily_requests: { used: 13, limit: 50, remaining: 37 } } }));
  }
  const body = JSON.parse(Buffer.concat(chunks).toString() || "{}");
  if (body.model?.includes("broken")) { res.statusCode = 503; return res.end(JSON.stringify({ error: { code: 503, message: "No provider available" } })); }
  // Describes what arrived, so a test can tell whether an attachment survived the whole way.
  const parts = (body.messages ?? []).flatMap((m) => (Array.isArray(m.content) ? m.content : []));
  const images = parts.filter((p) => p.type === "image_url").length;
  const files = parts.filter((p) => p.type === "file").map((p) => p.file.filename);
  const last = body.messages?.at(-1)?.content;
  const text = `**${body.model}** received ${body.messages?.length} messages, ${images} photos, files: ${files.join(", ") || "none"}. You wrote: ${(typeof last === "string" ? last : last?.find((p) => p.type === "text")?.text)?.slice(-300)}`;
  if (!body.stream) {
    res.setHeader("content-type", "application/json");
    return res.end(JSON.stringify({ model: body.model, choices: [{ message: { role: "assistant", content: text }, finish_reason: "stop" }], usage: { prompt_tokens: 20, completion_tokens: 10 } }));
  }
  res.setHeader("content-type", "text/event-stream");
  for (const word of text.split(/(?<= )/)) {
    res.write(`data: ${JSON.stringify({ model: body.model, choices: [{ delta: { content: word } }] })}\n\n`);
    await new Promise((r) => setTimeout(r, 15));
  }
  res.end(`data: ${JSON.stringify({ choices: [{ delta: {}, finish_reason: "stop" }], usage: { prompt_tokens: 20, completion_tokens: 10 } })}\n\ndata: [DONE]\n\n`);
}).listen(8788, "127.0.0.1", () => console.log("Fake AI provider on http://127.0.0.1:8788"));
