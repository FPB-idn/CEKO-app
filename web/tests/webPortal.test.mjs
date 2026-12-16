import test from "node:test";
import assert from "node:assert/strict";

import { hashPassword, verifyPassword } from "../js/cryptoUtils.js";
import { exportInspectionReportCsv, parseCustomersCsv } from "../js/csvUtils.js";
import {
  TursoClient,
  buildKeysetRangePartitions,
  buildUpsertCustomerStatement,
  normalizePipelineUrl,
  sanitizeExternalUrl,
  sanitizeTursoToken
} from "../js/tursoClient.js";
import { onRequestGet, onRequestPost } from "../../functions/api/turso.js";

test("hashPassword produces Android-compatible v1 PBKDF2WithHmacSHA256 hash and verifies", async () => {
  const hash = await hashPassword("rahasia123");
  assert.match(hash, /^v1\$PBKDF2WithHmacSHA256\$65536\$[A-Za-z0-9+/=]+\$[A-Za-z0-9+/=]+$/);
  assert.equal(await verifyPassword("rahasia123", hash), true);
  assert.equal(await verifyPassword("salah999", hash), false);
});

test("parseCustomersCsv handles semicolon CSV and aliases and preserves upload date", () => {
  const csv = [
    "NO;IDPELANGGAN;Nama;Alamat;Tarif;Daya;Gardu;Tiang;Latitude;Longitude;kategori DLPD;Sub DLPD",
    '1;531234567890;"Budi Santoso";"Jl. Raya Cicurug";R1;1300;CCR01;T-12;-6,78123;106,78456;DLPD 1;Kwh Nol'
  ].join("\n");

  const parsed = parseCustomersCsv(csv, { defaultUploadDate: "2026-12-10" });
  assert.equal(parsed.customers.length, 1);
  assert.equal(parsed.diagnostics.mappedLocationsCount, 1);
  const c = parsed.customers[0];
  assert.equal(c.id, "idpel-531234567890");
  assert.equal(c.idPelanggan, "531234567890");
  assert.equal(c.name, "Budi Santoso");
  assert.equal(c.tanggalUploadTo, "2026-12-10");
  assert.ok(Math.abs(c.latitude - -6.78123) < 1e-5);
  assert.ok(Math.abs(c.longitude - 106.78456) < 1e-5);
});

test("exportInspectionReportCsv includes total TO summary and EPM note", () => {
  const csv = exportInspectionReportCsv([
    {
      id: "1",
      no: "1",
      idPelanggan: "530001",
      name: "Andi",
      inspectionStatus: "SUDAH_PERIKSA",
      inspectedBy: "Petugas A",
      inspectedAtMs: 1700000000000,
      tanggalUploadTo: "2026-12-10",
      terakhirDiperiksaEpm: "2026-11-01"
    },
    {
      id: "2",
      no: "2",
      idPelanggan: "530002",
      name: "Siti",
      inspectionStatus: ""
    }
  ]);

  assert.match(csv, /Total TO di Database,2,Total Sudah Diperiksa,1,Belum Diperiksa,1/);
  assert.match(csv, /data diambil dari EPM/);
  assert.match(csv, /530001/);
});

test("normalizePipelineUrl enforces https/libsql and blocks insecure http", () => {
  assert.equal(
    normalizePipelineUrl("libsql://ceko-cekto-fpb-1.aws-ap-southeast-1.turso.io"),
    "https://ceko-cekto-fpb-1.aws-ap-southeast-1.turso.io/v2/pipeline"
  );
  assert.throws(() => normalizePipelineUrl("http://insecure.example.com"), /HTTPS/);
});

test("sanitizeExternalUrl allows https/data-image and blocks javascript URLs", () => {
  assert.equal(sanitizeExternalUrl("javascript:alert(1)"), "");
  assert.equal(sanitizeExternalUrl("data:text/html,<script>alert(1)</script>", { allowDataImage: true }), "");
  assert.equal(sanitizeExternalUrl("https://maps.google.com/?q=-6.78,106.78"), "https://maps.google.com/?q=-6.78,106.78");
  assert.equal(
    sanitizeExternalUrl("data:image/png;base64,iVBORw0KGgo=", { allowDataImage: true }),
    "data:image/png;base64,iVBORw0KGgo="
  );
});

