export interface Env {
  DB: D1Database;
  ASSETS: Fetcher;
  IP_LIMIT: { limit(options: { key: string }): Promise<{ success: boolean }> };

  FIREBASE_PROJECT_ID: string;
  FIREBASE_PROJECT_NUMBER: string;
  GOOGLE_WEB_CLIENT_ID: string;

  // Secrets
  OPENROUTER_API_KEY?: string;
  GITHUB_TOKEN?: string;
  /** "owner/repo" that receives feedback issues. Optional: feedback always reaches the panel's inbox. */
  GITHUB_REPO?: string;
  /** Comma-separated Google accounts allowed into the panel. */
  ADMIN_EMAILS?: string;
  SESSION_SECRET?: string;

  // Local development and tests only (.dev.vars)
  OPENROUTER_BASE_URL?: string;
  /** Public JWKS (JSON) that replaces Google's key servers, so test tokens can be verified offline. */
  DEV_JWKS?: string;
}

/** An error the client may see. `reason` is a stable code the app and panel map to their own text. */
export class HttpError extends Error {
  constructor(
    readonly status: number,
    readonly reason: string,
    message: string = reason,
    readonly headers: Record<string, string> = {},
  ) {
    super(message);
  }
}

export const json = (value: unknown, status = 200, headers: Record<string, string> = {}) =>
  new Response(JSON.stringify(value), {
    status,
    headers: { "content-type": "application/json; charset=utf-8", "cache-control": "no-store", "x-content-type-options": "nosniff", ...headers },
  });

/** Same envelope as OpenRouter, so the app has one error parser. */
export const errorResponse = (e: HttpError) =>
  json({ error: { code: e.status, message: e.message, metadata: { reason: e.reason } } }, e.status, e.headers);

export async function readJson(req: Request, maxChars: number): Promise<Record<string, unknown>> {
  if (Number(req.headers.get("content-length") ?? 0) > maxChars) throw new HttpError(413, "too_large", "Request is too large");
  const text = await req.text();
  if (text.length > maxChars) throw new HttpError(413, "too_large", "Request is too large");
  let value: unknown;
  try {
    value = JSON.parse(text);
  } catch {
    throw new HttpError(400, "bad_json", "Body is not valid JSON");
  }
  if (typeof value !== "object" || value === null || Array.isArray(value)) throw new HttpError(400, "bad_json", "Body must be a JSON object");
  return value as Record<string, unknown>;
}
