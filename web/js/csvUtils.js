// CSV parser & exporter synchronized with Android CsvParser.kt

export const CANONICAL_HEADERS = [
  "NO",
  "IDPELANGGAN",
  "Nama",
  "Alamat",
  "Tarif",
  "Daya",
  "Gardu",
  "Tiang",
  "Latitude",
  "Longitude",
  "Foto lokasi",
  "kategori DLPD",
  "Sub DLPD",
  "Tanggal Terakhir diperiksa",
  "Tanggal Upload TO",
  "Terakhir Diperiksa EPM",
  "Keterangan tambahan"
];

export const INSPECTED_EXPORT_HEADERS = [
  "No",
  "IDPELANGGAN",
  "Nama Pelanggan",
  "Alamat",
  "Tarif",
  "Daya",
  "Gardu",
  "Tiang",
  "Kategori DLPD",
  "Sub DLPD",
  "Tanggal Upload TO (EPM)",
  "Terakhir Diperiksa (EPM)",
  "Status Pemeriksaan",
  "Alasan / Catatan",
  "Petugas Pemeriksa",
  "Waktu Pemeriksaan",
  "Latitude",
  "Longitude",
  "Koreksi GPS",
  "Foto Pemeriksaan"
];

function normalizeHeader(raw) {
  return String(raw || "")
    .replace(/^\uFEFF/, "")
    .trim()
    .toLowerCase()
    .replace(/[_\-]+/g, " ")
    .replace(/\s+/g, " ");
}

function classifyHeader(raw) {
  const h = normalizeHeader(raw);
  if (!h) return "EXTRA";
  if (h === "id") return "LEGACY_ID";
  if (h === "no" || h === "no." || h === "nomor" || h === "no urut" || h === "nourut") return "NO";
  if (
    h === "idpel" ||
    h === "id pel" ||
    h === "id pelanggan" ||
    h === "idpelanggan" ||
    h === "idpelanggan "
  ) return "IDPEL";
  if (h === "nama" || h === "nama pelanggan" || h === "pelanggan" || h === "name") return "NAME";
  if (h === "alamat" || h === "address" || h === "lokasi" || h === "alamat pelanggan") return "ADDRESS";
  if (h === "tarif" || h === "tarip" || h === "gol tarif") return "TARIF";
  if (h === "daya" || h === "va" || h === "daya va") return "DAYA";
  if (h === "gardu" || h === "nama gardu" || h === "kode gardu" || h === "trafo") return "GARDU";
  if (h === "tiang" || h === "no tiang" || h === "nomor tiang" || h === "kode tiang") return "TIANG";
  if (h === "telepon" || h === "telp" || h === "no hp" || h === "hp" || h === "phone") return "PHONE";
  if (h === "email" || h === "e mail") return "EMAIL";
  if (
    h === "kategori dlpd" ||
    h === "dlpd" ||
    h === "kriteria dlpd" ||
    h === "kriteria" ||
    h === "kategori" ||
    h === "category"
  ) return "KATEGORI_DLPD";
  if (h === "sub dlpd" || h === "subdlpd" || h === "sub kriteria" || h === "sub kriteria dlpd") return "SUB_DLPD";
  if (
    h === "tanggal terakhir diperiksa" ||
    h === "tgl terakhir diperiksa" ||
    h === "tanggal periksa" ||
    h === "tgl periksa"
  ) return "TANGGAL_PERIKSA";
  if (
    h === "tanggal upload to" ||
    h === "tgl upload to" ||
    h === "upload to" ||
    h === "tanggal upload"
  ) return "TANGGAL_UPLOAD_TO";
  if (
    h === "terakhir diperiksa epm" ||
    h === "terakhir diperiksa database" ||
    h === "pemeriksaan epm" ||
    h === "epm terakhir diperiksa"
  ) return "TERAKHIR_DIPERIKSA_EPM";
  if (h === "latitude" || h === "lat" || h === "y" || h === "lintang") return "LAT";
  if (h === "longitude" || h === "lng" || h === "lon" || h === "long" || h === "x" || h === "bujur") return "LNG";
  if (h === "koordinat" || h === "coordinate" || h === "coordinates" || h === "lat lng" || h === "titik koordinat") {
    return "COORD";
  }
  if (h === "maps url" || h === "google maps" || h === "link maps" || h === "url maps") return "MAPS_URL";
  if (h === "foto lokasi" || h === "foto" || h === "photo url" || h === "foto rumah") return "PHOTO_URL";
  if (h === "keterangan" || h === "keterangan tambahan" || h === "catatan" || h === "notes") return "NOTES";
  if (h === "inspection status" || h === "status pemeriksaan") return "INSPECTION_STATUS";
  if (h === "inspection reason" || h === "alasan pemeriksaan" || h === "alasan / catatan") return "INSPECTION_REASON";
  if (h === "inspected by" || h === "petugas pemeriksa" || h === "petugas") return "INSPECTED_BY";
  if (h === "inspected at ms" || h === "waktu pemeriksaan ms") return "INSPECTED_AT_MS";
  if (h === "inspection photo url" || h === "foto pemeriksaan") return "INSPECTION_PHOTO_URL";
  if (h === "inspection photo timestamp ms") return "INSPECTION_PHOTO_TS_MS";
  if (h === "inspection photo lat") return "INSPECTION_PHOTO_LAT";
  if (h === "inspection photo lng") return "INSPECTION_PHOTO_LNG";
  if (h === "gps corrected" || h === "koreksi gps") return "GPS_CORRECTED";
  return "EXTRA";
}