test("verifyAdminLogin allows active ADMIN and rejects VIEWER petugas", async () => {
  const adminHash = await hashPassword("adminpass123");
  const viewerHash = await hashPassword("viewerpass123");

  const makeMockFetch = (role, isActive, hash) => async () => ({
    ok: true,
    status: 200,
    json: async () => ({
      results: [
        {
          type: "ok",
          response: {
            type: "execute",
            result: {
              rows: [
                [
                  { type: "text", value: "uid-1" },
                  { type: "text", value: "u@local" },
                  { type: "text", value: "User Uji" },
                  { type: "text", value: "uji" },
                  { type: "text", value: hash },
                  { type: "text", value: role },
                  { type: "integer", value: String(isActive) },
                  { type: "text", value: "" },
                  { type: "text", value: "ulp_cicurug" },
                  { type: "integer", value: "0" },
                  { type: "integer", value: "100" },
                  { type: "integer", value: "100" },
                  { type: "null" },
                  { type: "null" },
                  { type: "integer", value: "0" }
                ]
              ]
            }
          }
        }
      ]
    })
  });

  const adminClient = new TursoClient(
    "libsql://ceko-cekto-fpb-1.aws-ap-southeast-1.turso.io",
    "dummy-test-token",
    makeMockFetch("ADMIN", 1, adminHash)
  );
  const admin = await adminClient.verifyAdminLogin("uji", "adminpass123");
  assert.equal(admin.role, "ADMIN");
  assert.equal(admin.passwordHash, "");

  const viewerClient = new TursoClient(
    "libsql://ceko-cekto-fpb-1.aws-ap-southeast-1.turso.io",
    "dummy-test-token",
    makeMockFetch("VIEWER", 1, viewerHash)
  );
  await assert.rejects(() => viewerClient.verifyAdminLogin("uji", "viewerpass123"), /Hanya user Admin/);
});

test("buildKeysetRangePartitions and parameterized customer upsert match mobile schema", () => {
  const ranges = buildKeysetRangePartitions(["a", "m", "z"]);
  assert.deepEqual(ranges, [
    { startInclusive: null, endExclusive: "m" },
    { startInclusive: "m", endExclusive: "z" },
    { startInclusive: "z", endExclusive: null }
  ]);

  const stmt = buildUpsertCustomerStatement({
    id: "idpel-1",
    idPelanggan: "1",
    name: "Pelanggan Uji",
    kategoriDlpd: "Normal"
  });
  assert.match(stmt.sql, /ON CONFLICT\(id\) DO UPDATE SET/);
  assert.equal(stmt.args.length, 30);
});

test("TursoClient invokes fetch without TursoClient as this binding", async () => {
  let observedThis = "unset";
  function strictFetch() {
    "use strict";
    observedThis = this;
    return Promise.resolve({
      ok: true,
      status: 200,
      json: async () => ({ results: [] })
    });
  }
  const client = new TursoClient(
    "libsql://ceko-cekto-fpb-1.aws-ap-southeast-1.turso.io",
    "dummy-test-token",
    strictFetch
  );
  await client.executePipeline([{ sql: "SELECT 1" }]);
  assert.equal(observedThis, undefined);
});

test("sanitizeTursoToken strips quotes, ONLINE_SQL_AUTH_TOKEN=, and Bearer prefix", async () => {
  assert.equal(sanitizeTursoToken('  "Bearer eyJhbGciOiJFZERTQSJ9.abc.def"  '), "eyJhbGciOiJFZERTQSJ9.abc.def");
  assert.equal(sanitizeTursoToken("Bearer: eyJhbGciOiJFZERTQSJ9.abc.def"), "eyJhbGciOiJFZERTQSJ9.abc.def");
  assert.equal(sanitizeTursoToken("ONLINE_SQL_AUTH_TOKEN=eyJhbGciOiJFZERTQSJ9.abc.def"), "eyJhbGciOiJFZERTQSJ9.abc.def");

  const badClient = new TursoClient(
    "libsql://ceko-cekto-fpb-1.aws-ap-southeast-1.turso.io",
    "prefix:invalidtoken"
  );
  await assert.rejects(() => badClient.executePipeline([{ sql: "SELECT 1" }]), /Format Token Database Turso tidak valid/);
});

