import { type Env, HttpError } from "./env";

const PER_DAY = { report: 30, feedback: 10 };

/** Stores a reported reply or feedback for the panel. Feedback is also filed as a GitHub issue when that is set up. */
export async function receiveInbox(env: Env, ctx: ExecutionContext, uid: string, kind: "report" | "feedback", body: Record<string, unknown>) {
  const text = (key: string, max: number) => (typeof body[key] === "string" ? (body[key] as string).trim().slice(0, max) : "");
  const title = text("title", 120);
  const message = text("body", 8_000);
  const excerpt = text("excerpt", 4_000);
  if (!title || (kind === "report" ? !excerpt : !message)) throw new HttpError(400, "bad_request", "Nothing to send");

  const now = Date.now();
  const { meta } = await env.DB.prepare(`INSERT INTO inbox (kind, uid, created_at, title, model, body, excerpt)
      SELECT ?1, ?2, ?3, ?4, ?5, ?6, ?7 WHERE (SELECT COUNT(*) FROM inbox WHERE uid = ?2 AND kind = ?1 AND created_at > ?3 - 86400000) < ?8`)
    .bind(kind, uid, now, title, text("model", 120) || null, message, excerpt || null, PER_DAY[kind]).run();
  if (meta.changes === 0) throw new HttpError(429, "too_many", "You have sent a lot today. Try again tomorrow.");

  if (kind === "feedback" && env.GITHUB_TOKEN && env.GITHUB_REPO) ctx.waitUntil(fileIssue(env, title, message));
  return { ok: true };
}

async function fileIssue(env: Env, title: string, body: string) {
  const res = await fetch(`https://api.github.com/repos/${env.GITHUB_REPO}/issues`, {
    method: "POST",
    headers: { authorization: `Bearer ${env.GITHUB_TOKEN}`, accept: "application/vnd.github+json", "user-agent": "ichatai-server" },
    body: JSON.stringify({ title, body, labels: ["feedback"] }),
  });
  if (!res.ok) console.error(JSON.stringify({ github: res.status }));
}