function detectDelimiter(headerLine) {
  const clean = String(headerLine || "");
  let commas = 0;
  let semis = 0;
  let tabs = 0;
  let inQuotes = false;
  for (let i = 0; i < clean.length; i++) {
    const ch = clean[i];
    if (ch === '"') inQuotes = !inQuotes;
    else if (!inQuotes) {
      if (ch === ",") commas++;
      else if (ch === ";") semis++;
      else if (ch === "\t") tabs++;
    }
  }
  if (semis > commas && semis >= tabs) return ";";
  if (tabs > commas && tabs > semis) return "\t";
  return ",";
}

export function splitCsvRecords(text, delimiter) {
  const rows = [];
  let row = [];
  let field = "";
  let inQuotes = false;
  const src = String(text || "").replace(/^\uFEFF/, "");

  for (let i = 0; i < src.length; i++) {
    const ch = src[i];
    if (inQuotes) {
      if (ch === '"') {
        if (src[i + 1] === '"') {
          field += '"';
          i++;
        } else {
          inQuotes = false;
        }
      } else {
        field += ch;
      }
    } else if (ch === '"') {
      inQuotes = true;
    } else if (ch === delimiter) {
      row.push(field.trim());
      field = "";
    } else if (ch === "\r") {
      if (src[i + 1] === "\n") i++;
      row.push(field.trim());
      if (row.some((cell) => cell.length > 0)) rows.push(row);
      row = [];
      field = "";
    } else if (ch === "\n") {
      row.push(field.trim());
      if (row.some((cell) => cell.length > 0)) rows.push(row);
      row = [];
      field = "";
    } else {
      field += ch;
    }
  }
  if (field.length > 0 || row.length > 0) {
    row.push(field.trim());
    if (row.some((cell) => cell.length > 0)) rows.push(row);
  }
  return rows;
}

function parseCoordinateNumber(raw) {
  let clean = String(raw || "").trim().replace(/\s+/g, "");
  if (!clean) return null;
  if (clean.includes(",") && !clean.includes(".")) {
    clean = clean.replace(",", ".");
  } else if (clean.includes(",") && clean.includes(".")) {
    clean = clean.replace(/,/g, "");
  }
  const num = Number(clean);
  return Number.isFinite(num) ? num : null;
}

function parseCoordinatePair(raw) {
  const str = String(raw || "").trim();
  if (!str) return [null, null];
  const matches = str.match(/-?\d+(?:[.,]\d+)?/g);
  if (!matches || matches.length < 2) return [null, null];
  const lat = parseCoordinateNumber(matches[0]);
  const lng = parseCoordinateNumber(matches[1]);
  if (lat !== null && lng !== null && lat >= -90 && lat <= 90 && lng >= -180 && lng <= 180) {
    return [lat, lng];
  }
  return [null, null];
}

export function formatTodayUploadDate() {
  const d = new Date();
  const pad = (n) => String(n).padStart(2, "0");
  return `${d.getFullYear()}-${pad(d.getMonth() + 1)}-${pad(d.getDate())}`;
}

