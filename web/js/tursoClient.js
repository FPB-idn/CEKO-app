import { hashPassword, verifyPassword } from "./cryptoUtils.js";

export const DEFAULT_TURSO_ENDPOINT_URL = "libsql://ceko-cekto-fpb-1.aws-ap-southeast-1.turso.io";
export const DEFAULT_WORKSPACE_ID = "ulp_cicurug";
export const USERNAME_REGEX = /^[a-zA-Z0-9._]{3,32}$/;

const SAFE_HTTP_PROTOCOLS = new Set(["https:", "http:"]);

export function sanitizeExternalUrl(rawUrl, options = {}) {
  const allowDataImage = Boolean(options.allowDataImage);
  const clean = String(rawUrl || "").trim();
  if (!clean) return "";
  if (allowDataImage && /^data:image\/(png|jpeg|jpg|webp|gif);base64,[A-Za-z0-9+/=]+$/i.test(clean)) {
    return clean;
  }
  try {
    const parsed = new URL(clean);
    if (SAFE_HTTP_PROTOCOLS.has(parsed.protocol)) {
      return parsed.toString();
    }
  } catch {
    return "";
  }
  return "";
}

export function normalizePipelineUrl(rawUrl) {
  const clean = String(rawUrl || "").trim().replace(/\/+$/, "");
  if (!clean) return "";
  let httpsUrl;
  if (/^libsql:\/\//i.test(clean)) {
    httpsUrl = "https://" + clean.slice("libsql://".length);
  } else if (/^https:\/\//i.test(clean)) {
    httpsUrl = clean;
  } else if (/^http:\/\//i.test(clean)) {
    throw new Error("Endpoint Turso SQL wajib menggunakan HTTPS atau libsql://.");
  } else {
    httpsUrl = "https://" + clean;
  }
  return /\/v2\/pipeline$/i.test(httpsUrl) ? httpsUrl : `${httpsUrl}/v2/pipeline`;
}

function sqlText(value) {
  return { type: "text", value: String(value ?? "") };
}

function sqlInt(value) {
  const num = Number.isFinite(Number(value)) ? Math.trunc(Number(value)) : 0;
  return { type: "integer", value: String(num) };
}

function sqlFloatOrNull(value) {
  if (value === null || value === undefined || value === "") {
    return { type: "null" };
  }
  const num = Number(value);
  if (!Number.isFinite(num)) return { type: "null" };
  return { type: "float", value: num };
}

function cellString(cell) {
  if (!cell || cell.type === "null" || cell.value === null || cell.value === undefined) return "";
  return String(cell.value);
}

function cellNumberOrNull(cell) {
  if (!cell || cell.type === "null" || cell.value === null || cell.value === undefined) return null;
  const n = Number(cell.value);
  return Number.isFinite(n) ? n : null;
}

function cellIntZero(cell) {
  const n = cellNumberOrNull(cell);
  return n === null ? 0 : Math.trunc(n);
}

