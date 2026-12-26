import { admin } from "./admin";
import { requireUser, verifyUserToken } from "./auth";
import { chat, count } from "./chat";
import { appConfig, featureOn, loadConfig } from "./config";
import { account, checkIn, deleteAccount, importBalance, mergeAccounts, rewardAd } from "./credits";
import { type Env, errorResponse, HttpError, json, readJson } from "./env";
import { receiveInbox } from "./inbox";

export default {
  async fetch(req: Request, env: Env, ctx: ExecutionContext): Promise<Response> {
    const url = new URL(req.url);
    try {
      return await route(req, env, ctx, url);
    } catch (e) {
      if (e instanceof HttpError) return errorResponse(e);
      console.error(JSON.stringify({ path: url.pathname, error: e instanceof Error ? e.stack : String(e) }));
      ctx.waitUntil(count(env, "server", "internal_error").catch(() => {}));
      return errorResponse(new HttpError(500, "internal", "Something went wrong"));
    }
  },

  /** Daily: health numbers are kept 30 days, credit history 180, handled inbox items 90, change history 1,000 rows. */
  async scheduled(_event: ScheduledController, env: Env): Promise<void> {
    const now = Date.now();
    const day = 86_400_000;
    await env.DB.batch([
      env.DB.prepare("DELETE FROM metrics WHERE hour < ?").bind(Math.floor((now - 30 * day) / 3_600_000)),
      env.DB.prepare("DELETE FROM ledger WHERE created_at < ?").bind(now - 180 * day),
      env.DB.prepare("DELETE FROM inbox WHERE done = 1 AND created_at < ?").bind(now - 90 * day),
      env.DB.prepare("DELETE FROM history WHERE id <= (SELECT MAX(id) FROM history) - 1000"),
    ]);
  },
};

async function route(req: Request, env: Env, ctx: ExecutionContext, url: URL): Promise<Response> {
  if (url.pathname.startsWith("/admin/api/")) return admin(req, env, url);

  switch (`${req.method} ${url.pathname}`) {
    case "GET /": return Response.redirect(`${url.origin}/admin/`, 302);
    case "GET /v1/health": {
      await env.DB.prepare("SELECT 1").first();
      return json({ ok: true });
    }
    case "POST /v1/chat/completions": return chat(req, env, ctx);
  }
  if (!url.pathname.startsWith("/v1/")) throw new HttpError(404, "not_found", "Not found");

  const [user, { config }] = await Promise.all([requireUser(req, env), loadConfig(env)]);
  switch (`${req.method} ${url.pathname}`) {
    case "GET /v1/config": return json(appConfig(config, user.uid, url.searchParams.get("lang") ?? "en"));
    case "GET /v1/me": return json(await account(env, user.uid, config));
    case "DELETE /v1/me": {
      await deleteAccount(env, user.uid);
      return json({ ok: true });
    }
    case "POST /v1/me/import": return json(await importBalance(env, user.uid, config, (await readJson(req, 200)).credits));
    case "POST /v1/me/merge": {
      const from = await verifyUserToken(env, String((await readJson(req, 10_000)).idToken ?? ""));
      return json(await mergeAccounts(env, from, user, config));
    }
    case "POST /v1/checkin": {
      if (!featureOn(config, "checkIn", user.uid)) throw new HttpError(403, "feature_off", "Check-in is turned off");
      return json(await checkIn(env, user.uid, config, (await readJson(req, 200)).tzOffsetMinutes));
    }
    case "POST /v1/rewards/ad": {
      if (!featureOn(config, "ads", user.uid)) throw new HttpError(403, "feature_off", "Ad rewards are turned off");
      return json(await rewardAd(env, user.uid, config));
    }
    case "POST /v1/reports": return json(await receiveInbox(env, ctx, user.uid, "report", await readJson(req, 20_000)));
    case "POST /v1/feedback": {
      if (!featureOn(config, "feedback", user.uid)) throw new HttpError(403, "feature_off", "Feedback is turned off");
      return json(await receiveInbox(env, ctx, user.uid, "feedback", await readJson(req, 20_000)));
    }
  }
  throw new HttpError(404, "not_found", "Not found");
}
