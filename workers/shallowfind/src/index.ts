export interface Env {
  SHALLOWFIND_KV: KVNamespace;
  AI?: { run: (model: string, input: Record<string, unknown>) => Promise<ReadableStream | { response?: string }> };
  DEEPSEEK_API_KEY?: string;
  TELEMETRY_PULL_SECRET?: string;
  FIVE_HOUR_LIMIT?: string;
  WEEK_LIMIT?: string;
}

interface TelemetryPendingReport {
  report_id: string;
  received_at: number;
  report: Record<string, unknown>;
}

interface TelemetryDeviceStub {
  install_id: string;
  account: string | null;
  first_seen: number;
  last_seen: number;
  device: Record<string, unknown>;
  version: string;
  pending_reports: TelemetryPendingReport[];
}

interface UserRecord {
  username: string;
  saltHex: string;
  hashHex: string;
  createdAt: number;
}

interface DeviceRecord {
  id: string;
  name: string;
  alias: string;
  systemName: string;
  platform: string;
  online: boolean;
  lastSeen: number;
  capabilities: string[];
  permissions?: { granted: string[]; missing: string[] };
  appVersion?: string;
  pushPlatform?: string;
  pushUpdatedAt?: number;
}

interface SessionRecord {
  u: string;
  d?: string;
  iat: number;
}

interface PushMessage {
  id: string;
  title: string;
  body: string;
  tag?: string;
  at: number;
  route?: string;
  extras?: Record<string, string>;
  deviceId?: string;
}

interface UsageEvent {
  at: number; // epoch seconds
  tokens: number;
}

interface StoredMessage {
  id: string;
  role: string;
  content: string;
  timestamp: number;
}

interface StoredChat {
  id: string;
  title: string;
  updatedAt: number;
  messages: StoredMessage[];
}

const FIVE_HOURS = 5 * 3600;
const SEVEN_DAYS = 7 * 24 * 3600;

const CORS = {
  "Access-Control-Allow-Origin": "*",
  "Access-Control-Allow-Methods": "GET, POST, DELETE, OPTIONS",
  "Access-Control-Allow-Headers": "Content-Type, Authorization"
};

function jsonResp(data: unknown, status = 200): Response {
  return Response.json(data, { status, headers: CORS });
}

function toHex(bytes: Uint8Array): string {
  return Array.from(bytes, (b) => b.toString(16).padStart(2, "0")).join("");
}

/** Workers AI vision model used whenever the phone attaches an image. */
const VISION_MODEL_ID = "@cf/meta/llama-3.2-11b-vision-instruct";

function fromHex(hex: string): Uint8Array {
  const out = new Uint8Array(hex.length / 2);
  for (let i = 0; i < out.length; i++) {
    out[i] = parseInt(hex.slice(i * 2, i * 2 + 2), 16);
  }
  return out;
}

async function hashPassword(password: string, saltHex: string): Promise<string> {
  const enc = new TextEncoder();
  const key = await crypto.subtle.importKey("raw", enc.encode(password), "PBKDF2", false, ["deriveBits"]);
  const bits = await crypto.subtle.deriveBits(
    { name: "PBKDF2", salt: fromHex(saltHex), iterations: 100_000, hash: "SHA-256" },
    key,
    256
  );
  return toHex(new Uint8Array(bits));
}

function getBearerToken(req: Request): string | null {
  const h = req.headers.get("Authorization") ?? "";
  return h.startsWith("Bearer ") ? h.slice(7).trim() : null;
}

async function readSession(req: Request, env: Env): Promise<SessionRecord | null> {
  const token = getBearerToken(req);
  if (!token) return null;
  const raw = await env.SHALLOWFIND_KV.get(`token:${token}`);
  if (!raw) return null;
  const trimmed = raw.trim();
  if (trimmed.startsWith("{")) {
    try {
      const parsed = JSON.parse(trimmed) as Partial<SessionRecord>;
      if (parsed && typeof parsed.u === "string" && parsed.u) {
        return { u: parsed.u, d: parsed.d, iat: parsed.iat ?? 0 };
      }
    } catch {
      // fall through to legacy handling
    }
  }
  return { u: trimmed, iat: 0 };
}

async function authenticate(req: Request, env: Env): Promise<string | null> {
  const session = await readSession(req, env);
  return session?.u ?? null;
}

const TOOL_GUIDE: Record<string, string> = {
  calendar: "<calendar>today|tomorrow|week</calendar> reads the user's calendar",
  calendar_add: "<calendar_add>YYYY-MM-DD HH:MM | duration_minutes | title</calendar_add> adds an event",
  location: "<location>current</location> gets where the phone is",
  contacts: "<contacts>name</contacts> looks a person up in the phone's contacts",
  sms: "<sms>recent</sms> reads recent messages",
  sms_send: "<sms_send>recipient | message</sms_send> fills the Messages composer and stops so the user can check it",
  sms_send_now: "<sms_send_now>recipient | message</sms_send_now> sends without the check, only when the user clearly said to send it",
  note_add: "<note_add>title | body</note_add> opens a Notes draft",
  translate: "<translate>text</translate> opens Translate with the text in place",
  email_send: "<email_send>to | subject | body</email_send> opens a mail draft",
  calls: "<calls>recent</calls> reads recent calls",
  dial: "<dial>number or contact name</dial> opens the dialer",
  call_answer: "<call_answer/> answers a ringing call",
  call_reject: "<call_reject/> rejects a ringing call",
  photos: "<photos>recent</photos> lists recent photos",
  app_open: "<app_open>settings|wifi|bluetooth|camera|clock|calculator|calendar|messages|maps|browser or an app name</app_open>",
  timer: "<timer>5m | optional label</timer> or <timer>300</timer>",
  alarm: "<alarm>07:30 | optional label</alarm>",
  clipboard_copy: "<clipboard_copy>exact text</clipboard_copy> copies to the phone clipboard",
  maps: "<maps>place or address</maps> opens a map",
  web_search: "<web_search>query or https://url</web_search> runs a web search",
  flashlight: "<flashlight>on|off|toggle|status|sos|strobe|stop</flashlight>",
  vibrate: "<vibrate>500ms|2s|sos|stop</vibrate>",
  notify: "<notify>Title | Body</notify> or <notify>every 5s for 30s | random</notify> or <notify>stop</notify>",
  device_cmd: "<device_cmd action=\"...\" value=\"...\"/> for hardware and system actions through AI Worker",
  open_appstore: "<open_appstore>full|lite|play</open_appstore>",
  open_files: "<open_files/>",
  health: "<health>steps</health> reads step data",
  camera: "<camera>back or front | what to capture</camera> takes a photo and shows it to you",
  screen: "<screen>what to look for</screen> captures the phone screen for you to inspect",
  worker: "AI Worker is installed: SMS, call log, photo browsing and system settings go through <device_cmd/>",
};