function mapCustomerRow(row) {
  const id = cellString(row[0]);
  if (!id) return null;
  const lat = cellNumberOrNull(row[14]);
  const lng = cellNumberOrNull(row[15]);
  const validCoord =
    lat !== null &&
    lng !== null &&
    lat >= -90 &&
    lat <= 90 &&
    lng >= -180 &&
    lng <= 180 &&
    !(lat === 0 && lng === 0);

  const kategoriDlpd = cellString(row[11]) || "Normal";
  return {
    id,
    no: cellString(row[1]),
    idPelanggan: cellString(row[2]),
    name: cellString(row[3]) || "Pelanggan TO",
    address: cellString(row[4]),
    tarif: cellString(row[5]),
    daya: cellString(row[6]),
    gardu: cellString(row[7]),
    tiang: cellString(row[8]),
    phone: cellString(row[9]),
    email: cellString(row[10]),
    category: kategoriDlpd,
    kategoriDlpd,
    subDlpd: cellString(row[12]),
    tanggalTerakhirDiperiksa: cellString(row[13]),
    latitude: validCoord ? lat : null,
    longitude: validCoord ? lng : null,
    mapsUrl: cellString(row[16]),
    housePhotoUrl: cellString(row[17]),
    notes: cellString(row[18]),
    inspectionStatus: cellString(row[19]),
    inspectionReason: cellString(row[20]),
    inspectedBy: cellString(row[21]),
    inspectedAtMs: cellIntZero(row[22]),
    inspectionPhotoUrl: cellString(row[23]),
    inspectionPhotoTimestampMs: cellIntZero(row[24]),
    inspectionPhotoLat: cellNumberOrNull(row[25]),
    inspectionPhotoLng: cellNumberOrNull(row[26]),
    gpsCorrected: cellIntZero(row[27]) !== 0,
    updatedAtMs: cellIntZero(row[28]),
    tanggalUploadTo: cellString(row[29]),
    terakhirDiperiksaEpm: cellString(row[30])
  };
}

function mapUserRow(row) {
  const uid = cellString(row[0]);
  if (!uid) return null;
  const roleRaw = cellString(row[5]).toUpperCase();
  return {
    uid,
    email: cellString(row[1]),
    fullName: cellString(row[2]) || "User",
    username: cellString(row[3]),
    passwordHash: cellString(row[4]),
    role: roleRaw === "ADMIN" ? "ADMIN" : "VIEWER",
    isActive: cellIntZero(row[6]) !== 0,
    photoUrl: cellString(row[7]),
    workspaceId: cellString(row[8]) || DEFAULT_WORKSPACE_ID,
    lastSeenMs: cellIntZero(row[9]),
    createdAtMs: cellIntZero(row[10]),
    updatedAtMs: cellIntZero(row[11]),
    latitude: cellNumberOrNull(row[12]),
    longitude: cellNumberOrNull(row[13]),
    locationUpdatedAtMs: cellIntZero(row[14])
  };
}

const CUSTOMER_SELECT_COLUMNS = `
  id, no_urut, id_pelanggan, nama, alamat, tarif, daya, gardu, tiang,
  telepon, email, kategori_dlpd, sub_dlpd,
  tanggal_terakhir_diperiksa, latitude, longitude, maps_url, foto_lokasi, keterangan,
  inspection_status, inspection_reason, inspected_by, inspected_at_ms,
  inspection_photo_url, inspection_photo_timestamp_ms, inspection_photo_lat,
  inspection_photo_lng, gps_corrected, updated_at_ms,
  tanggal_upload_to, terakhir_diperiksa_epm
`;

export function buildKeysetRangePartitions(boundaries) {
  const clean = Array.from(new Set((boundaries || []).filter((x) => typeof x === "string" && x.length > 0))).sort();
  if (clean.length < 2) {
    return [{ startInclusive: null, endExclusive: null }];
  }
  const ranges = [{ startInclusive: null, endExclusive: clean[1] }];
  for (let i = 1; i < clean.length - 1; i++) {
    ranges.push({ startInclusive: clean[i], endExclusive: clean[i + 1] });
  }
  ranges.push({ startInclusive: clean[clean.length - 1], endExclusive: null });
  return ranges;
}

