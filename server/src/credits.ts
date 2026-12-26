import type { AppUser } from "./auth";
import type { Config } from "./config";
import { type Env, HttpError } from "./env";

const DAY_MS = 86_400_000;
const LEDGER = "INSERT INTO ledger (uid, type, amount, created_at)";

/** Creates the account on first use (with the welcome credits). */
export async function ensureUser(env: Env, uid: string, config: Config): Promise<void> {
  const now = Date.now();
  const bonus = config.pricing.signupCredits;
  // In each batch the ledger row is written first, under the same condition as the change it records.
  await env.DB.batch([
    env.DB.prepare(`${LEDGER} SELECT ?1, 'signup', ?2, ?3 WHERE ?2 > 0 AND NOT EXISTS (SELECT 1 FROM users WHERE uid = ?1)`).bind(uid, bonus, now),
    env.DB.prepare("INSERT INTO users (uid, created_at, last_seen, credits) VALUES (?1, ?2, ?2, ?3) ON CONFLICT (uid) DO UPDATE SET last_seen = ?2").bind(uid, now, bonus),
  ]);
}

export async function account(env: Env, uid: string, config: Config) {
  await ensureUser(env, uid, config);
  const [user, rows] = await env.DB.batch<Record<string, number | string>>([
    env.DB.prepare("SELECT credits, streak, checkin_at, day, day_count, ad_day, ad_count, blocked, imported FROM users WHERE uid = ?").bind(uid),
    env.DB.prepare("SELECT id, type, amount, created_at AS at FROM ledger WHERE uid = ? AND amount <> 0 ORDER BY id DESC LIMIT 100").bind(uid),
  ]);
  const u = user!.results[0]!;
  const today = Math.floor(Date.now() / DAY_MS);
  return {
    credits: u.credits,
    streak: u.streak,
    lastCheckInAt: u.checkin_at,
    usedToday: u.day === today ? u.day_count : 0,
    dailyMessages: config.pricing.dailyMessages,
    adsLeft: Math.max(0, config.pricing.adDailyCap - (u.ad_day === today ? Number(u.ad_count) : 0)),
    blocked: u.blocked === 1,
    imported: u.imported === 1,
    transactions: rows!.results,
  };
}

// ---------------------------------------------------------------- earning

export async function checkIn(env: Env, uid: string, config: Config, tzOffsetMinutes: unknown) {
  // The day only ever moves forward, so changing the phone's time zone gains nothing.
  const offset = typeof tzOffsetMinutes === "number" ? Math.min(840, Math.max(-720, Math.trunc(tzOffsetMinutes))) : 0;
  const now = Date.now();
  const day = Math.floor((now + offset * 60_000) / DAY_MS);
  const rewards = JSON.stringify(config.pricing.checkInRewards);
  const next = `(CASE WHEN checkin_day = ?2 - 1 AND streak < ${config.pricing.checkInRewards.length} THEN streak + 1 ELSE 1 END)`;
  const reward = `json_extract(?3, '$[' || (${next} - 1) || ']')`;
  await ensureUser(env, uid, config);
  const [, changed] = await env.DB.batch([
    env.DB.prepare(`${LEDGER} SELECT uid, 'checkin:' || ${next}, ${reward}, ?4 FROM users WHERE uid = ?1 AND checkin_day < ?2`).bind(uid, day, rewards, now),
    env.DB.prepare(`UPDATE users SET credits = credits + ${reward}, streak = ${next}, checkin_day = ?2, checkin_at = ?4 WHERE uid = ?1 AND checkin_day < ?2`).bind(uid, day, rewards, now),
  ]);
  if (changed!.meta.changes === 0) throw new HttpError(409, "already_checked_in", "You already checked in today");
  return account(env, uid, config);
}

/**
 * shortcut: trusts the app that an ad was watched, bounded by the daily cap. Switch to AdMob server-side
 * verification once real ad units replace Google's test ones (test units cannot send verification callbacks).
 */
export async function rewardAd(env: Env, uid: string, config: Config) {
  const { adReward, adDailyCap } = config.pricing;
  const now = Date.now();
  const day = Math.floor(now / DAY_MS);
  const allowed = "uid = ?1 AND ?3 > (CASE WHEN ad_day = ?2 THEN ad_count ELSE 0 END)";
  await ensureUser(env, uid, config);
  const [, changed] = await env.DB.batch([
    env.DB.prepare(`${LEDGER} SELECT uid, 'ad', ?4, ?5 FROM users WHERE ${allowed}`).bind(uid, day, adDailyCap, adReward, now),
    env.DB.prepare(`UPDATE users SET credits = credits + ?4, ad_count = (CASE WHEN ad_day = ?2 THEN ad_count ELSE 0 END) + 1, ad_day = ?2 WHERE ${allowed}`).bind(uid, day, adDailyCap, adReward),
  ]);
  if (changed!.meta.changes === 0) throw new HttpError(429, "ad_limit", "No more ad rewards today");
  return account(env, uid, config);
}

/** Brings over the balance older app versions kept on the phone. Works once per account. */
export async function importBalance(env: Env, uid: string, config: Config, credits: unknown) {
  if (!Number.isInteger(credits) || (credits as number) < 0) throw new HttpError(400, "bad_request", "credits must be a whole number");
  const amount = Math.min(credits as number, config.pricing.importCap);
  await ensureUser(env, uid, config);
  await env.DB.batch([
    env.DB.prepare(`${LEDGER} SELECT uid, 'import', ?2, ?3 FROM users WHERE uid = ?1 AND imported = 0`).bind(uid, amount, Date.now()),
    env.DB.prepare("UPDATE users SET credits = credits + ?2, imported = 1 WHERE uid = ?1 AND imported = 0").bind(uid, amount),
  ]);
  return account(env, uid, config);
}