export function parseCustomersCsv(csvText, options = {}) {
  const cleanText = String(csvText || "").replace(/^\uFEFF/, "").trim();
  if (!cleanText) {
    throw new Error("File CSV kosong.");
  }
  const firstBreak = cleanText.search(/\r?\n/);
  const firstLine = firstBreak >= 0 ? cleanText.slice(0, firstBreak) : cleanText;
  const delimiter = detectDelimiter(firstLine);
  const allRows = splitCsvRecords(cleanText, delimiter);
  if (allRows.length < 2) {
    throw new Error("CSV harus memiliki baris header dan minimal 1 baris data TO.");
  }

  const headers = allRows[0];
  const colKinds = headers.map(classifyHeader);
  const defaultUploadDate = options.defaultUploadDate || formatTodayUploadDate();
  const customers = [];
  let mappedCount = 0;

  for (let r = 1; r < allRows.length; r++) {
    const cells = allRows[r];
    if (!cells.some((c) => c.length > 0)) continue;

    const item = {
      id: "",
      no: "",
      idPelanggan: "",
      name: "",
      address: "",
      tarif: "",
      daya: "",
      gardu: "",
      tiang: "",
      phone: "",
      email: "",
      category: "Normal",
      kategoriDlpd: "",
      subDlpd: "",
      tanggalTerakhirDiperiksa: "",
      tanggalUploadTo: "",
      terakhirDiperiksaEpm: "",
      latitude: null,
      longitude: null,
      mapsUrl: "",
      housePhotoUrl: "",
      notes: "",
      inspectionStatus: "",
      inspectionReason: "",
      inspectedBy: "",
      inspectedAtMs: 0,
      inspectionPhotoUrl: "",
      inspectionPhotoTimestampMs: 0,
      inspectionPhotoLat: null,
      inspectionPhotoLng: null,
      gpsCorrected: false
    };

    for (let c = 0; c < colKinds.length && c < cells.length; c++) {
      const val = String(cells[c] || "").trim();
      if (!val) continue;
      switch (colKinds[c]) {
        case "LEGACY_ID":
          if (!item.id) item.id = val;
          break;
        case "NO":
          if (!item.no) item.no = val;
          break;
        case "IDPEL":
          if (!item.idPelanggan) item.idPelanggan = val.replace(/\s+/g, "");
          break;
        case "NAME":
          if (!item.name) item.name = val;
          break;
        case "ADDRESS":
          if (!item.address) item.address = val;
          break;
        case "TARIF":
          if (!item.tarif) item.tarif = val;
          break;
        case "DAYA":
          if (!item.daya) item.daya = val;
          break;
        case "GARDU":
          if (!item.gardu) item.gardu = val;
          break;
        case "TIANG":
          if (!item.tiang) item.tiang = val;
          break;
        case "PHONE":
          if (!item.phone) item.phone = val;
          break;
        case "EMAIL":
          if (!item.email) item.email = val;
          break;
        case "KATEGORI_DLPD":
          if (!item.kategoriDlpd) item.kategoriDlpd = val;
          break;
        case "SUB_DLPD":
          if (!item.subDlpd) item.subDlpd = val;
          break;
        case "TANGGAL_PERIKSA":
          if (!item.tanggalTerakhirDiperiksa) item.tanggalTerakhirDiperiksa = val;
          break;
        case "TANGGAL_UPLOAD_TO":
          if (!item.tanggalUploadTo) item.tanggalUploadTo = val;
          break;
        case "TERAKHIR_DIPERIKSA_EPM":
          if (!item.terakhirDiperiksaEpm) item.terakhirDiperiksaEpm = val;
          break;
        case "LAT": {
          const lat = parseCoordinateNumber(val);
          if (lat !== null && lat >= -90 && lat <= 90) item.latitude = lat;
          break;
        }
        case "LNG": {
          const lng = parseCoordinateNumber(val);
          if (lng !== null && lng >= -180 && lng <= 180) item.longitude = lng;
          break;
        }
        case "COORD": {
          const [lat, lng] = parseCoordinatePair(val);
          if (lat !== null && lng !== null) {
            item.latitude = lat;
            item.longitude = lng;
          }
          break;
        }
        case "MAPS_URL":
          if (!item.mapsUrl) item.mapsUrl = val;
          break;
        case "PHOTO_URL":
          if (!item.housePhotoUrl) item.housePhotoUrl = val;
          break;
        case "NOTES":
          item.notes = item.notes ? `${item.notes} • ${val}` : val;
          break;
        case "INSPECTION_STATUS":
          item.inspectionStatus = val;
          break;
        case "INSPECTION_REASON":
          item.inspectionReason = val;
          break;
        case "INSPECTED_BY":
          item.inspectedBy = val;
          break;
        case "INSPECTED_AT_MS": {
          const n = Number.parseInt(val, 10);
          if (Number.isFinite(n) && n > 0) item.inspectedAtMs = n;
          break;
        }
        case "INSPECTION_PHOTO_URL":
          item.inspectionPhotoUrl = val;
          break;
        case "INSPECTION_PHOTO_TS_MS": {
          const n = Number.parseInt(val, 10);
          if (Number.isFinite(n) && n > 0) item.inspectionPhotoTimestampMs = n;
          break;
        }
        case "INSPECTION_PHOTO_LAT": {
          const n = parseCoordinateNumber(val);
          if (n !== null) item.inspectionPhotoLat = n;
          break;
        }
        case "INSPECTION_PHOTO_LNG": {
          const n = parseCoordinateNumber(val);
          if (n !== null) item.inspectionPhotoLng = n;
          break;
        }
        case "GPS_CORRECTED":
          item.gpsCorrected = val === "1" || val.toLowerCase() === "true" || val.toLowerCase() === "ya";
          break;
        default:
          break;
      }
    }

    if (!item.idPelanggan && !item.name) continue;
    if (!item.name) item.name = item.idPelanggan ? `Pelanggan ${item.idPelanggan}` : `TO #${r}`;
    if (!item.id) {
      item.id = item.idPelanggan ? `idpel-${item.idPelanggan}` : `to-${r}-${Date.now()}`;
    }
    if (!item.kategoriDlpd) item.kategoriDlpd = "Normal";
    item.category = item.kategoriDlpd;
    if (!item.tanggalUploadTo) item.tanggalUploadTo = defaultUploadDate;
    if (!item.terakhirDiperiksaEpm && item.tanggalTerakhirDiperiksa) {
      item.terakhirDiperiksaEpm = item.tanggalTerakhirDiperiksa;
    }
    if (
      item.latitude !== null &&
      item.longitude !== null &&
      !(item.latitude === 0 && item.longitude === 0)
    ) {
      mappedCount++;
    } else {
      item.latitude = null;
      item.longitude = null;
    }

    customers.push(item);
  }

  return {
    customers,
    diagnostics: {
      headers,
      totalRows: customers.length,
      mappedLocationsCount: mappedCount
    }
  };
}