export function buildUpsertCustomerStatement(customer, monotonicServerTimestamp = true) {
  const serverTimestampExpr = monotonicServerTimestamp
    ? "MAX(CAST((julianday('now') - 2440587.5) * 86400000 AS INTEGER), COALESCE((SELECT MAX(updated_at_ms) FROM customers), 0) + 1)"
    : "CAST((julianday('now') - 2440587.5) * 86400000 AS INTEGER)";

  return {
    sql: `
      INSERT INTO customers (
        id, no_urut, id_pelanggan, nama, alamat, tarif, daya, gardu, tiang,
        telepon, email, kategori_dlpd, sub_dlpd,
        tanggal_terakhir_diperiksa, tanggal_upload_to, terakhir_diperiksa_epm,
        latitude, longitude, maps_url, foto_lokasi,
        keterangan, inspection_status, inspection_reason, inspected_by, inspected_at_ms,
        inspection_photo_url, inspection_photo_timestamp_ms, inspection_photo_lat,
        inspection_photo_lng, gps_corrected, updated_at_ms
      ) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ${serverTimestampExpr})
      ON CONFLICT(id) DO UPDATE SET
        no_urut = excluded.no_urut,
        id_pelanggan = excluded.id_pelanggan,
        nama = excluded.nama,
        alamat = excluded.alamat,
        tarif = excluded.tarif,
        daya = excluded.daya,
        gardu = excluded.gardu,
        tiang = excluded.tiang,
        telepon = excluded.telepon,
        email = excluded.email,
        kategori_dlpd = excluded.kategori_dlpd,
        sub_dlpd = excluded.sub_dlpd,
        tanggal_terakhir_diperiksa = excluded.tanggal_terakhir_diperiksa,
        tanggal_upload_to = CASE WHEN excluded.tanggal_upload_to != '' THEN excluded.tanggal_upload_to ELSE customers.tanggal_upload_to END,
        terakhir_diperiksa_epm = CASE WHEN excluded.terakhir_diperiksa_epm != '' THEN excluded.terakhir_diperiksa_epm ELSE customers.terakhir_diperiksa_epm END,
        latitude = excluded.latitude,
        longitude = excluded.longitude,
        maps_url = excluded.maps_url,
        foto_lokasi = excluded.foto_lokasi,
        keterangan = excluded.keterangan,
        inspection_status = excluded.inspection_status,
        inspection_reason = excluded.inspection_reason,
        inspected_by = excluded.inspected_by,
        inspected_at_ms = excluded.inspected_at_ms,
        inspection_photo_url = excluded.inspection_photo_url,
        inspection_photo_timestamp_ms = excluded.inspection_photo_timestamp_ms,
        inspection_photo_lat = excluded.inspection_photo_lat,
        inspection_photo_lng = excluded.inspection_photo_lng,
        gps_corrected = excluded.gps_corrected,
        updated_at_ms = excluded.updated_at_ms
    `.trim(),
    args: [
      sqlText(customer.id),
      sqlText(customer.no),
      sqlText(customer.idPelanggan),
      sqlText((customer.name || "").trim() || "Pelanggan TO"),
      sqlText(customer.address),
      sqlText(customer.tarif),
      sqlText(customer.daya),
      sqlText(customer.gardu),
      sqlText(customer.tiang),
      sqlText(customer.phone),
      sqlText(customer.email),
      sqlText(customer.kategoriDlpd || customer.category || "Normal"),
      sqlText(customer.subDlpd),
      sqlText(customer.tanggalTerakhirDiperiksa),
      sqlText(customer.tanggalUploadTo),
      sqlText(customer.terakhirDiperiksaEpm),
      sqlFloatOrNull(customer.latitude),
      sqlFloatOrNull(customer.longitude),
      sqlText(customer.mapsUrl),
      sqlText(customer.housePhotoUrl),
      sqlText(customer.notes),
      sqlText(customer.inspectionStatus),
      sqlText(customer.inspectionReason),
      sqlText(customer.inspectedBy),
      sqlInt(customer.inspectedAtMs || 0),
      sqlText(customer.inspectionPhotoUrl),
      sqlInt(customer.inspectionPhotoTimestampMs || 0),
      sqlFloatOrNull(customer.inspectionPhotoLat),
      sqlFloatOrNull(customer.inspectionPhotoLng),
      sqlInt(customer.gpsCorrected ? 1 : 0)
    ]
  };
}

