import { createLocalJWKSet, createRemoteJWKSet, jwtVerify, SignJWT, type JWTPayload, type JWTVerifyGetKey } from "jose";
import { type Env, HttpError } from "./env";

const KEY_URLS = {
  firebase: "https://www.googleapis.com/service_accounts/v1/jwk/securetoken@system.gserviceaccount.com",
  appCheck: "https://firebaseappcheck.googleapis.com/v1/jwks",
  google: "https://www.googleapis.com/oauth2/v3/certs",
};
const remote = new Map<string, JWTVerifyGetKey>(); // jose caches and rotates the keys inside each set

function keysFor(env: Env, name: keyof typeof KEY_URLS): JWTVerifyGetKey {
  if (env.DEV_JWKS) return createLocalJWKSet(JSON.parse(env.DEV_JWKS));
  let keys = remote.get(name);
  if (!keys) remote.set(name, (keys = createRemoteJWKSet(new URL(KEY_URLS[name]))));
  return keys;
}

async function verify(token: string, keys: JWTVerifyGetKey, issuer: string | string[], audience: string): Promise<JWTPayload | null> {
  try {
    return (await jwtVerify(token, keys, { issuer, audience, algorithms: ["RS256"] })).payload;
  } catch (e) {
    // A wrong token is the caller's fault; unreachable key servers are not.
    const code = e instanceof Error && "code" in e ? String(e.code) : "";
    if (code.startsWith("ERR_J") && code !== "ERR_JWKS_TIMEOUT" && code !== "ERR_JOSE_GENERIC") return null;
    throw new HttpError(503, "auth_unavailable", "Could not check the sign-in. Try again.");
  }
}

export interface AppUser { uid: string; anonymous: boolean }

export async function verifyUserToken(env: Env, token: string): Promise<AppUser> {
  const id = env.FIREBASE_PROJECT_ID;
  if (!id) throw new HttpError(503, "not_configured", "FIREBASE_PROJECT_ID is not set");
  const payload = token && (await verify(token, keysFor(env, "firebase"), `https://securetoken.google.com/${id}`, id));
  if (!payload || !payload.sub) throw new HttpError(401, "unauthorized", "Sign-in expired");
  return { uid: payload.sub, anonymous: (payload.firebase as { sign_in_provider?: string } | undefined)?.sign_in_provider === "anonymous" };
}

export const requireUser = (req: Request, env: Env) =>
  verifyUserToken(env, req.headers.get("authorization")?.replace(/^Bearer /i, "") ?? "");

/** True when the request comes from a genuine copy of the app (Firebase App Check). */
export async function isGenuineApp(req: Request, env: Env): Promise<boolean> {
  const token = req.headers.get("x-firebase-appcheck");
  const n = env.FIREBASE_PROJECT_NUMBER;
  if (!token || !n) return false;
  return (await verify(token, keysFor(env, "appCheck"), `https://firebaseappcheck.googleapis.com/${n}`, `projects/${n}`)) !== null;
}

// ---------------------------------------------------------------- panel sign-in

const COOKIE = "admin_session";
const SESSION_HOURS = 12;

function sessionKey(env: Env): Uint8Array {
  if (!env.SESSION_SECRET || env.SESSION_SECRET.length < 32) throw new HttpError(503, "not_configured", "SESSION_SECRET is missing or shorter than 32 characters");
  return new TextEncoder().encode(env.SESSION_SECRET);
}
const isAdmin = (env: Env, email: unknown): email is string =>
  typeof email === "string" && (env.ADMIN_EMAILS ?? "").toLowerCase().split(",").map((e) => e.trim()).filter(Boolean).includes(email.toLowerCase());

export async function signInAdmin(env: Env, credential: unknown): Promise<string> {
  if (!env.GOOGLE_WEB_CLIENT_ID) throw new HttpError(503, "not_configured", "GOOGLE_WEB_CLIENT_ID is not set");
  const payload = typeof credential === "string"
    ? await verify(credential, keysFor(env, "google"), ["https://accounts.google.com", "accounts.google.com"], env.GOOGLE_WEB_CLIENT_ID)
    : null;
  if (!payload || payload.email_verified !== true || !isAdmin(env, payload.email)) {
    throw new HttpError(403, "not_admin", "This Google account cannot open the panel");
  }
  const session = await new SignJWT({ email: payload.email })
    .setProtectedHeader({ alg: "HS256" }).setExpirationTime(`${SESSION_HOURS}h`).sign(sessionKey(env));
  return `${COOKIE}=${session}; HttpOnly; Secure; SameSite=Strict; Path=/admin; Max-Age=${SESSION_HOURS * 3600}`;
}
export const signOutCookie = `${COOKIE}=; HttpOnly; Secure; SameSite=Strict; Path=/admin; Max-Age=0`;

/** The signed-in admin's e-mail, or null. Removing someone from ADMIN_EMAILS ends their session at once. */
export async function currentAdmin(req: Request, env: Env): Promise<string | null> {
  const value = req.headers.get("cookie")?.match(new RegExp(`(?:^|;\\s*)${COOKIE}=([^;]+)`))?.[1];
  if (!value) return null;
  try {
    const { payload } = await jwtVerify(value, sessionKey(env), { algorithms: ["HS256"] });
    return isAdmin(env, payload.email) ? payload.email : null;
  } catch (e) {
    if (e instanceof HttpError) throw e;
    return null;
  }
}
