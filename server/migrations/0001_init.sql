-- One JSON document per section; every save is also a history row, so undo = restore a row.
CREATE TABLE config (
  section TEXT PRIMARY KEY,
  value   TEXT NOT NULL,
  version INTEGER NOT NULL
);

CREATE TABLE history (
  id         INTEGER PRIMARY KEY AUTOINCREMENT,
  section    TEXT NOT NULL,
  version    INTEGER NOT NULL,
  value      TEXT NOT NULL,
  admin      TEXT NOT NULL,
  created_at INTEGER NOT NULL
);

CREATE TABLE users (
  uid          TEXT PRIMARY KEY,
  created_at   INTEGER NOT NULL,
  last_seen    INTEGER NOT NULL,
  blocked      INTEGER NOT NULL DEFAULT 0,
  credits      INTEGER NOT NULL DEFAULT 0 CHECK (credits >= 0),
  messages     INTEGER NOT NULL DEFAULT 0,
  day          INTEGER NOT NULL DEFAULT 0,  -- UTC day of day_count
  day_count    INTEGER NOT NULL DEFAULT 0,
  minute       INTEGER NOT NULL DEFAULT 0,
  minute_count INTEGER NOT NULL DEFAULT 0,
  summary_pass INTEGER NOT NULL DEFAULT 0,  -- one free background summary per paid reply
  streak       INTEGER NOT NULL DEFAULT 0,
  checkin_day  INTEGER NOT NULL DEFAULT 0,  -- user's local day
  checkin_at   INTEGER NOT NULL DEFAULT 0,
  ad_day       INTEGER NOT NULL DEFAULT 0,
  ad_count     INTEGER NOT NULL DEFAULT 0,
  imported     INTEGER NOT NULL DEFAULT 0,  -- balance from the old app version was brought over
  merges       INTEGER NOT NULL DEFAULT 0
);
CREATE INDEX users_last_seen ON users(last_seen);

CREATE TABLE ledger (
  id         INTEGER PRIMARY KEY AUTOINCREMENT,
  uid        TEXT NOT NULL,
  type       TEXT NOT NULL,
  amount     INTEGER NOT NULL,
  created_at INTEGER NOT NULL
);
CREATE INDEX ledger_uid ON ledger(uid, id);

-- Health counters only: no message content, no user ids.
CREATE TABLE metrics (
  hour              INTEGER NOT NULL,
  model             TEXT NOT NULL,
  code              TEXT NOT NULL,  -- 'ok' or an error reason
  count             INTEGER NOT NULL DEFAULT 0,
  latency_ms        INTEGER NOT NULL DEFAULT 0,
  prompt_tokens     INTEGER NOT NULL DEFAULT 0,
  completion_tokens INTEGER NOT NULL DEFAULT 0,
  PRIMARY KEY (hour, model, code)
) WITHOUT ROWID;

-- Things users chose to send: reported replies and feedback.
CREATE TABLE inbox (
  id         INTEGER PRIMARY KEY AUTOINCREMENT,
  kind       TEXT NOT NULL,         -- 'report' or 'feedback'
  uid        TEXT,
  created_at INTEGER NOT NULL,
  title      TEXT NOT NULL,         -- report reason or feedback title
  model      TEXT,
  body       TEXT NOT NULL,
  excerpt    TEXT,
  done       INTEGER NOT NULL DEFAULT 0
);
CREATE INDEX inbox_uid ON inbox(uid, kind, created_at);