export function sanitizeTursoToken(rawToken) {
  let clean = String(rawToken || "").trim().replace(/^["']+|["']+$/g, "").trim();
  if (/^ONLINE_SQL_AUTH_TOKEN\s*=/i.test(clean)) {
    clean = clean.replace(/^ONLINE_SQL_AUTH_TOKEN\s*=\s*/i, "").trim();
  }
  clean = clean.replace(/^Bearer\s*:?\s+/i, "").trim();
  return clean.replace(/^["']+|["']+$/g, "").trim();
}

export class TursoClient {
  constructor(endpointUrl, authToken, fetchImpl = null, options = {}) {
    this.isProxy = Boolean(options.isProxy);
    this.endpointUrl = this.isProxy
      ? String(endpointUrl || "/api/turso")
      : normalizePipelineUrl(endpointUrl);
    this.authToken = this.isProxy ? String(authToken || "").trim() : sanitizeTursoToken(authToken);
    this.fetchImpl = fetchImpl
      ? (url, init) => fetchImpl(url, init)
      : (url, init) => globalThis.fetch(url, init);
  }

  static async probeServerProxy(fetchImpl = null) {
    const f = fetchImpl ? (u, i) => fetchImpl(u, i) : (u, i) => globalThis.fetch(u, i);
    try {
      const controller = typeof AbortController !== "undefined" ? new AbortController() : null;
      const timer = controller ? setTimeout(() => controller.abort(), 3500) : null;
      const res = await f("/api/turso", {
        method: "GET",
        signal: controller ? controller.signal : undefined
      });
      if (timer) clearTimeout(timer);
      if (!res.ok) return { serverConfigured: false };
      const data = await res.json();
      return {
        serverConfigured: Boolean(data?.serverConfigured),
        endpointDisplay: String(data?.endpointDisplay || DEFAULT_TURSO_ENDPOINT_URL)
      };
    } catch {
      return { serverConfigured: false };
    }
  }

  static async loginViaProxy(username, password, fetchImpl = null) {
    const f = fetchImpl ? (u, i) => fetchImpl(u, i) : (u, i) => globalThis.fetch(u, i);
    const cleanUser = String(username || "").trim().toLowerCase();
    const cleanPass = String(password || "");
    if (!cleanUser || !cleanPass) {
      throw new Error("Username dan password admin wajib diisi.");
    }
    const res = await f("/api/turso", {
      method: "POST",
      headers: { "Content-Type": "application/json" },
      body: JSON.stringify({
        action: "login",
        username: cleanUser,
        password: cleanPass
      })
    });
    const data = await res.json().catch(() => ({}));
    if (!res.ok || !data?.sessionToken || !data?.admin) {
      throw new Error(data?.error || `Gagal login (${res.status}).`);
    }
    return {
      admin: data.admin,
      client: new TursoClient("/api/turso", data.sessionToken, fetchImpl, { isProxy: true })
    };
  }

  async executePipeline(statements) {
    if (!this.endpointUrl) {
      throw new Error("URL Database Turso wajib diisi.");
    }
    if (!this.authToken) {
      throw new Error(this.isProxy ? "Sesi Admin tidak valid. Silakan login ulang." : "Token Database Turso wajib diisi.");
    }
    if (!this.isProxy && this.authToken.includes(":")) {
      throw new Error(
        "Format Token Database Turso tidak valid (terdapat karakter ':'). Masukkan JWT Database Token Turso asli (diawali 'eyJ...'), bukan prefix 'Bearer:' atau format key:secret."
      );
    }

    const requests = statements.map((st) => ({
      type: "execute",
      stmt: st.args && st.args.length > 0 ? { sql: st.sql, args: st.args } : { sql: st.sql }
    }));
    requests.push({ type: "close" });

    const response = await this.fetchImpl(this.endpointUrl, {
      method: "POST",
      headers: {
        Authorization: `Bearer ${this.authToken}`,
        "Content-Type": "application/json"
      },
      body: JSON.stringify({ requests })
    });

    if (!response.ok) {
      const errBody = await response.text().catch(() => "");
      if (this.isProxy && response.status === 401) {
        let parsedErr = "";
        try {
          parsedErr = JSON.parse(errBody).error || "";
        } catch {}
        throw new Error(parsedErr || "Sesi Admin berakhir. Silakan login ulang.");
      }
      if (response.status === 401 || response.status === 403) {
        throw new Error("Token Database Turso ditolak (401/403). Periksa ulang Auth Token.");
      }
      if (response.status === 400 && /JWT error|Base64 error/i.test(errBody)) {
        throw new Error(
          "Token Database Turso tidak valid (JWT/Base64 salah). Pastikan Anda menempelkan Token Database Turso lengkap yang diawali 'eyJ...', bukan password atau API key lain."
        );
      }
      throw new Error(`SQL Online HTTP ${response.status}: ${errBody.slice(0, 180)}`);
    }

    const root = await response.json();
    const out = [];
    for (const item of root.results || []) {
      if (item.type === "error") {
        throw new Error(item.error?.message || "SQL statement error");
      }
      if (item.type === "ok" && item.response?.type === "execute") {
        out.push(item.response.result?.rows || []);
      }
    }
    return out;
  }

  async verifyAdminLogin(username, password) {
    const cleanUser = String(username || "").trim().toLowerCase();
    const cleanPass = String(password || "");
    if (!cleanUser || !cleanPass) {
      throw new Error("Username dan password admin wajib diisi.");
    }

    const rowsList = await this.executePipeline([
      {
        sql: `
          SELECT uid, email, full_name, username, password_hash, role, is_active,
                 photo_url, workspace_id, last_seen_ms, created_at_ms, updated_at_ms,
                 latitude, longitude, location_updated_at_ms
          FROM users
          WHERE LOWER(username) = LOWER(?)
          LIMIT 1
        `.trim(),
        args: [sqlText(cleanUser)]
      }
    ]);

    const userRow = rowsList[0]?.[0];
    if (!userRow) {
      throw new Error("Username tidak ditemukan di database Turso.");
    }
    const account = mapUserRow(userRow);
    if (!account) {
      throw new Error("Data akun tidak valid.");
    }
    if (!account.isActive) {
      throw new Error("Akun ini berstatus Nonaktif.");
    }
    if (account.role !== "ADMIN") {
      throw new Error("Akses ditolak: Hanya user Admin yang dapat login di Web TOPCER.");
    }
    const valid = await verifyPassword(cleanPass, account.passwordHash);
    if (!valid) {
      throw new Error("Password Admin salah.");
    }

    const nowMs = Date.now();
    await this.executePipeline([
      {
        sql: "UPDATE users SET last_seen_ms = ?, updated_at_ms = ? WHERE uid = ?",
        args: [sqlInt(nowMs), sqlInt(nowMs), sqlText(account.uid)]
      }
    ]).catch(() => {});

    return {
      ...account,
      passwordHash: ""
    };
  }

  async touchAdminPresence(uid) {
    const nowMs = Date.now();
    await this.executePipeline([
      {
        sql: "UPDATE users SET last_seen_ms = ?, updated_at_ms = ? WHERE uid = ?",
        args: [sqlInt(nowMs), sqlInt(nowMs), sqlText(uid)]
      }
    ]);
  }

  async fetchUsersAndCustomerMeta() {
    const results = await this.executePipeline([
      {
        sql: `
          SELECT uid, email, full_name, username, password_hash, role, is_active,
                 photo_url, workspace_id, last_seen_ms, created_at_ms, updated_at_ms,
                 latitude, longitude, location_updated_at_ms
          FROM users
          ORDER BY LOWER(full_name) ASC
        `.trim()
      },
      {
        sql: "SELECT COUNT(*), COALESCE(MAX(updated_at_ms), 0) FROM customers"
      }
    ]);
    const users = (results[0] || [])
      .map(mapUserRow)
      .filter(Boolean)
      .map((u) => ({ ...u, hasPassword: Boolean(u.passwordHash), passwordHash: "" }));
    const metaRow = results[1]?.[0] || [];
    return {
      users,
      meta: {
        totalCount: cellIntZero(metaRow[0]),
        maxUpdatedAtMs: cellIntZero(metaRow[1])
      }
    };
  }

  async fetchAllCustomersParallel(knownTotalCount, onProgress = () => {}) {
    const pageSize = 2500;
    if (knownTotalCount > 0 && knownTotalCount < 3500) {
      return this.#fetchRange(null, null, pageSize, (count) => onProgress(count, knownTotalCount));
    }

    const boundaryQuery = await this.executePipeline([
      {
        sql: `
          SELECT id FROM (
            SELECT id, ROW_NUMBER() OVER (ORDER BY id ASC) AS rn, COUNT(*) OVER () AS cnt
            FROM customers
          )
          WHERE rn = 1 OR rn % ? = 1 OR rn = cnt
          ORDER BY id ASC
        `.trim(),
        args: [sqlInt(pageSize)]
      }
    ]);

    const boundaryIds = (boundaryQuery[0] || []).map((r) => cellString(r[0])).filter(Boolean);
    const partitions = buildKeysetRangePartitions(boundaryIds);
    if (partitions.length <= 1) {
      return this.#fetchRange(null, null, pageSize, (count) => onProgress(count, knownTotalCount));
    }

    const concurrency = 3;
    const chunks = new Array(partitions.length);
    let nextIdx = 0;
    let loaded = 0;
    let maxUpdatedAtMs = 0;

    const worker = async () => {
      while (nextIdx < partitions.length) {
        const idx = nextIdx++;
        const part = partitions[idx];
        const res = await this.#fetchRange(part.startInclusive, part.endExclusive, pageSize, (deltaCount) => {
          loaded += deltaCount;
          onProgress(Math.min(loaded, knownTotalCount || loaded), knownTotalCount || loaded);
        }, true);
        chunks[idx] = res.customers;
        if (res.maxUpdatedAtMs > maxUpdatedAtMs) maxUpdatedAtMs = res.maxUpdatedAtMs;
      }
    };

    await Promise.all(Array.from({ length: Math.min(concurrency, partitions.length) }, () => worker()));
    const merged = [];
    for (const partList of chunks) {
      if (partList) merged.push(...partList);
    }
    return { customers: merged, maxUpdatedAtMs };
  }

  async #fetchRange(startInclusive, endExclusive, pageSize, onStep, emitDelta = false) {
    const out = [];
    let cursor = startInclusive;
    let includeStart = startInclusive !== null;
    let maxUpdatedAtMs = 0;

    while (true) {
      let whereSql = "";
      const args = [];
      if (cursor !== null && endExclusive !== null) {
        whereSql = includeStart ? "WHERE id >= ? AND id < ?" : "WHERE id > ? AND id < ?";
        args.push(sqlText(cursor), sqlText(endExclusive));
      } else if (cursor !== null) {
        whereSql = includeStart ? "WHERE id >= ?" : "WHERE id > ?";
        args.push(sqlText(cursor));
      } else if (endExclusive !== null) {
        whereSql = "WHERE id < ?";
        args.push(sqlText(endExclusive));
      }
      args.push(sqlInt(pageSize));

      const res = await this.executePipeline([
        {
          sql: `SELECT ${CUSTOMER_SELECT_COLUMNS} FROM customers ${whereSql} ORDER BY id ASC LIMIT ?`,
          args
        }
      ]);
      const rows = res[0] || [];
      if (rows.length === 0) break;

      let batchCount = 0;
      for (const row of rows) {
        const c = mapCustomerRow(row);
        if (!c) continue;
        out.push(c);
        batchCount++;
        if (c.updatedAtMs > maxUpdatedAtMs) maxUpdatedAtMs = c.updatedAtMs;
      }
      onStep(emitDelta ? batchCount : out.length);
      if (rows.length < pageSize) break;
      cursor = out[out.length - 1].id;
      includeStart = false;
    }

    return { customers: out, maxUpdatedAtMs };
  }

  async fetchModifiedCustomersSince(sinceUpdatedMs) {
    const out = [];
    let cursorTs = Number(sinceUpdatedMs) || 0;
    let maxUpdatedAtMs = cursorTs;
    const seen = new Set();

    while (out.length < 50_000) {
      const res = await this.executePipeline([
        {
          sql: `
            SELECT ${CUSTOMER_SELECT_COLUMNS}
            FROM customers
            WHERE updated_at_ms > ?
            ORDER BY updated_at_ms ASC, id ASC
            LIMIT 2000
          `.trim(),
          args: [sqlInt(cursorTs)]
        }
      ]);
      const rows = res[0] || [];
      if (rows.length === 0) break;
      let batchMax = cursorTs;
      let added = 0;
      for (const row of rows) {
        const c = mapCustomerRow(row);
        if (!c) continue;
        if (c.updatedAtMs > batchMax) batchMax = c.updatedAtMs;
        if (!seen.has(c.id)) {
          seen.add(c.id);
          out.push(c);
          added++;
        }
      }
      if (batchMax > maxUpdatedAtMs) maxUpdatedAtMs = batchMax;
      if (rows.length < 2000 || batchMax <= cursorTs || added === 0) break;
      cursorTs = batchMax;
    }
    return { customers: out, maxUpdatedAtMs };
  }

  async upsertCustomer(customer) {
    const results = await this.executePipeline([
      buildUpsertCustomerStatement(customer, true),
      { sql: "SELECT COUNT(*), COALESCE(MAX(updated_at_ms), 0) FROM customers" }
    ]);
    const metaRow = results[1]?.[0] || [];
    return {
      totalCount: cellIntZero(metaRow[0]),
      maxUpdatedAtMs: cellIntZero(metaRow[1])
    };
  }

  async upsertCustomersBatch(customers, onProgress = () => {}) {
    const chunkSize = 250;
    const total = customers.length;
    let done = 0;
    for (let i = 0; i < total; i += chunkSize) {
      const slice = customers.slice(i, i + chunkSize);
      await this.executePipeline(slice.map((c) => buildUpsertCustomerStatement(c, true)));
      done = Math.min(total, i + slice.length);
      onProgress(done, total);
    }
    const metaRes = await this.executePipeline([
      { sql: "SELECT COUNT(*), COALESCE(MAX(updated_at_ms), 0) FROM customers" }
    ]);
    const metaRow = metaRes[0]?.[0] || [];
    return {
      totalCount: cellIntZero(metaRow[0]),
      maxUpdatedAtMs: cellIntZero(metaRow[1])
    };
  }

  async deleteCustomer(customerId) {
    const results = await this.executePipeline([
      {
        sql: "DELETE FROM customers WHERE id = ? OR id_pelanggan = ?",
        args: [sqlText(customerId), sqlText(customerId)]
      },
      { sql: "SELECT COUNT(*), COALESCE(MAX(updated_at_ms), 0) FROM customers" }
    ]);
    const metaRow = results[1]?.[0] || [];
    return {
      totalCount: cellIntZero(metaRow[0]),
      maxUpdatedAtMs: cellIntZero(metaRow[1])
    };
  }

  async upsertUser({
    uid,
    fullName,
    username,
    rawPassword,
    role,
    isActive,
    grantedByUid,
    createdAtMs
  }) {
    const cleanName = String(fullName || "").trim();
    const cleanUser = String(username || "").trim().toLowerCase();
    if (!cleanName) throw new Error("Nama lengkap petugas wajib diisi.");
    if (!USERNAME_REGEX.test(cleanUser)) {
      throw new Error("Username minimal 3 karakter (huruf, angka, titik, atau garis bawah tanpa spasi).");
    }

    const nowMs = Date.now();
    const cleanRole = role === "ADMIN" ? "ADMIN" : "VIEWER";
    const activeInt = isActive ? 1 : 0;
    const passwordHash = rawPassword ? await hashPassword(rawPassword) : "";
    const email = `${cleanUser}@pelangganmap.local`;
    const recordUid = uid || `${cleanRole === "ADMIN" ? "adm" : "usr"}-${crypto.randomUUID().slice(0, 8)}`;
    const createdTs = createdAtMs || nowMs;

    const stmts = [
      {
        sql: `
          INSERT INTO users (uid, email, full_name, username, password_hash, role, is_active, photo_url, workspace_id, last_seen_ms, created_at_ms, updated_at_ms)
          VALUES (?, ?, ?, ?, ?, ?, ?, '', ?, 0, ?, ?)
          ON CONFLICT(uid) DO UPDATE SET
            email = excluded.email,
            full_name = excluded.full_name,
            username = excluded.username,
            password_hash = CASE WHEN excluded.password_hash != '' THEN excluded.password_hash ELSE users.password_hash END,
            role = excluded.role,
            is_active = excluded.is_active,
            workspace_id = excluded.workspace_id,
            updated_at_ms = excluded.updated_at_ms
        `.trim(),
        args: [
          sqlText(recordUid),
          sqlText(email),
          sqlText(cleanName),
          sqlText(cleanUser),
          sqlText(passwordHash),
          sqlText(cleanRole),
          sqlInt(activeInt),
          sqlText(DEFAULT_WORKSPACE_ID),
          sqlInt(createdTs),
          sqlInt(nowMs)
        ]
      }
    ];

    if (cleanRole === "ADMIN" && activeInt === 1) {
      stmts.push({
        sql: `
          INSERT INTO admins (uid, email, full_name, granted_by, is_active, created_at_ms, updated_at_ms)
          VALUES (?, ?, ?, ?, 1, ?, ?)
          ON CONFLICT(uid) DO UPDATE SET
            email = excluded.email,
            full_name = excluded.full_name,
            granted_by = excluded.granted_by,
            is_active = 1,
            updated_at_ms = excluded.updated_at_ms
        `.trim(),
        args: [
          sqlText(recordUid),
          sqlText(email),
          sqlText(cleanName),
          sqlText(grantedByUid || recordUid),
          sqlInt(createdTs),
          sqlInt(nowMs)
        ]
      });
    } else {
      stmts.push({
        sql: "DELETE FROM admins WHERE uid = ?",
        args: [sqlText(recordUid)]
      });
    }

    await this.executePipeline(stmts);
    return recordUid;
  }

  async deleteUser(uid) {
    await this.executePipeline([
      { sql: "DELETE FROM admins WHERE uid = ?", args: [sqlText(uid)] },
      { sql: "DELETE FROM users WHERE uid = ?", args: [sqlText(uid)] }
    ]);
  }

  async fetchAdminNotifications(limit = 40) {
    const results = await this.executePipeline([
      {
        sql: `
          SELECT id, customer_id, id_pelanggan, customer_name, status, reason, actor_name, created_at_ms
          FROM admin_notifications
          WHERE workspace_id = ?
          ORDER BY created_at_ms DESC
          LIMIT ?
        `.trim(),
        args: [sqlText(DEFAULT_WORKSPACE_ID), sqlInt(limit)]
      }
    ]);
    return (results[0] || []).map((row) => ({
      id: cellString(row[0]),
      customerId: cellString(row[1]),
      idPelanggan: cellString(row[2]),
      customerName: cellString(row[3]) || "Pelanggan TO",
      statusLabel: cellString(row[4]) || "Dikerjakan",
      reason: cellString(row[5]),
      actorName: cellString(row[6]) || "Petugas",
      createdAtMs: cellIntZero(row[7])
    }));
  }
}