/** Builds the missing system prompt for worker-routed chats. The app sends tool tags, not prose. */
function buildPhonePrompt(
  tools: string[],
  capabilities: string[],
  textingMode: boolean,
  tempChat: boolean,
  permissions?: { granted?: string[]; missing?: string[] }
): string {
  const have = new Set(capabilities.length > 0 ? capabilities : tools);
  const lines: string[] = [
    "You are ShallowFind, the assistant that lives inside the user's Android phone.",
    "Reply in the language the user wrote in. Be direct, short when the question is small, and never pad with filler.",
    "You can act on the phone by writing one tag on its own line. The phone runs it and sends back <tool-output>...</tool-output>.",
    "Never write <tool-output> yourself, never invent its contents, and never claim a result before it arrives.",
    "If the user only asks what you can do, answer in prose and do not run any tool. Emit a tag only when they actually ask for a thing to be done.",
  ];
  if (textingMode) {
    lines.push(
      "TEXTING MODE: split replies into 2 to 4 short bubbles separated by <break>. If the user is clearly unfinished or you want to leave them on read, output only <no_reply/>."
    );
  }
  if (tempChat) {
    lines.push("This is a temp chat: nothing is saved and memory is off, but the tools below still work.");
  }
  const available: string[] = [];
  for (const tag of Object.keys(TOOL_GUIDE)) {
    if (tag === "worker") continue;
    if (have.has(tag)) available.push(`- ${TOOL_GUIDE[tag]}`);
  }
  if (have.has("worker")) available.push(`- ${TOOL_GUIDE.worker}`);
  lines.push("TOOLS AVAILABLE ON THIS PHONE RIGHT NOW:");
  lines.push(available.length > 0 ? available.join("\n") : "- none beyond plain conversation");
  const missingWorkerTools = ["sms", "calls", "photos"].filter((t) => !have.has(t));
  if (missingWorkerTools.length > 0) {
    lines.push(
      "AI Worker is not installed, so SMS, call log and photo browsing are genuinely unavailable. If asked, say that plainly and offer <open_appstore>full</open_appstore> so they can install AI Worker. Do not pretend to read those."
    );
  }
  const missing = permissions?.missing ?? [];
  if (missing.length > 0) {
    lines.push(`Permissions not yet granted: ${missing.join(", ")}. If a tool needs one, say which permission and that the phone will ask.`);
  }
  lines.push(
    "Calendar, alarms, timers, notes, maps, contacts, camera, flashlight, vibration and notifications all work here: never tell the user you have no calendar or no device access."
  );
  return lines.join("\n");
}

const TOKEN_TTL_SECONDS = 60 * 60 * 24 * 90;

async function issueSession(
  env: Env,
  username: string,
  deviceId: string | undefined,
  token: string
): Promise<void> {
  const session: SessionRecord = { u: username, d: deviceId, iat: Date.now() };
  await env.SHALLOWFIND_KV.put(`token:${token}`, JSON.stringify(session), {
    expirationTtl: TOKEN_TTL_SECONDS
  });
  if (deviceId) {
    await env.SHALLOWFIND_KV.put(`devtoken:${username}:${deviceId}`, token, {
      expirationTtl: TOKEN_TTL_SECONDS
    });
  }
}

async function revokeDeviceToken(env: Env, username: string, deviceId: string): Promise<boolean> {
  const key = `devtoken:${username}:${deviceId}`;
  const token = await env.SHALLOWFIND_KV.get(key);
  if (!token) return false;
  await env.SHALLOWFIND_KV.delete(`token:${token}`);
  await env.SHALLOWFIND_KV.delete(key);
  return true;
}

interface RecoveryRecord {
  saltHex: string;
  hashHex: string;
  createdAt: number;
}

const RECOVERY_ALPHABET = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789";

function newRecoveryCode(): string {
  const bytes = crypto.getRandomValues(new Uint8Array(10));
  let out = "";
  for (const b of bytes) out += RECOVERY_ALPHABET[b % RECOVERY_ALPHABET.length];
  return `${out.slice(0, 5)}-${out.slice(5)}`;
}

function normaliseRecoveryCode(value: string): string {
  return value.toUpperCase().replace(/[^A-Z0-9]/g, "");
}

async function storeRecoveryCode(env: Env, username: string, code: string): Promise<void> {
  const saltHex = toHex(crypto.getRandomValues(new Uint8Array(16)));
  const hashHex = await hashPassword(normaliseRecoveryCode(code), saltHex);
  const record: RecoveryRecord = { saltHex, hashHex, createdAt: Date.now() };
  await env.SHALLOWFIND_KV.put(`recovery:${username}`, JSON.stringify(record));
}

async function revokeAllTokens(env: Env, username: string): Promise<number> {
  const prefix = `devtoken:${username}:`;
  let cursor: string | undefined = undefined;
  let revoked = 0;
  do {
    const listed = await env.SHALLOWFIND_KV.list({ prefix, cursor });
    for (const key of listed.keys) {
      const token = await env.SHALLOWFIND_KV.get(key.name);
      if (token) {
        await env.SHALLOWFIND_KV.delete(`token:${token}`);
        revoked += 1;
      }
      await env.SHALLOWFIND_KV.delete(key.name);
    }
    cursor = listed.list_complete ? undefined : listed.cursor;
  } while (cursor);
  return revoked;
}

const MAILBOX_LIMIT = 50;

async function readMailbox(env: Env, username: string): Promise<PushMessage[]> {
  return ((await env.SHALLOWFIND_KV.get(`push:${username}`, "json")) as PushMessage[] | null) ?? [];
}

async function writeMailbox(env: Env, username: string, messages: PushMessage[]): Promise<void> {
  const trimmed = messages.slice(-MAILBOX_LIMIT);
  await env.SHALLOWFIND_KV.put(`push:${username}`, JSON.stringify(trimmed), {
    expirationTtl: 60 * 60 * 24 * 14
  });
}