const MAX_MERGES = 5; // enough for a person's phones, too few to farm welcome credits into one account

/** Moves the balance of an anonymous install into the Google account the person just signed in to. */
export async function mergeAccounts(env: Env, from: AppUser, to: AppUser, config: Config) {
  if (!from.anonymous || to.anonymous || from.uid === to.uid) throw new HttpError(400, "bad_request", "Only an anonymous account can be merged into a Google account");
  await ensureUser(env, to.uid, config);
  const target = await env.DB.prepare("SELECT merges FROM users WHERE uid = ?").bind(to.uid).first<{ merges: number }>();
  if (target!.merges >= MAX_MERGES) throw new HttpError(409, "merge_limit", "Too many devices were merged into this account");
  await env.DB.batch([
    env.DB.prepare(`${LEDGER} SELECT ?2, 'merge', credits, ?3 FROM users WHERE uid = ?1`).bind(from.uid, to.uid, Date.now()),
    env.DB.prepare(`UPDATE users SET credits = credits + (SELECT credits FROM users WHERE uid = ?1), merges = merges + 1
      WHERE uid = ?2 AND EXISTS (SELECT 1 FROM users WHERE uid = ?1)`).bind(from.uid, to.uid),
    // Emptied rather than deleted: a deleted account would be created again with fresh welcome credits.
    env.DB.prepare("UPDATE users SET credits = 0, imported = 1 WHERE uid = ?1").bind(from.uid),
  ]);
  return account(env, to.uid, config);
}

export async function deleteAccount(env: Env, uid: string) {
  await env.DB.batch([
    env.DB.prepare("DELETE FROM ledger WHERE uid = ?").bind(uid),
    env.DB.prepare("DELETE FROM users WHERE uid = ?").bind(uid),
    env.DB.prepare("UPDATE inbox SET uid = NULL WHERE uid = ?").bind(uid),
  ]);
}

// ---------------------------------------------------------------- spending

export type Kind = "chat" | "summary";

/**
 * Checks every limit and takes the credits in one statement, so parallel requests cannot spend the same credit twice.
 * Background summaries are free but need the pass left by a finished reply.
 */
export async function reserve(env: Env, uid: string, config: Config, cost: number, kind: Kind): Promise<void> {
  const { dailyMessages, perMinute } = config.pricing;
  const now = Date.now();
  const day = Math.floor(now / DAY_MS);
  const minute = Math.floor(now / 60_000);
  const run = () => kind === "summary"
    ? env.DB.prepare("UPDATE users SET summary_pass = 0 WHERE uid = ?1 AND blocked = 0 AND summary_pass = 1").bind(uid).run()
    : env.DB.prepare(`UPDATE users SET credits = credits - ?2, last_seen = ?3, messages = messages + 1,
          day_count = (CASE WHEN day = ?4 THEN day_count ELSE 0 END) + 1, day = ?4,
          minute_count = (CASE WHEN minute = ?5 THEN minute_count ELSE 0 END) + 1, minute = ?5
        WHERE uid = ?1 AND blocked = 0 AND credits >= ?2
          AND (?6 = 0 OR ?6 > (CASE WHEN day = ?4 THEN day_count ELSE 0 END))
          AND ?7 > (CASE WHEN minute = ?5 THEN minute_count ELSE 0 END)`)
      .bind(uid, cost, now, day, minute, dailyMessages, perMinute).run();

  if ((await run()).meta.changes === 1) return;
  const known = await env.DB.prepare("SELECT 1 FROM users WHERE uid = ?").bind(uid).first();
  if (!known) {
    await ensureUser(env, uid, config);
    if ((await run()).meta.changes === 1) return;
  }
  const u = (await env.DB.prepare("SELECT blocked, credits, day, day_count FROM users WHERE uid = ?").bind(uid)
    .first<{ blocked: number; credits: number; day: number; day_count: number }>())!;
  if (u.blocked) throw new HttpError(403, "blocked", "This account cannot send messages");
  if (kind === "summary") throw new HttpError(409, "no_summary_pass", "No reply to summarise");
  if (u.credits < cost) throw new HttpError(402, "out_of_credits", "Not enough credits");
  if (dailyMessages > 0 && u.day === day && u.day_count >= dailyMessages) {
    throw new HttpError(429, "daily_limit", "Daily message limit reached", { "x-ratelimit-reset": String((day + 1) * DAY_MS) });
  }
  throw new HttpError(429, "too_fast", "Too many messages. Wait a moment.", { "retry-after": String(60 - Math.floor((now / 1000) % 60)) });
}

/** Ends a reservation: a finished reply is recorded, a failed one gives the credits and the daily message back. */
export async function settle(env: Env, uid: string, cost: number, kind: Kind, model: string, ok: boolean): Promise<void> {
  if (kind === "summary") return;
  if (ok) {
    await env.DB.batch([
      env.DB.prepare("UPDATE users SET summary_pass = 1 WHERE uid = ?").bind(uid),
      ...(cost > 0 ? [env.DB.prepare(`${LEDGER} VALUES (?, ?, ?, ?)`).bind(uid, `message:${model}`, -cost, Date.now())] : []),
    ]);
  } else {
    await env.DB.prepare("UPDATE users SET credits = credits + ?2, messages = messages - 1, day_count = MAX(0, day_count - 1) WHERE uid = ?1").bind(uid, cost).run();
  }
}
