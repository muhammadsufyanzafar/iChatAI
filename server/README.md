# iChatAI server and control panel

One small program on Cloudflare that

- holds your API keys, so they are no longer inside the app;
- passes chat messages to OpenRouter, with limits for every user (it never stores messages, photos or files);
- keeps credits, check-ins, reported replies and feedback;
- serves the control panel at `https://<your-server>/admin/`: models, features, prices, texts, health, and a history you can undo.

## Set it up (once)

You need [Node.js](https://nodejs.org) 22 or newer. Run every command inside this `server` folder.

### 1. Cloudflare

1. Create a free account at <https://dash.cloudflare.com/sign-up>.
2. Install the tools and connect them to your account (a browser window opens):

   ```powershell
   npm install
   ```
   ```powershell
   npx wrangler login
   ```
3. Create the database, then paste the `database_id` it prints into [wrangler.jsonc](wrangler.jsonc), replacing the zeros:

   ```powershell
   npx wrangler d1 create ichatai
   ```

### 2. Firebase and Google

All in the project the app already uses.

1. [Firebase console](https://console.firebase.google.com) → Project settings → General: copy **Project ID** and **Project number** into `FIREBASE_PROJECT_ID` and `FIREBASE_PROJECT_NUMBER` in `wrangler.jsonc`.
2. Authentication → Sign-in method: turn on **Anonymous** and **Google**. *Without Anonymous nobody can chat*: it is how the server tells phones apart.
3. [Google Cloud console → Credentials](https://console.cloud.google.com/apis/credentials), same project: open the OAuth client of type **Web application** and copy its client ID into `GOOGLE_WEB_CLIENT_ID`. Leave the page open, step 4 needs it.
4. Firebase console → App Check → Apps → your Android app: register **Play Integrity** with the SHA-256 of your signing key (Play Console → Test and release → App integrity shows it).

### 3. Keys

Each command asks for the value and stores it encrypted. Nobody can read it back, including you.

```powershell
npx wrangler secret put OPENROUTER_API_KEY
```
Use a **new** key from <https://openrouter.ai/settings/keys>, with a credit limit on it. Then:

```powershell
npx wrangler secret put ADMIN_EMAILS
```
The Google address you will open the panel with (several: separate them with commas).

```powershell
npx wrangler secret put SESSION_SECRET
```
Any 40 or more random characters. This prints some:

```powershell
node -e "console.log(require('crypto').randomBytes(32).toString('hex'))"
```

Optional, to also file feedback as GitHub issues: `GITHUB_TOKEN` (a fine-grained token that may only write issues in one repository) and `GITHUB_REPO` (`owner/repo`).

### 4. Publish

```powershell
npm run deploy
```

It prints your address, like `https://ichatai-server.<name>.workers.dev`. Now:

1. In the Web client from step 2.3, add that address under **Authorized JavaScript origins** and save (Google can take a few minutes to accept it).
2. Open `<address>/admin/` and sign in. The page always says what is still missing under **Health**.
3. To bring your current model list over: panel → Models → import, and paste the value of `ai_models` from Firebase Remote Config. Keys inside it are thrown away.

### 5. The app

Add one line to `local.properties` in the project's main folder, then build:

```
SERVER_URL=https://ichatai-server.<name>.workers.dev
```

`OPENROUTER_API_KEY`, `GITHUB_TOKEN`, `GITHUB_OWNER` and `GITHUB_REPO` in that file are no longer read and can be deleted.

## Replace the old keys

Keys that were ever part of an app build should be replaced, not reused.

1. Revoke old GitHub tokens at <https://github.com/settings/tokens>. Only sending feedback from old app versions stops working.
2. Put a low credit limit on the old OpenRouter key. Old app versions still use it.
3. When most people have the new version, delete that key. In the panel, Content → *Oldest allowed version code* makes the rest update.

## Every day

| I want to | Where |
|---|---|
| Add, hide or price a model | Models |
| Switch photos, files, check-in, ads, memory … on or off, or for part of the users | Features |
| Change limits, rewards and plan prices | Pricing |
| Change the announcement, FAQs, terms or the update notice | Content |
| See errors, traffic and what is not set up; pause the app | Health |
| Read reported replies and feedback (Google Play expects you to) | Inbox |
| Give credits to somebody, or block them | Users |
| Undo a change | History |

A change reaches open apps within about ten minutes, others when they start.

**App Check** (Health → *Block copies that are not your genuine app*) starts at *Only count them*. When nearly all messages come from genuine copies, switch to *Block them*. That also blocks builds you run from Android Studio.

## Limits worth knowing

- Cloudflare's free plan allows 100,000 requests a day and 10 ms of computing per request ([limits](https://developers.cloudflare.com/workers/platform/limits/)). Large photos use most of that. If Health shows errors on messages with photos, the $5 plan allows far more.
- OpenRouter's free models share one allowance between **all** your users: 50 messages a day, or 1,000 once you have ever bought $10 of credits ([FAQ](https://openrouter.ai/docs/faq)).
- Balances from older app versions are taken on trust, once per install, up to Pricing → *Old balance limit*. Set it to 0 once most people have moved over, and before you make models cost credits.
- Google's test ads cannot prove that somebody watched them. Rewards are capped per day; set up server-side verification when you switch to real ad units.

## Work on it

```powershell
npm test
```
```powershell
npm run typecheck
```

To try it on this computer, `node test/local-rig.mjs` starts a stand-in for OpenRouter and writes test-only settings; `npm run dev` then starts the server on port 8787. An Android emulator reaches it at `http://10.0.2.2:8787` (debug builds only).

`npm run deploy` copies the FAQs from the app first, so both always match.