function escapeCsvCell(value) {
  const s = String(value ?? "");
  if (s.includes(",") || s.includes('"') || s.includes("\n") || s.includes("\r") || s.includes(";")) {
    return `"${s.replace(/"/g, '""')}"`;
  }
  return s;
}

export function exportInspectionReportCsv(customers) {
  const list = Array.isArray(customers) ? customers : [];
  const inspected = list.filter((c) => Boolean(c.inspectionStatus && c.inspectionStatus !== "BELUM_DIPERIKSA"));
  const belumCount = list.length - inspected.length;
  const sudahPeriksaCount = list.filter((c) => c.inspectionStatus === "SUDAH_PERIKSA").length;
  const tidakKetemuCount = list.filter((c) => c.inspectionStatus === "TIDAK_KETEMU").length;
  const alasanLainCount = list.filter((c) => c.inspectionStatus === "ALASAN_LAIN").length;

  const lines = [
    ["REKAP HASIL PEMERIKSAAN TO TOPCER", "data diambil dari EPM"].map(escapeCsvCell).join(","),
    ["Total TO di Database", list.length, "Total Sudah Diperiksa", inspected.length, "Belum Diperiksa", belumCount]
      .map(escapeCsvCell)
      .join(","),
    ["Sudah Periksa", sudahPeriksaCount, "Tidak Ketemu", tidakKetemuCount, "Alasan Lain", alasanLainCount]
      .map(escapeCsvCell)
      .join(","),
    "",
    INSPECTED_EXPORT_HEADERS.map(escapeCsvCell).join(",")
  ];

  const rowsToExport = inspected.length > 0 ? inspected : list;
  rowsToExport.forEach((c, idx) => {
    const inspectedAt = c.inspectedAtMs > 0 ? new Date(c.inspectedAtMs).toISOString() : "";
    lines.push(
      [
        c.no || String(idx + 1),
        c.idPelanggan || "",
        c.name || "",
        c.address || "",
        c.tarif || "",
        c.daya || "",
        c.gardu || "",
        c.tiang || "",
        c.kategoriDlpd || c.category || "Normal",
        c.subDlpd || "",
        c.tanggalUploadTo || "",
        c.terakhirDiperiksaEpm || c.tanggalTerakhirDiperiksa || "BELUM PERIKSA",
        c.inspectionStatus || "BELUM_DIPERIKSA",
        c.inspectionReason || "",
        c.inspectedBy || "",
        inspectedAt,
        c.latitude ?? "",
        c.longitude ?? "",
        c.gpsCorrected ? "Ya" : "Tidak",
        c.inspectionPhotoUrl || ""
      ]
        .map(escapeCsvCell)
        .join(",")
    );
  });

  return "\uFEFF" + lines.join("\r\n");
}