async function getUsageSnapshot(env: Env, username: string) {
  const fiveHourLimit = parseInt(env.FIVE_HOUR_LIMIT ?? "256000", 10) || 256000;
  const weekLimit = parseInt(env.WEEK_LIMIT ?? "2000000", 10) || 2000000;
  const now = Math.floor(Date.now() / 1000);
  const raw = ((await env.SHALLOWFIND_KV.get(`usage:${username}`, "json")) as UsageEvent[] | null) ?? [];
  const rows = raw.filter((r) => r.at >= now - SEVEN_DAYS);
  const five = rows.filter((r) => r.at >= now - FIVE_HOURS);
  const fiveHourTokens = five.reduce((acc, r) => acc + r.tokens, 0);
  const weekTokens = rows.reduce((acc, r) => acc + r.tokens, 0);
  const oldestFive = five.length ? Math.min(...five.map((r) => r.at)) : 0;
  const oldestWeek = rows.length ? Math.min(...rows.map((r) => r.at)) : 0;
  return {
    fiveHourTokens,
    fiveHourLimit,
    weekTokens,
    weekLimit,
    fiveHourResetIn: oldestFive ? Math.max(0, oldestFive + FIVE_HOURS - now) : 0,
    weekResetIn: oldestWeek ? Math.max(0, oldestWeek + SEVEN_DAYS - now) : 0
  };
}

async function recordUsage(env: Env, username: string, tokens: number) {
  const now = Math.floor(Date.now() / 1000);
  const raw = ((await env.SHALLOWFIND_KV.get(`usage:${username}`, "json")) as UsageEvent[] | null) ?? [];
  const rows = raw.filter((r) => r.at >= now - SEVEN_DAYS);
  rows.push({ at: now, tokens: Math.max(1, tokens) });
  await env.SHALLOWFIND_KV.put(`usage:${username}`, JSON.stringify(rows));
}

