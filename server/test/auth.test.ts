import { afterEach, beforeEach, expect, it, vi } from "vitest";
import { ADMIN, as, call, env, PROJECT, reset, sign, userToken } from "./helpers";

beforeEach(reset);
afterEach(() => vi.restoreAllMocks());

const get = (token: string) => call("GET", "/v1/me", { headers: { authorization: `Bearer ${token}` } });

it("accepts a genuine app sign-in and rejects every forged one", async () => {
  expect((await get(await userToken("u1"))).status).toBe(200);
  const issuer = `https://securetoken.google.com/${PROJECT}`;
  const forged = {
    none: "",
    garbage: "abc.def.ghi",
    expired: await userToken("u1", "anonymous", { expired: true }),
    wrongKey: await userToken("u1", "anonymous", { wrongKey: true }),
    otherProject: await sign({ sub: "u1" }, issuer, "other-project"),
    otherIssuer: await sign({ sub: "u1" }, "https://evil.test", PROJECT),
    noSubject: await sign({}, issuer, PROJECT),
    unsigned: `${btoa('{"alg":"none"}')}.${btoa(JSON.stringify({ sub: "u1", iss: issuer, aud: PROJECT, exp: 9e9 }))}.`,
  };
  for (const [name, token] of Object.entries(forged)) expect((await get(token)).status, name).toBe(401);
});

const googleToken = (email: string, extra = {}) => sign({ email, email_verified: true, ...extra }, "https://accounts.google.com", "client-id");
const login = (credential: unknown, origin = "https://api.test") =>
  call("POST", "/admin/api/login", { body: { credential }, headers: { origin, "cf-connecting-ip": crypto.randomUUID() } });

it("opens the panel only for listed, verified Google accounts", async () => {
  const ok = await login(await googleToken(ADMIN.toUpperCase()));
  expect(ok.status).toBe(200);
  const cookie = ok.res.headers.get("set-cookie")!;
  for (const flag of ["HttpOnly", "Secure", "SameSite=Strict", "Path=/admin"]) expect(cookie).toContain(flag);

  expect((await login(await googleToken("stranger@example.com"))).status).toBe(403);
  expect((await login(await googleToken(ADMIN, { email_verified: false }))).status).toBe(403);
  expect((await login(await userToken("u1"))).status).toBe(403); // an app user's token is not a panel sign-in
  expect((await login(undefined)).status).toBe(403);
  expect((await login(await googleToken(ADMIN), "https://evil.test")).status).toBe(403);
});

it("ends a session when the account is removed from the list, and refuses forged cookies", async () => {
  const cookie = (await login(await googleToken(ADMIN))).res.headers.get("set-cookie")!.split(";")[0]!;
  expect((await call("GET", "/admin/api/state", { headers: { cookie } })).status).toBe(200);
  expect((await call("GET", "/admin/api/state", { headers: { cookie }, using: { ...env, ADMIN_EMAILS: "new@example.com" } })).status).toBe(401);
  expect((await call("GET", "/admin/api/state", { headers: { cookie }, using: { ...env, SESSION_SECRET: "y".repeat(40) } })).status).toBe(401);
  expect((await call("GET", "/admin/api/state")).status).toBe(401);
});

it("requires a sign-in on every panel route, and an app token does not count", async () => {
  for (const [method, path] of [["GET", "state"], ["PUT", "config/models"], ["GET", "history"], ["POST", "history/1/restore"], ["GET", "health"],
    ["GET", "users"], ["POST", "users/u1"], ["GET", "inbox"], ["POST", "inbox/1"], ["POST", "test"]] as const) {
    const r = await as("u1", method, `/admin/api/${path}`, method === "GET" ? undefined : {}, { origin: "https://api.test" });
    expect(r.status, `${method} ${path}`).toBe(401);
  }
});

it("refuses to run the panel with a weak or missing session secret", async () => {
  const r = await call("POST", "/admin/api/login", {
    body: { credential: await googleToken(ADMIN) }, headers: { origin: "https://api.test" }, using: { ...env, SESSION_SECRET: "short" },
  });
  expect(r.status).toBe(503);
});