test("Cloudflare /api/turso hides server token, enforces Admin login, and protects SQL pipeline", async () => {
  const env = {
    TURSO_DATABASE_URL: "libsql://ceko-cekto-fpb-1.aws-ap-southeast-1.turso.io",
    TURSO_AUTH_TOKEN: "test-server-secret-token"
  };

  const statusRes = await onRequestGet({ env });
  const statusJson = await statusRes.json();
  assert.equal(statusJson.serverConfigured, true);
  assert.equal(JSON.stringify(statusJson).includes("test-server-secret-token"), false);

  // Unauthenticated SQL pipeline request must return 401
  const unauthRes = await onRequestPost({
    env,
    request: new Request("https://example.pages.dev/api/turso", {
      method: "POST",
      headers: { "Content-Type": "application/json" },
      body: JSON.stringify({ requests: [{ type: "execute", stmt: { sql: "SELECT 1" } }] })
    })
  });
  assert.equal(unauthRes.status, 401);

  const adminHash = await hashPassword("adminpass123");
  const mockFetch = async (_url, init) => {
    const auth = init.headers.Authorization;
    assert.equal(auth, "Bearer test-server-secret-token");
    const parsed = JSON.parse(init.body);
    const firstSql = parsed.requests[0]?.stmt?.sql || "";
    if (firstSql.includes("FROM users")) {
      return new Response(
        JSON.stringify({
          results: [
            {
              type: "ok",
              response: {
                type: "execute",
                result: {
                  rows: [
                    [
                      { type: "text", value: "adm-1" },
                      { type: "text", value: "adm@local" },
                      { type: "text", value: "Admin Web" },
                      { type: "text", value: "fpb" },
                      { type: "text", value: adminHash },
                      { type: "text", value: "ADMIN" },
                      { type: "integer", value: "1" },
                      { type: "text", value: "" },
                      { type: "text", value: "ulp_cicurug" },
                      { type: "integer", value: "0" },
                      { type: "integer", value: "100" },
                      { type: "integer", value: "100" },
                      { type: "null" },
                      { type: "null" },
                      { type: "integer", value: "0" }
                    ]
                  ]
                }
              }
            }
          ]
        }),
        { status: 200 }
      );
    }
    return new Response(JSON.stringify({ results: [{ type: "ok", response: { type: "execute", result: { rows: [[{ type: "integer", value: "42" }]] } } }] }), { status: 200 });
  };

  const loginRes = await onRequestPost({
    env,
    fetchImpl: mockFetch,
    request: new Request("https://example.pages.dev/api/turso", {
      method: "POST",
      headers: { "Content-Type": "application/json" },
      body: JSON.stringify({ action: "login", username: "fpb", password: "adminpass123" })
    })
  });
  assert.equal(loginRes.status, 200);
  const loginJson = await loginRes.json();
  assert.equal(loginJson.admin.role, "ADMIN");
  assert.ok(loginJson.sessionToken);
  assert.equal(JSON.stringify(loginJson).includes("test-server-secret-token"), false);

  const queryRes = await onRequestPost({
    env,
    fetchImpl: mockFetch,
    request: new Request("https://example.pages.dev/api/turso", {
      method: "POST",
      headers: {
        "Content-Type": "application/json",
        Authorization: `Bearer ${loginJson.sessionToken}`
      },
      body: JSON.stringify({ requests: [{ type: "execute", stmt: { sql: "SELECT COUNT(*) FROM customers" } }] })
    })
  });
  assert.equal(queryRes.status, 200);
});

test("calculatePulseDeviation and calculateKwhComparison match P2TL mobile formulas", async () => {
  const { calculatePulseDeviation, calculateKwhComparison, formatDeviationSummary } = await import(
    "../js/kwhDeviation.js"
  );

  // P_ukur = 220 * 10 * 0.85 / 1000 = 1.87 kW
  // P_meter = 3600 * 10 / (1600 * 20) = 1.125 kW
  const pulseRes = calculatePulseDeviation({
    phaseMode: "1P",
    v1: 220,
    i1: 10,
    cosPhi: 0.85,
    meterConstant: 1600,
    pulses: 10,
    seconds: 20,
    tolerance: 1.0
  });
  assert.equal(pulseRes.status, "ok");
  assert.ok(Math.abs(pulseRes.referencePowerKw - 1.87) < 1e-4);
  assert.ok(Math.abs(pulseRes.meterPowerKw - 1.125) < 1e-4);
  assert.equal(pulseRes.verdict.code, "METER_SLOWER");

  const cmpRes = calculateKwhComparison({ kwhMeter: 1.99, kwhReference: 2.0, tolerance: 1.0 });
  assert.equal(cmpRes.status, "ok");
  assert.equal(cmpRes.verdict.code, "NORMAL");
  assert.match(formatDeviationSummary(cmpRes), /-0\.50%/);
});

