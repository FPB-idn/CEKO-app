// Cloudflare Pages Function: /api/turso
// Keeps TURSO_AUTH_TOKEN strictly on the server (Cloudflare Environment Variables)
// and enforces Admin-only PBKDF2 authentication + HMAC-SHA256 Bearer session verification.

const DEFAULT_TURSO_URL = "https://ceko-cekto-fpb-1.aws-ap-southeast-1.turso.io/v2/pipeline";
const SESSION_TTL_MS = 12 * 60 * 60 * 1000;

function jsonResponse(payload, status = 200) {
  return new Response(JSON.stringify(payload), {
    status,
    headers: {
      "Content-Type": "application/json; charset=utf-8",
      "Cache-Control": "no-store"
    }
  });
}

function normalizePipelineUrl(rawUrl) {
  const clean = String(rawUrl || "").trim().replace(/\/+$/, "");
  if (!clean) return DEFAULT_TURSO_URL;
  let httpsUrl;
  if (/^libsql:\/\//i.test(clean)) {
    httpsUrl = "https://" + clean.slice("libsql://".length);
  } else if (/^https:\/\//i.test(clean)) {
    httpsUrl = clean;
  } else {
    throw new Error("TURSO_DATABASE_URL wajib menggunakan https:// atau libsql://.");
  }
  return /\/v2\/pipeline$/i.test(httpsUrl) ? httpsUrl : `${httpsUrl}/v2/pipeline`;
}