export default {
  async fetch(request: Request, env: Env): Promise<Response> {
    const url = new URL(request.url);
    const path = url.pathname;

    if (request.method === "OPTIONS") {
      return new Response(null, { status: 204, headers: CORS });
    }

    if (path === "/ai/health" && request.method === "GET") {
      return jsonResp({ ok: true, runtime: "cloudflare-worker" });
    }

    if (path === "/ai/models" && request.method === "GET") {
      const models = env.DEEPSEEK_API_KEY
        ? ["deepseek-chat", "deepseek-reasoner", "@cf/meta/llama-3.3-70b-instruct-fp8-fast"]
        : ["@cf/meta/llama-3.3-70b-instruct-fp8-fast", "@cf/meta/llama-4-scout-17b-16e-instruct"];
      return jsonResp({ models });
    }

    if ((path === "/ai/auth/register" || path === "/ai/auth/login") && request.method === "POST") {
      const body = (await request.json().catch(() => ({}))) as {
        username?: string;
        password?: string;
        device_id?: string;
        device_name?: string;
      };
      const username = (body.username ?? "").trim().toLowerCase();
      const password = body.password ?? "";
      if (!username || password.length < 3) {
        return jsonResp({ ok: false, error: "Username and password (3+ chars) required" }, 400);
      }

      const existing = (await env.SHALLOWFIND_KV.get(`user:${username}`, "json")) as UserRecord | null;
      if (path === "/ai/auth/register") {
        if (existing) return jsonResp({ ok: false, error: "Username already exists" }, 409);
        const saltHex = toHex(crypto.getRandomValues(new Uint8Array(16)));
        const hashHex = await hashPassword(password, saltHex);
        const rec: UserRecord = { username, saltHex, hashHex, createdAt: Date.now() };
        await env.SHALLOWFIND_KV.put(`user:${username}`, JSON.stringify(rec));
      } else {
        if (!existing) return jsonResp({ ok: false, error: "Invalid username or password" }, 401);
        const candidate = await hashPassword(password, existing.saltHex);
        if (candidate !== existing.hashHex) {
          return jsonResp({ ok: false, error: "Invalid username or password" }, 401);
        }
      }

      const token = toHex(crypto.getRandomValues(new Uint8Array(24)));
      await issueSession(env, username, body.device_id, token);

      let recoveryCode: string | undefined;
      if (path === "/ai/auth/register") {
        recoveryCode = newRecoveryCode();
        await storeRecoveryCode(env, username, recoveryCode);
      }

      if (body.device_id) {
        const devices = ((await env.SHALLOWFIND_KV.get(`devices:${username}`, "json")) as DeviceRecord[] | null) ?? [];
        const now = Math.floor(Date.now() / 1000);
        const idx = devices.findIndex((d) => d.id === body.device_id);
        const existingDev = idx >= 0 ? devices[idx] : undefined;
        const dev: DeviceRecord = {
          ...existingDev,
          id: body.device_id,
          name: body.device_name ?? existingDev?.name ?? "Android Device",
          alias: existingDev?.alias ?? body.device_name ?? "Android Device",
          systemName: body.device_name ?? existingDev?.systemName ?? "Android Device",
          platform: existingDev?.platform ?? "android",
          online: true,
          lastSeen: now,
          capabilities: existingDev?.capabilities ?? []
        };
        if (idx >= 0) devices[idx] = dev;
        else devices.push(dev);
        await env.SHALLOWFIND_KV.put(`devices:${username}`, JSON.stringify(devices));
      }

      return jsonResp({ ok: true, token, username, recoveryCode });
    }

    if (path === "/ai/auth/recover" && request.method === "POST") {
      const body = (await request.json().catch(() => ({}))) as {
        username?: string;
        code?: string;
        new_password?: string;
        device_id?: string;
        device_name?: string;
      };
      const username = (body.username ?? "").trim().toLowerCase();
      const code = normaliseRecoveryCode(body.code ?? "");
      const newPassword = body.new_password ?? "";
      if (!username || code.length < 8 || newPassword.length < 3) {
        return jsonResp({ ok: false, error: "Username, recovery code and a new password (3+ chars) are required" }, 400);
      }
      const user = (await env.SHALLOWFIND_KV.get(`user:${username}`, "json")) as UserRecord | null;
      const recovery = (await env.SHALLOWFIND_KV.get(`recovery:${username}`, "json")) as RecoveryRecord | null;
      if (!user || !recovery) {
        return jsonResp({ ok: false, error: "Invalid username or recovery code" }, 401);
      }
      const candidate = await hashPassword(code, recovery.saltHex);
      if (candidate !== recovery.hashHex) {
        return jsonResp({ ok: false, error: "Invalid username or recovery code" }, 401);
      }
      const saltHex = toHex(crypto.getRandomValues(new Uint8Array(16)));
      const hashHex = await hashPassword(newPassword, saltHex);
      await env.SHALLOWFIND_KV.put(
        `user:${username}`,
        JSON.stringify({ username: user.username, saltHex, hashHex, createdAt: user.createdAt })
      );
      const revoked = await revokeAllTokens(env, username);
      const rotated = newRecoveryCode();
      await storeRecoveryCode(env, username, rotated);
      const token = toHex(crypto.getRandomValues(new Uint8Array(24)));
      await issueSession(env, username, body.device_id, token);
      if (body.device_id) {
        const devices = ((await env.SHALLOWFIND_KV.get(`devices:${username}`, "json")) as DeviceRecord[] | null) ?? [];
        const now = Math.floor(Date.now() / 1000);
        const idx = devices.findIndex((d) => d.id === body.device_id);
        const prev = idx >= 0 ? devices[idx] : undefined;
        const dev: DeviceRecord = {
          ...prev,
          id: body.device_id,
          name: body.device_name ?? prev?.name ?? "Android Device",
          alias: prev?.alias ?? body.device_name ?? "Android Device",
          systemName: body.device_name ?? prev?.systemName ?? "Android Device",
          platform: prev?.platform ?? "android",
          online: true,
          lastSeen: now,
          capabilities: prev?.capabilities ?? []
        };
        if (idx >= 0) devices[idx] = dev;
        else devices.push(dev);
        await env.SHALLOWFIND_KV.put(`devices:${username}`, JSON.stringify(devices));
      }
      return jsonResp({ ok: true, token, username, recoveryCode: rotated, revoked });
    }

    if (path === "/ai/auth/recovery/regenerate" && request.method === "POST") {
      const session = await readSession(request, env);
      if (!session) return jsonResp({ error: "Unauthorized" }, 401);
      const body = (await request.json().catch(() => ({}))) as { password?: string };
      const user = (await env.SHALLOWFIND_KV.get(`user:${session.u}`, "json")) as UserRecord | null;
      if (!user) return jsonResp({ ok: false, error: "Account not found" }, 404);
      const candidate = await hashPassword(body.password ?? "", user.saltHex);
      if (candidate !== user.hashHex) {
        return jsonResp({ ok: false, error: "Wrong password" }, 401);
      }
      const code = newRecoveryCode();
      await storeRecoveryCode(env, session.u, code);
      return jsonResp({ ok: true, recoveryCode: code });
    }

    if (path === "/ai/auth/logout" && request.method === "POST") {
      const session = await readSession(request, env);
      const token = getBearerToken(request);
      if (token) await env.SHALLOWFIND_KV.delete(`token:${token}`);
      if (session?.d) await env.SHALLOWFIND_KV.delete(`devtoken:${session.u}:${session.d}`);
      return jsonResp({ ok: true });
    }

    if (path === "/ai/auth/signout_all" && request.method === "POST") {
      const session = await readSession(request, env);
      if (!session) return jsonResp({ error: "Unauthorized" }, 401);
      const revoked = await revokeAllTokens(env, session.u);
      const currentToken = getBearerToken(request);
      if (currentToken) await env.SHALLOWFIND_KV.delete(`token:${currentToken}`);
      await env.SHALLOWFIND_KV.delete(`devices:${session.u}`);
      return jsonResp({ ok: true, revoked });
    }

    if (path === "/ai/telemetry" && request.method === "POST") {
      const report = (await request.json().catch(() => null)) as Record<string, unknown> | null;
      const installId = String(report?.install_id ?? request.headers.get("x-stuff-install") ?? "").trim();
      if (!report || !/^[0-9a-fA-F-]{8,64}$/.test(installId)) {
        return jsonResp({ ok: false, error: "Invalid telemetry payload or install_id" }, 400);
      }
      const authedUser = await authenticate(request, env);
      const kvKey = `telemetry:dev:${installId}`;
      const now = Math.floor(Date.now() / 1000);
      const existing = (await env.SHALLOWFIND_KV.get(kvKey, "json")) as TelemetryDeviceStub | null;
      const pending = existing?.pending_reports ? [...existing.pending_reports] : [];
      pending.push({
        report_id: crypto.randomUUID(),
        received_at: now,
        report
      });
      const stub: TelemetryDeviceStub = {
        install_id: installId,
        account: authedUser ?? existing?.account ?? null,
        first_seen: existing?.first_seen ?? now,
        last_seen: now,
        device: (report.device as Record<string, unknown>) ?? existing?.device ?? {},
        version: String(report.version ?? existing?.version ?? ""),
        pending_reports: pending.slice(-60)
      };
      await env.SHALLOWFIND_KV.put(kvKey, JSON.stringify(stub));
      return jsonResp({ ok: true, pending: stub.pending_reports.length });
    }

    if (path === "/ai/telemetry/export" && request.method === "GET") {
      const secret = request.headers.get("X-Telemetry-Key") ?? "";
      if (!env.TELEMETRY_PULL_SECRET || secret !== env.TELEMETRY_PULL_SECRET) {
        return jsonResp({ error: "Unauthorized" }, 401);
      }
      const devices: TelemetryDeviceStub[] = [];
      let cursor: string | undefined = undefined;
      do {
        const listed = await env.SHALLOWFIND_KV.list({ prefix: "telemetry:dev:", cursor });
        for (const k of listed.keys) {
          const stub = (await env.SHALLOWFIND_KV.get(k.name, "json")) as TelemetryDeviceStub | null;
          if (stub && stub.pending_reports && stub.pending_reports.length > 0) {
            devices.push(stub);
          }
        }
        cursor = listed.list_complete ? undefined : listed.cursor;
      } while (cursor);
      return jsonResp({ ok: true, devices });
    }

    if (path === "/ai/telemetry/ack" && request.method === "POST") {
      const secret = request.headers.get("X-Telemetry-Key") ?? "";
      if (!env.TELEMETRY_PULL_SECRET || secret !== env.TELEMETRY_PULL_SECRET) {
        return jsonResp({ error: "Unauthorized" }, 401);
      }
      const body = (await request.json().catch(() => ({}))) as { acked?: Record<string, string[]> };
      const acked = body.acked ?? {};
      let cleared = 0;
      for (const [installId, reportIds] of Object.entries(acked)) {
        const kvKey = `telemetry:dev:${installId}`;
        const stub = (await env.SHALLOWFIND_KV.get(kvKey, "json")) as TelemetryDeviceStub | null;
        if (!stub) continue;
        const idSet = new Set(reportIds);
        const before = stub.pending_reports.length;
        stub.pending_reports = stub.pending_reports.filter((r) => !idSet.has(r.report_id));
        cleared += before - stub.pending_reports.length;
        // Preserve the device stub with pending_reports: [] so future uploads append cleanly
        await env.SHALLOWFIND_KV.put(kvKey, JSON.stringify(stub));
      }
      return jsonResp({ ok: true, cleared });
    }

    const username = await authenticate(request, env);
    if (!username) {
      return jsonResp({ error: "Unauthorized" }, 401);
    }

    if (path === "/ai/telemetry/account" && request.method === "GET") {
      const mine: Array<{ install_id: string; last_seen: number; pending_count: number; version: string }> = [];
      let cursor: string | undefined = undefined;
      do {
        const listed = await env.SHALLOWFIND_KV.list({ prefix: "telemetry:dev:", cursor });
        for (const k of listed.keys) {
          const stub = (await env.SHALLOWFIND_KV.get(k.name, "json")) as TelemetryDeviceStub | null;
          if (stub && stub.account === username) {
            mine.push({
              install_id: stub.install_id,
              last_seen: stub.last_seen,
              pending_count: stub.pending_reports?.length ?? 0,
              version: stub.version
            });
          }
        }
        cursor = listed.list_complete ? undefined : listed.cursor;
      } while (cursor);
      return jsonResp({ ok: true, devices: mine });
    }

    if (path === "/ai/usage" && request.method === "GET") {
      return jsonResp(await getUsageSnapshot(env, username));
    }

    if (path === "/account/profile" && request.method === "GET") {
      const record = (await env.SHALLOWFIND_KV.get(`profile:${username}`, "json")) as
        | { data: unknown; updatedAt: number; device?: string | null }
        | null;
      return jsonResp({ ok: true, profile: record?.data ?? null, updatedAt: record?.updatedAt ?? 0 });
    }

    if (path === "/account/profile" && request.method === "PUT") {
      const body = (await request.json().catch(() => ({}))) as { data?: unknown; device?: string };
      if (!body.data || typeof body.data !== "object" || Array.isArray(body.data)) {
        return jsonResp({ ok: false, error: "Missing profile data" }, 400);
      }
      const raw = JSON.stringify(body.data);
      if (raw.length > 4096) return jsonResp({ ok: false, error: "Profile too large" }, 413);
      const updatedAt = Date.now();
      const senderDeviceId = (body.device ?? session.d ?? "").trim();
      await env.SHALLOWFIND_KV.put(
        `profile:${username}`,
        JSON.stringify({ data: body.data, updatedAt, device: senderDeviceId || null })
      );
      const devices = ((await env.SHALLOWFIND_KV.get(`devices:${username}`, "json")) as DeviceRecord[] | null) ?? [];
      const targets = devices.filter((d) => d.id && d.id !== senderDeviceId);
      if (targets.length > 0) {
        const targetIds = new Set(targets.map((t) => t.id));
        const mailbox = (await readMailbox(env, username)).filter(
          (m) => !(m.tag === "profile_sync" && m.deviceId && targetIds.has(m.deviceId))
        );
        for (const target of targets) {
          mailbox.push({
            id: `sync_${updatedAt}_${target.id.slice(0, 8)}`,
            title: "",
            body: "",
            tag: "profile_sync",
            at: Math.floor(updatedAt / 1000),
            route: "profile_sync",
            deviceId: target.id,
            extras: {
              type: "profile_sync",
              sourceDevice: senderDeviceId,
              updatedAt: String(updatedAt)
            }
          });
        }
        await writeMailbox(env, username, mailbox);
      }
      return jsonResp({ ok: true, updatedAt, notifiedDevices: targets.length });
    }

    if (path === "/ai/devices" && request.method === "GET") {
      const now = Math.floor(Date.now() / 1000);
      const devices = ((await env.SHALLOWFIND_KV.get(`devices:${username}`, "json")) as DeviceRecord[] | null) ?? [];
      const liveTokens = new Set<string>();
      const listed = await env.SHALLOWFIND_KV.list({ prefix: `devtoken:${username}:` });
      for (const key of listed.keys) {
        liveTokens.add(key.name.slice(`devtoken:${username}:`.length));
      }
      return jsonResp({
        devices: devices.map((d) => ({
          ...d,
          hasToken: liveTokens.has(d.id),
          online: now - d.lastSeen < 120
        }))
      });
    }

    if (path === "/ai/devices/register" && request.method === "POST") {
      const body = (await request.json().catch(() => ({}))) as Partial<DeviceRecord> & { device_id?: string; deviceId?: string };
      const id = body.id ?? body.device_id ?? body.deviceId;
      if (!id) return jsonResp({ ok: false, error: "Missing deviceId" }, 400);
      const stored = ((await env.SHALLOWFIND_KV.get(`devices:${username}`, "json")) as DeviceRecord[] | null) ?? [];
      const now = Math.floor(Date.now() / 1000);
      const live = new Set<string>();
      const tokens = await env.SHALLOWFIND_KV.list({ prefix: `devtoken:${username}:` });
      for (const k of tokens.keys) live.add(k.name.slice(`devtoken:${username}:`.length));
      const incomingName = body.systemName ?? body.name ?? "";
      // Reinstalls used to leave orphan rows: no live token, same handset name. Drop those, plus
      // anything tokenless that has been silent for a month.
      const devices = stored.filter((d) => {
        if (d.id === id) return true;
        if (live.has(d.id)) return true;
        if (now - (d.lastSeen ?? 0) > 30 * 86400) return false;
        if (incomingName && d.systemName === incomingName && d.platform === (body.platform ?? "android")) return false;
        return true;
      });
      const idx = devices.findIndex((d) => d.id === id);
      const prev = idx >= 0 ? devices[idx] : undefined;
      const dev: DeviceRecord = {
        ...prev,
        id,
        name: body.name ?? body.systemName ?? prev?.name ?? "Android Device",
        alias: body.alias ?? prev?.alias ?? body.systemName ?? "Android Device",
        systemName: body.systemName ?? prev?.systemName ?? "Android Device",
        platform: body.platform ?? prev?.platform ?? "android",
        online: true,
        lastSeen: Math.floor(Date.now() / 1000),
        capabilities: body.capabilities ?? prev?.capabilities ?? [],
        permissions: body.permissions ?? prev?.permissions,
        appVersion: body.appVersion ?? prev?.appVersion
      };
      if (idx >= 0) devices[idx] = dev;
      else devices.push(dev);
      await env.SHALLOWFIND_KV.put(`devices:${username}`, JSON.stringify(devices));
      return jsonResp({ ok: true, device: dev });
    }

    if (path === "/ai/devices/rename" && request.method === "POST") {
      const body = (await request.json().catch(() => ({}))) as { device_id?: string; alias?: string };
      const devices = ((await env.SHALLOWFIND_KV.get(`devices:${username}`, "json")) as DeviceRecord[] | null) ?? [];
      const dev = devices.find((d) => d.id === body.device_id);
      if (!dev) return jsonResp({ ok: false }, 404);
      dev.alias = (body.alias ?? "").trim() || dev.systemName;
      await env.SHALLOWFIND_KV.put(`devices:${username}`, JSON.stringify(devices));
      return jsonResp({ ok: true, device: dev });
    }

    if (path === "/ai/devices/signout" && request.method === "POST") {
      const body = (await request.json().catch(() => ({}))) as { device_id?: string; deviceId?: string };
      const targetId = body.device_id ?? body.deviceId;
      const devices = ((await env.SHALLOWFIND_KV.get(`devices:${username}`, "json")) as DeviceRecord[] | null) ?? [];
      const filtered = devices.filter((d) => d.id !== targetId);
      await env.SHALLOWFIND_KV.put(`devices:${username}`, JSON.stringify(filtered));
      const revoked = targetId ? await revokeDeviceToken(env, username, targetId) : false;
      return jsonResp({ ok: true, revoked });
    }

    if (path === "/ai/devices/poll" && request.method === "GET") {
      const deviceId = url.searchParams.get("deviceId") ?? "";
      const key = `cmdq:${username}:${deviceId}`;
      const commands = ((await env.SHALLOWFIND_KV.get(key, "json")) as unknown[] | null) ?? [];
      if (commands.length > 0) await env.SHALLOWFIND_KV.delete(key);
      return jsonResp({ ok: true, commands });
    }

    if (path === "/ai/devices/command_result" && request.method === "POST") {
      return jsonResp({ ok: true });
    }

    if (path === "/push/register" && request.method === "POST") {
      const session = await readSession(request, env);
      if (!session) return jsonResp({ error: "Unauthorized" }, 401);
      const body = (await request.json().catch(() => ({}))) as {
        deviceId?: string;
        device_id?: string;
        platform?: string;
      };
      const deviceId = (body.deviceId ?? body.device_id ?? session.d ?? "").trim();
      if (!deviceId) return jsonResp({ ok: false, error: "Missing deviceId" }, 400);
      const devices = ((await env.SHALLOWFIND_KV.get(`devices:${session.u}`, "json")) as DeviceRecord[] | null) ?? [];
      const idx = devices.findIndex((d) => d.id === deviceId);
      const now = Math.floor(Date.now() / 1000);
      if (idx >= 0) {
        devices[idx] = {
          ...devices[idx],
          pushPlatform: body.platform ?? devices[idx].platform ?? "android",
          pushUpdatedAt: now,
          online: true,
          lastSeen: now
        };
      } else {
        devices.push({
          id: deviceId,
          name: "Android Device",
          alias: "Android Device",
          systemName: "Android Device",
          platform: body.platform ?? "android",
          online: true,
          lastSeen: now,
          capabilities: [],
          pushPlatform: body.platform ?? "android",
          pushUpdatedAt: now
        });
      }
      await env.SHALLOWFIND_KV.put(`devices:${session.u}`, JSON.stringify(devices));
      return jsonResp({ ok: true });
    }

    if (path === "/push/inbox" && request.method === "GET") {
      const session = await readSession(request, env);
      if (!session) return jsonResp({ error: "Unauthorized" }, 401);
      const deviceId = (url.searchParams.get("deviceId") ?? session.d ?? "").trim();
      const mailbox = await readMailbox(env, session.u);
      const mine = mailbox.filter((m) => !m.deviceId || (deviceId && m.deviceId === deviceId));
      return jsonResp({ messages: mine });
    }

    if (path === "/push/ack" && request.method === "POST") {
      const session = await readSession(request, env);
      if (!session) return jsonResp({ error: "Unauthorized" }, 401);
      const body = (await request.json().catch(() => ({}))) as { ids?: string[] };
      const ids = new Set((body.ids ?? []).filter((v) => typeof v === "string"));
      const mailbox = await readMailbox(env, session.u);
      const remaining = mailbox.filter((m) => !ids.has(m.id));
      await writeMailbox(env, session.u, remaining);
      return jsonResp({ ok: true, remaining: remaining.length });
    }

    if (path === "/push/send" && request.method === "POST") {
      const session = await readSession(request, env);
      if (!session) return jsonResp({ error: "Unauthorized" }, 401);
      const body = (await request.json().catch(() => ({}))) as {
        title?: string;
        body?: string;
        tag?: string;
        route?: string;
        extras?: Record<string, string>;
        deviceId?: string;
        device_id?: string;
      };
      const title = (body.title ?? "").trim().slice(0, 80);
      const text = (body.body ?? "").trim().slice(0, 240);
      if (!title || !text) return jsonResp({ ok: false, error: "title and body required" }, 400);
      const route = (body.route ?? "").trim();
      if (route && !/^[a-z0-9_-]{1,32}$/.test(route)) {
        return jsonResp({ ok: false, error: "invalid route id" }, 400);
      }
      const extras: Record<string, string> = {};
      for (const [k, v] of Object.entries(body.extras ?? {}).slice(0, 8)) {
        if (typeof v === "string" && /^[a-zA-Z0-9_]{1,24}$/.test(k)) {
          extras[k] = v.slice(0, 64);
        }
      }
      const msg: PushMessage = {
        id: crypto.randomUUID(),
        title,
        body: text,
        tag: (body.tag ?? "stuff").trim().slice(0, 32) || "stuff",
        at: Math.floor(Date.now() / 1000),
        route: route || undefined,
        extras: Object.keys(extras).length ? extras : undefined,
        deviceId: (body.deviceId ?? body.device_id ?? "").trim() || undefined
      };
      const mailbox = await readMailbox(env, session.u);
      mailbox.push(msg);
      await writeMailbox(env, session.u, mailbox);
      return jsonResp({ ok: true, id: msg.id, queued: mailbox.length });
    }

    if (path === "/ai/chats" && request.method === "GET") {
      const list = ((await env.SHALLOWFIND_KV.get(`chats:${username}`, "json")) as Array<{ id: string; title: string; updatedAt: number }> | null) ?? [];
      return jsonResp({ chats: list });
    }

    if (path === "/ai/chats" && request.method === "POST") {
      const body = (await request.json().catch(() => ({}))) as { title?: string };
      const id = crypto.randomUUID();
      const now = Math.floor(Date.now() / 1000);
      const chat: StoredChat = { id, title: (body.title ?? "New Chat").trim() || "New Chat", updatedAt: now, messages: [] };
      const list = ((await env.SHALLOWFIND_KV.get(`chats:${username}`, "json")) as Array<{ id: string; title: string; updatedAt: number }> | null) ?? [];
      list.unshift({ id, title: chat.title, updatedAt: now });
      await env.SHALLOWFIND_KV.put(`chat:${username}:${id}`, JSON.stringify(chat));
      await env.SHALLOWFIND_KV.put(`chats:${username}`, JSON.stringify(list.slice(0, 100)));
      return jsonResp({ chat: { id, title: chat.title, updatedAt: now } });
    }

    const chatMatch = path.match(/^\/ai\/chats\/([^/]+)$/);
    if (chatMatch) {
      const chatId = decodeURIComponent(chatMatch[1]);
      if (request.method === "GET") {
        const chat = (await env.SHALLOWFIND_KV.get(`chat:${username}:${chatId}`, "json")) as StoredChat | null;
        if (!chat) return jsonResp({ error: "Not found" }, 404);
        return jsonResp({ chat });
      }
      if (request.method === "DELETE") {
        await env.SHALLOWFIND_KV.delete(`chat:${username}:${chatId}`);
        const list = ((await env.SHALLOWFIND_KV.get(`chats:${username}`, "json")) as Array<{ id: string; title: string; updatedAt: number }> | null) ?? [];
        await env.SHALLOWFIND_KV.put(`chats:${username}`, JSON.stringify(list.filter((c) => c.id !== chatId)));
        return jsonResp({ ok: true });
      }
    }

    if (path === "/ai/chat" && request.method === "POST") {
      const snap = await getUsageSnapshot(env, username);
      if (snap.fiveHourLimit > 0 && snap.fiveHourTokens >= snap.fiveHourLimit) {
        return jsonResp({ error: `5-hour limit reached (${snap.fiveHourLimit.toLocaleString()} tokens)` }, 429);
      }
      if (snap.weekLimit > 0 && snap.weekTokens >= snap.weekLimit) {
        return jsonResp({ error: `Weekly limit reached (${snap.weekLimit.toLocaleString()} tokens)` }, 429);
      }

      const body = (await request.json().catch(() => ({}))) as {
        prompt?: string;
        messages?: Array<{ role: string; content: string; image_base64?: string; image_media_type?: string }>;
        chat_id?: string;
        system_prompt?: string;
        model?: string;
        api_key?: string;
        temp_chat?: boolean;
        temperature?: number;
        max_tokens?: number;
        tools?: string[];
        capabilities?: string[];
        texting_mode?: boolean;
        permissions?: { granted?: string[]; missing?: string[] };
        image_base64?: string;
        image_media_type?: string;
        image_label?: string;
      };

      // The phone puts the attached image at the top level, and also mirrors it onto the
      // last user message. Take whichever is present so older clients keep working.
      let imageB64 = (body.image_base64 ?? "").trim();
      if (!imageB64 && Array.isArray(body.messages)) {
        for (const m of body.messages) {
          const b = (m.image_base64 ?? "").trim();
          if (b) imageB64 = b;
        }
      }

      const chatId = body.chat_id ?? "__temp__";
      const msgs: Array<{ role: string; content: string }> = [];
      if (body.system_prompt) {
        msgs.push({ role: "system", content: body.system_prompt });
      } else if (imageB64) {
        // The vision model is small and loves copying tags out of a tool list, which the phone
        // then strips, leaving an empty bubble. Keep its prompt plain.
        msgs.push({
          role: "system",
          content:
            "You are ShallowFind, the assistant inside the user's Android phone. " +
            "The user attached an image or a screenshot. Answer about what you can actually see, " +
            "in plain conversational text. Do not emit angle-bracket tags or tool calls. " +
            "If the image is unclear, say what is unclear instead of guessing."
        });
      } else {
        msgs.push({
          role: "system",
          content: buildPhonePrompt(
            body.tools ?? [],
            body.capabilities ?? [],
            body.texting_mode === true,
            body.temp_chat === true,
            body.permissions
          )
        });
      }
      if (Array.isArray(body.messages) && body.messages.length > 0) {
        for (const m of body.messages) msgs.push({ role: m.role, content: m.content });
      } else if (body.prompt) {
        msgs.push({ role: "user", content: body.prompt });
      }

      const deepseekKey = (body.api_key ?? "").trim() || (env.DEEPSEEK_API_KEY ?? "").trim();
      const requestedModel = body.model ?? (deepseekKey ? "deepseek-chat" : "@cf/meta/llama-3.3-70b-instruct-fp8-fast");
      const useVision = imageB64.length > 0 && Boolean(env.AI);
      const useDeepSeek = Boolean(deepseekKey) && !requestedModel.startsWith("@cf/") && !useVision;
      // Any non-standard DeepSeek name (the app's old "deepseek-flash" vision label) would be
      // rejected upstream, so fall back to a model the API actually serves.
      const deepseekModel = requestedModel === "deepseek-reasoner" ? "deepseek-reasoner" : "deepseek-chat";

      const { readable, writable } = new TransformStream();
      const writer = writable.getWriter();
      const enc = new TextEncoder();
      const sendFrame = (obj: unknown) => writer.write(enc.encode(`data: ${JSON.stringify(obj)}\n\n`));

      (async () => {
        let fullReply = "";
        try {
          await sendFrame({ started: true });
          if (useVision && env.AI) {
            const mimeRaw = (body.image_media_type ?? "").trim().toLowerCase();
            const mime = mimeRaw.startsWith("image/") ? mimeRaw : "image/jpeg";
            const cleanB64 = imageB64.replace(/^data:[^,]*,/, "");
            const dataUri = `data:${mime};base64,${cleanB64}`;
            // The binding silently drops the pixels when the image is passed as a separate
            // `image: [bytes]` argument on this model (it then answers "I don't see an image"),
            // so attach it to the last user turn as an OpenAI-style image_url part instead.
            const visionMessages: Array<Record<string, unknown>> = msgs.slice(-8).map((m) => ({
              role: m.role,
              content: m.content
            }));
            for (let i = visionMessages.length - 1; i >= 0; i--) {
              if (visionMessages[i].role !== "user") continue;
              visionMessages[i] = {
                role: "user",
                content: [
                  { type: "text", text: String(visionMessages[i].content ?? "") },
                  { type: "image_url", image_url: { url: dataUri } }
                ]
              };
              break;
            }
            const out = await env.AI.run(VISION_MODEL_ID, {
              messages: visionMessages,
              max_tokens: body.max_tokens ?? 1024
            });
            const text = typeof out === "object" && out && "response" in out
              ? String((out as { response?: unknown }).response ?? "")
              : "";
            fullReply = text;
            if (text) await sendFrame({ delta: text });
          } else if (useDeepSeek) {
            const upstream = await fetch("https://api.deepseek.com/v1/chat/completions", {
              method: "POST",
              headers: {
                Authorization: `Bearer ${deepseekKey}`,
                "Content-Type": "application/json"
              },
              body: JSON.stringify({
                model: deepseekModel,
                messages: msgs,
                stream: true,
                temperature: body.temperature ?? 0.7,
                max_tokens: body.max_tokens ?? 2048
              })
            });
            if (!upstream.ok || !upstream.body) {
              await sendFrame({ error: `DeepSeek error (HTTP ${upstream.status})` });
            } else {
              const reader = upstream.body.getReader();
              const dec = new TextDecoder();
              let buf = "";
              while (true) {
                const { done, value } = await reader.read();
                if (done) break;
                buf += dec.decode(value, { stream: true });
                const lines = buf.split("\n");
                buf = lines.pop() ?? "";
                for (const line of lines) {
                  if (!line.startsWith("data:")) continue;
                  const payload = line.slice(5).trim();
                  if (payload === "[DONE]") continue;
                  try {
                    const parsed = JSON.parse(payload);
                    const delta = parsed?.choices?.[0]?.delta;
                    if (delta?.reasoning_content) await sendFrame({ reasoning: delta.reasoning_content });
                    if (delta?.content) {
                      fullReply += delta.content;
                      await sendFrame({ delta: delta.content });
                    }
                  } catch {
                    // ignore partial JSON
                  }
                }
              }
            }
          } else if (env.AI) {
            const aiModel = requestedModel.startsWith("@cf/") ? requestedModel : "@cf/meta/llama-3.3-70b-instruct-fp8-fast";
            const out = await env.AI.run(aiModel, { messages: msgs, stream: false });
            const text = typeof out === "object" && out && "response" in out ? String(out.response ?? "") : "";
            fullReply = text;
            if (text) await sendFrame({ delta: text });
          } else {
            await sendFrame({ error: "No AI backend configured on Cloudflare Worker." });
          }

          if (!body.temp_chat && chatId !== "__temp__" && fullReply) {
            const existing = ((await env.SHALLOWFIND_KV.get(`chat:${username}:${chatId}`, "json")) as StoredChat | null) ?? {
              id: chatId,
              title: (body.prompt ?? "Chat").slice(0, 40),
              updatedAt: Math.floor(Date.now() / 1000),
              messages: []
            };
            const now = Math.floor(Date.now() / 1000);
            // Some turns arrive as a message list with no prompt string, so fall back to the
            // last thing the user actually said. Otherwise the transcript loses the question.
            const lastUserText = body.prompt?.trim() ||
              [...msgs].reverse().find((m) => m.role === "user")?.content?.trim() ||
              "";
            if (lastUserText) {
              existing.messages.push({ id: crypto.randomUUID(), role: "user", content: lastUserText, timestamp: now });
            }
            existing.messages.push({ id: crypto.randomUUID(), role: "assistant", content: fullReply, timestamp: now });
            existing.updatedAt = now;
            await env.SHALLOWFIND_KV.put(`chat:${username}:${chatId}`, JSON.stringify(existing));
            // Keep the account's chat list in step with the transcript: real titles and counts,
            // otherwise every device shows "New Chat" with no idea what is inside.
            const list = ((await env.SHALLOWFIND_KV.get(`chats:${username}`, "json")) as
              Array<{ id: string; title: string; updatedAt: number; messageCount?: number }> | null) ?? [];
            const staleTitle = !existing.title || existing.title === "New Chat" || existing.title === "Chat";
            const firstUser = existing.messages.find((m) => m.role === "user")?.content ?? "";
            const title = staleTitle && firstUser
              ? firstUser.replace(/\s+/g, " ").trim().slice(0, 48) || existing.title
              : existing.title;
            if (title !== existing.title) {
              existing.title = title;
              await env.SHALLOWFIND_KV.put(`chat:${username}:${chatId}`, JSON.stringify(existing));
            }
            const entry = { id: chatId, title, updatedAt: now, messageCount: existing.messages.length };
            const idx = list.findIndex((c) => c.id === chatId);
            if (idx >= 0) list[idx] = entry; else list.unshift(entry);
            list.sort((a, b) => b.updatedAt - a.updatedAt);
            await env.SHALLOWFIND_KV.put(`chats:${username}`, JSON.stringify(list.slice(0, 100)));
          }

          const approxTokens = Math.ceil((JSON.stringify(msgs).length + fullReply.length) / 4);
          await recordUsage(env, username, approxTokens);

          await sendFrame({ done: true, chat_id: chatId });
          await writer.write(enc.encode("data: [DONE]\n\n"));
        } catch (err) {
          await sendFrame({ error: err instanceof Error ? err.message : "Worker stream error" }).catch(() => {});
        } finally {
          await writer.close().catch(() => {});
        }
      })();

      return new Response(readable, {
        headers: {
          ...CORS,
          "Content-Type": "text/event-stream; charset=utf-8",
          "Cache-Control": "no-cache"
        }
      });
    }

    return jsonResp({ error: "Not found" }, 404);
  }
};