function base64UrlEncode(bytes) {
  let binary = "";
  for (let i = 0; i < bytes.length; i++) {
    binary += String.fromCharCode(bytes[i]);
  }
  return btoa(binary).replace(/\+/g, "-").replace(/\//g, "_").replace(/=+$/, "");
}

function base64UrlDecode(str) {
  const padded = String(str || "").replace(/-/g, "+").replace(/_/g, "/") + "===".slice((String(str || "").length + 3) % 4);
  const binary = atob(padded);
  const out = new Uint8Array(binary.length);
  for (let i = 0; i < binary.length; i++) {
    out[i] = binary.charCodeAt(i);
  }
  return out;
}

function base64ToBytes(b64) {
  const binary = atob(String(b64 || "").trim());
  const out = new Uint8Array(binary.length);
  for (let i = 0; i < binary.length; i++) {
    out[i] = binary.charCodeAt(i);
  }
  return out;
}

function constantTimeEquals(a, b) {
  if (!(a instanceof Uint8Array) || !(b instanceof Uint8Array) || a.length !== b.length) {
    return false;
  }
  let diff = 0;
  for (let i = 0; i < a.length; i++) {
    diff |= a[i] ^ b[i];
  }
  return diff === 0;
}

async function verifyPbkdf2Password(password, storedHash) {
  if (!password || !storedHash) return false;
  const parts = String(storedHash).trim().split("$");
  if (parts.length !== 5 || parts[0] !== "v1") return false;
  const iterations = Number.parseInt(parts[2], 10);
  if (!Number.isFinite(iterations) || iterations < 1 || iterations > 1_000_000) return false;

  let salt;
  let expected;
  try {
    salt = base64ToBytes(parts[3]);
    expected = base64ToBytes(parts[4]);
  } catch {
    return false;
  }
  if (expected.length === 0) return false;

  const upperAlgo = parts[1].toUpperCase();
  const hashName = upperAlgo.includes("SHA512") ? "SHA-512" : upperAlgo.includes("SHA1") ? "SHA-1" : "SHA-256";
  const baseKey = await crypto.subtle.importKey(
    "raw",
    new TextEncoder().encode(password),
    "PBKDF2",
    false,
    ["deriveBits"]
  );
  const bits = await crypto.subtle.deriveBits(
    { name: "PBKDF2", salt, iterations, hash: hashName },
    baseKey,
    expected.length * 8
  );
  return constantTimeEquals(expected, new Uint8Array(bits));
}

async function getSessionHmacKey(env) {
  const explicitSecret = String(env.SESSION_SECRET || "").trim();
  const encoder = new TextEncoder();
  let keyMaterial;
  if (explicitSecret) {
    keyMaterial = encoder.encode(explicitSecret);
  } else {
    const token = String(env.TURSO_AUTH_TOKEN || "").trim();
    const digest = await crypto.subtle.digest("SHA-256", encoder.encode(`topcer-admin-session-v1:${token}`));
    keyMaterial = new Uint8Array(digest);
  }
  return crypto.subtle.importKey(
    "raw",
    keyMaterial,
    { name: "HMAC", hash: "SHA-256" },
    false,
    ["sign", "verify"]
  );
}

async function issueSessionToken(env, admin) {
  const exp = Date.now() + SESSION_TTL_MS;
  const payload = {
    uid: admin.uid,
    username: admin.username,
    role: "ADMIN",
    exp
  };
  const payloadB64 = base64UrlEncode(new TextEncoder().encode(JSON.stringify(payload)));
  const key = await getSessionHmacKey(env);
  const sigBuf = await crypto.subtle.sign("HMAC", key, new TextEncoder().encode(payloadB64));
  const sigB64 = base64UrlEncode(new Uint8Array(sigBuf));
  return { sessionToken: `${payloadB64}.${sigB64}`, expiresAtMs: exp };
}

async function verifySessionToken(env, token) {
  const parts = String(token || "").split(".");
  if (parts.length !== 2) return null;
  const [payloadB64, sigB64] = parts;
  if (!payloadB64 || !sigB64) return null;

  let sigBytes;
  try {
    sigBytes = base64UrlDecode(sigB64);
  } catch {
    return null;
  }

  const key = await getSessionHmacKey(env);
  const valid = await crypto.subtle.verify("HMAC", key, sigBytes, new TextEncoder().encode(payloadB64));
  if (!valid) return null;

  try {
    const decoded = JSON.parse(new TextDecoder().decode(base64UrlDecode(payloadB64)));
    if (decoded?.role !== "ADMIN" || !decoded?.uid || Number(decoded?.exp) <= Date.now()) {
      return null;
    }
    return decoded;
  } catch {
    return null;
  }
}

async function forwardToTurso(pipelineUrl, authToken, requests, fetchImpl = globalThis.fetch) {
  const response = await fetchImpl(pipelineUrl, {
    method: "POST",
    headers: {
      Authorization: `Bearer ${authToken}`,
      "Content-Type": "application/json"
    },
    body: JSON.stringify({ requests })
  });
  return response;
}

function cellStr(cell) {
  if (!cell || cell.type === "null" || cell.value === null || cell.value === undefined) return "";
  return String(cell.value);
}

function cellNum(cell) {
  if (!cell || cell.type === "null" || cell.value === null || cell.value === undefined) return null;
  const n = Number(cell.value);
  return Number.isFinite(n) ? n : null;
}

function sanitizeServerToken(rawToken) {
  let clean = String(rawToken || "").trim().replace(/^["']+|["']+$/g, "").trim();
  if (/^(TURSO_AUTH_TOKEN|ONLINE_SQL_AUTH_TOKEN)\s*=/i.test(clean)) {
    clean = clean.replace(/^(TURSO_AUTH_TOKEN|ONLINE_SQL_AUTH_TOKEN)\s*=\s*/i, "").trim();
  }
  clean = clean.replace(/^Bearer\s*:?\s+/i, "").trim();
  return clean.replace(/^["']+|["']+$/g, "").trim();
}

export async function onRequestGet(context) {
  const env = context?.env || {};
  const token = sanitizeServerToken(env.TURSO_AUTH_TOKEN || env.ONLINE_SQL_AUTH_TOKEN || "");
  const rawUrl = String(env.TURSO_DATABASE_URL || env.ONLINE_SQL_URL || DEFAULT_TURSO_URL).trim();
  return jsonResponse({
    ok: true,
    serverConfigured: Boolean(token),
    endpointDisplay: rawUrl || DEFAULT_TURSO_URL
  });
}

export async function onRequestPost(context) {
  const env = context?.env || {};
  const fetchImpl = context?.fetchImpl || ((url, init) => globalThis.fetch(url, init));
  const tursoToken = sanitizeServerToken(env.TURSO_AUTH_TOKEN || env.ONLINE_SQL_AUTH_TOKEN || "");
  if (!tursoToken) {
    return jsonResponse(
      { error: "TURSO_AUTH_TOKEN belum dikonfigurasi di Environment Variables Cloudflare Pages." },
      503
    );
  }

  let pipelineUrl;
  try {
    pipelineUrl = normalizePipelineUrl(env.TURSO_DATABASE_URL || env.ONLINE_SQL_URL || DEFAULT_TURSO_URL);
  } catch (err) {
    return jsonResponse({ error: err.message }, 500);
  }

  let body;
  try {
    body = await context.request.json();
  } catch {
    return jsonResponse({ error: "Payload JSON tidak valid." }, 400);
  }

  // Action 1: Admin Login (verifies ADMIN role + PBKDF2 password on server, returns short-lived Bearer token)
  if (body && body.action === "login") {
    const username = String(body.username || "").trim().toLowerCase();
    const password = String(body.password || "");
    if (!username || !password) {
      return jsonResponse({ error: "Username dan password admin wajib diisi." }, 400);
    }

    const tursoRes = await forwardToTurso(
      pipelineUrl,
      tursoToken,
      [
        {
          type: "execute",
          stmt: {
            sql: `
              SELECT uid, email, full_name, username, password_hash, role, is_active,
                     photo_url, workspace_id, last_seen_ms, created_at_ms, updated_at_ms,
                     latitude, longitude, location_updated_at_ms
              FROM users
              WHERE LOWER(username) = LOWER(?)
              LIMIT 1
            `.trim(),
            args: [{ type: "text", value: username }]
          }
        },
        { type: "close" }
      ],
      fetchImpl
    );

    if (!tursoRes.ok) {
      const txt = await tursoRes.text().catch(() => "");
      return jsonResponse({ error: `Turso error ${tursoRes.status}: ${txt.slice(0, 160)}` }, 502);
    }

    const parsed = await tursoRes.json();
    const row = parsed?.results?.[0]?.response?.result?.rows?.[0];
    if (!row) {
      return jsonResponse({ error: "Username tidak ditemukan di database Turso." }, 401);
    }

    const role = cellStr(row[5]).toUpperCase() === "ADMIN" ? "ADMIN" : "VIEWER";
    const isActive = (cellNum(row[6]) ?? 0) !== 0;
    const passwordHash = cellStr(row[4]);

    if (!isActive) {
      return jsonResponse({ error: "Akun ini berstatus Nonaktif." }, 403);
    }
    if (role !== "ADMIN") {
      return jsonResponse({ error: "Akses ditolak: Hanya user Admin yang dapat login di Web TOPCER." }, 403);
    }

    const validPwd = await verifyPbkdf2Password(password, passwordHash);
    if (!validPwd) {
      return jsonResponse({ error: "Password Admin salah." }, 401);
    }

    const uid = cellStr(row[0]);
    const nowMs = Date.now();
    await forwardToTurso(
      pipelineUrl,
      tursoToken,
      [
        {
          type: "execute",
          stmt: {
            sql: "UPDATE users SET last_seen_ms = ?, updated_at_ms = ? WHERE uid = ?",
            args: [
              { type: "integer", value: String(nowMs) },
              { type: "integer", value: String(nowMs) },
              { type: "text", value: uid }
            ]
          }
        },
        { type: "close" }
      ],
      fetchImpl
    ).catch(() => {});

    const admin = {
      uid,
      email: cellStr(row[1]),
      fullName: cellStr(row[2]) || "Admin",
      username: cellStr(row[3]),
      passwordHash: "",
      role: "ADMIN",
      isActive: true,
      photoUrl: cellStr(row[7]),
      workspaceId: cellStr(row[8]) || "ulp_cicurug",
      lastSeenMs: nowMs,
      createdAtMs: Math.trunc(cellNum(row[10]) ?? 0),
      updatedAtMs: nowMs,
      latitude: cellNum(row[12]),
      longitude: cellNum(row[13]),
      locationUpdatedAtMs: Math.trunc(cellNum(row[14]) ?? 0)
    };

    const { sessionToken, expiresAtMs } = await issueSessionToken(env, admin);
    return jsonResponse({ ok: true, admin, sessionToken, expiresAtMs });
  }

  // Action 2: Authenticated Admin SQL Pipeline Proxy
  const authHeader = context.request.headers.get("Authorization") || "";
  const bearerMatch = authHeader.match(/^Bearer\s+(.+)$/i);
  const session = bearerMatch ? await verifySessionToken(env, bearerMatch[1].trim()) : null;
  if (!session) {
    return jsonResponse({ error: "Sesi Admin tidak valid atau telah berakhir. Silakan login ulang." }, 401);
  }

  const requests = body?.requests;
  if (!Array.isArray(requests) || requests.length === 0 || requests.length > 500) {
    return jsonResponse({ error: "Daftar statement SQL tidak valid." }, 400);
  }

  const tursoRes = await forwardToTurso(pipelineUrl, tursoToken, requests, fetchImpl);
  const bodyText = await tursoRes.text();
  return new Response(bodyText, {
    status: tursoRes.status,
    headers: {
      "Content-Type": "application/json; charset=utf-8",
      "Cache-Control": "no-store"
    }
  });
}
