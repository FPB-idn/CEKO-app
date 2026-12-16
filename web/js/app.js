import {
  DEFAULT_TURSO_ENDPOINT_URL,
  TursoClient,
  USERNAME_REGEX,
  sanitizeExternalUrl
} from "./tursoClient.js";
import {
  exportInspectionReportCsv,
  formatTodayUploadDate,
  parseCustomersCsv
} from "./csvUtils.js";
import {
  calculateKwhComparison,
  calculatePulseDeviation,
  formatDeviationSummary,
  parseLocaleNumber
} from "./kwhDeviation.js";

const PAGE_SIZE = 50;
const AUTO_SYNC_INTERVAL_MS = 15_000;
const ONLINE_WINDOW_MS = 3 * 60 * 1000;

// Active session credentials stay strictly in JS memory (never localStorage/sessionStorage).
const appState = {
  client: null,
  currentAdmin: null,
  endpointUrl: DEFAULT_TURSO_ENDPOINT_URL,
  customers: [],
  customerMap: new Map(),
  users: [],
  notifications: [],
  maxUpdatedAtMs: 0,
  lastSyncAtMs: 0,
  currentPage: 1,
  activeTab: "to",
  pendingCsvCustomers: [],
  syncTimerId: null,
  isSyncing: false,
  serverProxyAvailable: false,
  useManualCredentials: false,
  map: null,
  mapLayer: null
};

const els = {
  loginView: document.getElementById("login-view"),
  dashboardView: document.getElementById("dashboard-view"),
  loginForm: document.getElementById("login-form"),
  serverAutoBanner: document.getElementById("server-auto-banner"),
  manualSqlSection: document.getElementById("manual-sql-section"),
  toggleManualSql: document.getElementById("toggle-manual-sql"),
  loginEndpoint: document.getElementById("login-endpoint"),
  loginToken: document.getElementById("login-token"),
  loginUsername: document.getElementById("login-username"),
  loginPassword: document.getElementById("login-password"),
  loginError: document.getElementById("login-error"),
  loginSubmitBtn: document.getElementById("login-submit-btn"),
  toggleTokenVis: document.getElementById("toggle-token-vis"),
  togglePassVis: document.getElementById("toggle-pass-vis"),

  syncStatusLine: document.getElementById("sync-status-line"),
  adminIdentityBadge: document.getElementById("admin-identity-badge"),
  btnSyncNow: document.getElementById("btn-sync-now"),
  btnLogout: document.getElementById("btn-logout"),

  kpiTotalTo: document.getElementById("kpi-total-to"),
  kpiDoneTo: document.getElementById("kpi-done-to"),
  kpiProgressPct: document.getElementById("kpi-progress-pct"),
  kpiPendingTo: document.getElementById("kpi-pending-to"),
  kpiUsersOnline: document.getElementById("kpi-users-online"),

  toSearch: document.getElementById("to-search"),
  toStatusFilter: document.getElementById("to-status-filter"),
  toDlpdFilter: document.getElementById("to-dlpd-filter"),
  toFilterSummary: document.getElementById("to-filter-summary"),
  toPageLabel: document.getElementById("to-page-label"),
  btnPagePrev: document.getElementById("btn-page-prev"),
  btnPageNext: document.getElementById("btn-page-next"),
  toTableBody: document.getElementById("to-table-body"),
  btnAddTo: document.getElementById("btn-add-to"),
  btnExportCsv: document.getElementById("btn-export-csv"),

  btnFitMap: document.getElementById("btn-fit-map"),
  mapContainer: document.getElementById("map-container"),

  csvFileInput: document.getElementById("csv-file-input"),
  csvKeepInspections: document.getElementById("csv-keep-inspections"),
  csvPreviewBox: document.getElementById("csv-preview-box"),
  csvPreviewSummary: document.getElementById("csv-preview-summary"),
  csvPreviewBody: document.getElementById("csv-preview-body"),
  csvUploadProgressWrap: document.getElementById("csv-upload-progress-wrap"),
  csvUploadProgressBar: document.getElementById("csv-upload-progress-bar"),
  csvUploadProgressText: document.getElementById("csv-upload-progress-text"),
  btnStartCsvUpload: document.getElementById("btn-start-csv-upload"),
  btnClearCsvPreview: document.getElementById("btn-clear-csv-preview"),

  usersTableBody: document.getElementById("users-table-body"),
  btnAddUser: document.getElementById("btn-add-user"),
  adminNotificationsList: document.getElementById("admin-notifications-list"),

  modalTo: document.getElementById("modal-to"),
  modalToTitle: document.getElementById("modal-to-title"),
  formTo: document.getElementById("form-to"),
  closeModalTo: document.getElementById("close-modal-to"),
  cancelModalTo: document.getElementById("cancel-modal-to"),

  modalUser: document.getElementById("modal-user"),
  modalUserTitle: document.getElementById("modal-user-title"),
  formUser: document.getElementById("form-user"),
  closeModalUser: document.getElementById("close-modal-user"),
  cancelModalUser: document.getElementById("cancel-modal-user"),

  toast: document.getElementById("toast")
};

function el(tag, props = {}, children = []) {
  const node = document.createElement(tag);
  if (props.className) node.className = props.className;
  if (props.text !== undefined) node.textContent = String(props.text);
  if (props.type) node.type = props.type;
  if (props.href) node.href = props.href;
  if (props.target) node.target = props.target;
  if (props.rel) node.rel = props.rel;
  if (props.title) node.title = props.title;
  if (props.onClick) node.addEventListener("click", props.onClick);
  for (const child of children) {
    if (child) node.appendChild(child);
  }
  return node;
}

let toastTimer = null;
function showToast(message) {
  els.toast.textContent = String(message || "");
  els.toast.classList.remove("hidden");
  if (toastTimer) clearTimeout(toastTimer);
  toastTimer = setTimeout(() => {
    els.toast.classList.add("hidden");
  }, 4000);
}

function formatDateTime(ms) {
  if (!ms || ms <= 0) return "-";
  return new Date(ms).toLocaleString("id-ID", {
    dateStyle: "short",
    timeStyle: "short"
  });
}

function formatStatusInfo(status) {
  switch (status) {
    case "SUDAH_PERIKSA":
      return { label: "Sudah Periksa", cls: "pill-success", completed: true };
    case "TIDAK_KETEMU":
      return { label: "Tidak Ketemu", cls: "pill-warn", completed: true };
    case "ALASAN_LAIN":
      return { label: "Alasan Lain", cls: "pill-warn", completed: true };
    default:
      return { label: "Belum Diperiksa", cls: "pill-danger", completed: false };
  }
}

function rebuildCustomerIndex(list) {
  appState.customers = list;
  const map = new Map();
  for (const c of list) {
    map.set(c.id, c);
  }
  appState.customerMap = map;
}

function mergeCustomerUpdates(deltaList) {
  if (!deltaList || deltaList.length === 0) return;
  const map = new Map(appState.customerMap);
  for (const item of deltaList) {
    map.set(item.id, item);
  }
  const nextList = Array.from(map.values()).sort((a, b) => a.name.localeCompare(b.name, "id"));
  rebuildCustomerIndex(nextList);
}

function getFilteredCustomers() {
  const q = els.toSearch.value.trim().toLowerCase();
  const statusFilter = els.toStatusFilter.value;
  const dlpdFilter = els.toDlpdFilter.value;

  return appState.customers.filter((c) => {
    const info = formatStatusInfo(c.inspectionStatus);
    if (statusFilter === "BELUM_DIPERIKSA" && info.completed) return false;
    if (statusFilter === "COMPLETED" && !info.completed) return false;
    if (
      (statusFilter === "SUDAH_PERIKSA" ||
        statusFilter === "TIDAK_KETEMU" ||
        statusFilter === "ALASAN_LAIN") &&
      c.inspectionStatus !== statusFilter
    ) {
      return false;
    }

    const dlpd = c.kategoriDlpd || c.category || "Normal";
    if (dlpdFilter !== "ALL" && dlpd !== dlpdFilter) return false;

    if (!q) return true;
    const hay = [
      c.idPelanggan,
      c.name,
      c.address,
      c.gardu,
      c.tiang,
      c.kategoriDlpd,
      c.subDlpd,
      c.inspectedBy,
      c.tanggalUploadTo,
      c.terakhirDiperiksaEpm
    ]
      .join(" ")
      .toLowerCase();
    return hay.includes(q);
  });
}

function refreshDlpdDropdown() {
  const current = els.toDlpdFilter.value;
  const set = new Set();
  for (const c of appState.customers) {
    const val = (c.kategoriDlpd || c.category || "Normal").trim();
    if (val) set.add(val);
  }
  const sorted = Array.from(set).sort((a, b) => a.localeCompare(b, "id"));
  els.toDlpdFilter.replaceChildren(el("option", { text: "Semua Kategori DLPD" }));
  els.toDlpdFilter.firstChild.value = "ALL";
  for (const item of sorted) {
    const opt = el("option", { text: item });
    opt.value = item;
    els.toDlpdFilter.appendChild(opt);
  }
  els.toDlpdFilter.value = set.has(current) ? current : "ALL";
}

function renderKpis() {
  const total = appState.customers.length;
  const done = appState.customers.filter((c) => formatStatusInfo(c.inspectionStatus).completed).length;
  const pending = Math.max(0, total - done);
  const pct = total > 0 ? ((done * 100) / total).toFixed(1) : "0";

  const nowMs = Date.now();
  const activeUsers = appState.users.filter((u) => u.isActive);
  const onlineUsers = activeUsers.filter(
    (u) => u.uid === appState.currentAdmin?.uid || (u.lastSeenMs > 0 && nowMs - u.lastSeenMs <= ONLINE_WINDOW_MS)
  );

  els.kpiTotalTo.textContent = total.toLocaleString("id-ID");
  els.kpiDoneTo.textContent = done.toLocaleString("id-ID");
  els.kpiProgressPct.textContent = `${pct}% selesai`;
  els.kpiPendingTo.textContent = pending.toLocaleString("id-ID");
  els.kpiUsersOnline.textContent = `${activeUsers.length} / ${onlineUsers.length}`;
}

function renderToTable() {
  const filtered = getFilteredCustomers();
  const totalPages = Math.max(1, Math.ceil(filtered.length / PAGE_SIZE));
  if (appState.currentPage > totalPages) appState.currentPage = totalPages;
  if (appState.currentPage < 1) appState.currentPage = 1;

  const startIdx = (appState.currentPage - 1) * PAGE_SIZE;
  const slice = filtered.slice(startIdx, startIdx + PAGE_SIZE);

  els.toFilterSummary.textContent = `Menampilkan ${slice.length} dari ${filtered.length.toLocaleString("id-ID")} TO`;
  els.toPageLabel.textContent = `Halaman ${appState.currentPage} / ${totalPages}`;
  els.btnPagePrev.disabled = appState.currentPage <= 1;
  els.btnPageNext.disabled = appState.currentPage >= totalPages;

  const fragment = document.createDocumentFragment();
  if (slice.length === 0) {
    const tr = el("tr", {}, [
      el("td", {
        text: "Tidak ada data TO sesuai filter pencarian.",
        className: "muted"
      })
    ]);
    tr.firstChild.colSpan = 6;
    fragment.appendChild(tr);
  } else {
    for (const c of slice) {
      const statusInfo = formatStatusInfo(c.inspectionStatus);
      const idpelTitle = c.idPelanggan ? `${c.idPelanggan} - ${c.name}` : c.name;
      const dlpdSummary = [c.kategoriDlpd || c.category || "Normal", c.subDlpd].filter(Boolean).join(" - ");
      const epmDate = c.terakhirDiperiksaEpm || c.tanggalTerakhirDiperiksa || "BELUM PERIKSA";
      const uploadDate = c.tanggalUploadTo || "Belum tercatat";

      const col1 = el("td", {}, [
        el("div", { className: "cell-title", text: idpelTitle }),
        el("div", { className: "cell-sub", text: c.address || "Alamat belum tercatat" }),
        c.no ? el("div", { className: "cell-sub", text: `No Urut: ${c.no}` }) : null
      ]);

      const tarifDaya = [c.tarif, c.daya ? `${c.daya} VA` : ""].filter(Boolean).join(" / ") || "-";
      const garduTiang = [c.gardu ? `Gardu: ${c.gardu}` : "", c.tiang ? `Tiang: ${c.tiang}` : ""]
        .filter(Boolean)
        .join(" • ") || "-";
      const col2 = el("td", {}, [
        el("div", { className: "cell-title", text: tarifDaya }),
        el("div", { className: "cell-sub", text: garduTiang })
      ]);

      const col3 = el("td", {}, [
        el("div", { className: "cell-title", text: dlpdSummary }),
        el("div", { className: "cell-sub", text: `Upload TO: ${uploadDate}` }),
        el("div", { className: "cell-sub", text: `Terakhir Periksa: ${epmDate} (data diambil dari EPM)` })
      ]);

      const col4 = el("td", {}, [
        el("span", { className: `pill ${statusInfo.cls}`, text: statusInfo.label }),
        c.inspectedBy ? el("div", { className: "cell-sub", text: `Petugas: ${c.inspectedBy}` }) : null,
        c.inspectedAtMs > 0 ? el("div", { className: "cell-sub", text: formatDateTime(c.inspectedAtMs) }) : null,
        c.inspectionReason ? el("div", { className: "cell-sub", text: `Catatan: ${c.inspectionReason}` }) : null
      ]);

      const hasCoord = c.latitude !== null && c.longitude !== null;
      const safeMapsHref = hasCoord
        ? `https://www.google.com/maps/search/?api=1&query=${encodeURIComponent(`${c.latitude},${c.longitude}`)}`
        : sanitizeExternalUrl(c.mapsUrl);
      const safePhoto = sanitizeExternalUrl(c.inspectionPhotoUrl || c.housePhotoUrl, { allowDataImage: true });

      const col5 = el("td", {}, [
        hasCoord
          ? el("div", { className: "cell-sub", text: `${c.latitude.toFixed(6)}, ${c.longitude.toFixed(6)}` })
          : el("div", { className: "cell-sub", text: "Tanpa koordinat" }),
        safeMapsHref
          ? el("a", {
              href: safeMapsHref,
              target: "_blank",
              rel: "noopener noreferrer",
              className: "cell-sub",
              text: "Buka Google Maps ↗"
            })
          : null,
        safePhoto
          ? el("div", {}, [
              el("a", {
                href: safePhoto,
                target: "_blank",
                rel: "noopener noreferrer",
                className: "cell-sub",
                text: "Lihat Foto Pemeriksaan ↗"
              })
            ])
          : null
      ]);

      const col6 = el("td", {}, [
        el("div", { className: "toolbar-actions" }, [
          el("button", {
            type: "button",
            className: "btn btn-secondary btn-sm",
            text: "Edit",
            onClick: () => openToModal(c)
          }),
          el("button", {
            type: "button",
            className: "btn btn-danger-outline btn-sm",
            text: "Hapus",
            onClick: () => handleDeleteCustomer(c)
          })
        ])
      ]);

      fragment.appendChild(el("tr", {}, [col1, col2, col3, col4, col5, col6]));
    }
  }
  els.toTableBody.replaceChildren(fragment);
}

function renderUsersAndNotifications() {
  const countsByInspector = new Map();
  for (const c of appState.customers) {
    if (c.inspectedBy) {
      const key = c.inspectedBy.trim().toLowerCase();
      countsByInspector.set(key, (countsByInspector.get(key) || 0) + 1);
    }
  }

  const nowMs = Date.now();
  const frag = document.createDocumentFragment();
  if (appState.users.length === 0) {
    const tr = el("tr", {}, [el("td", { text: "Belum ada akun petugas.", className: "muted" })]);
    tr.firstChild.colSpan = 4;
    frag.appendChild(tr);
  } else {
    for (const u of appState.users) {
      const isOnline =
        u.uid === appState.currentAdmin?.uid || (u.lastSeenMs > 0 && nowMs - u.lastSeenMs <= ONLINE_WINDOW_MS);
      const inspectedCount =
        (countsByInspector.get(u.fullName.trim().toLowerCase()) || 0) +
        (countsByInspector.get(u.username.trim().toLowerCase()) || 0);

      const col1 = el("td", {}, [
        el("div", { className: "cell-title", text: u.fullName }),
        el("div", { className: "cell-sub", text: `@${u.username}` })
      ]);

      const col2 = el("td", {}, [
        el("div", { className: "toolbar-actions" }, [
          el("span", {
            className: `pill ${u.role === "ADMIN" ? "pill-accent" : "pill-neutral"}`,
            text: u.role === "ADMIN" ? "ADMIN" : "PETUGAS"
          }),
          el("span", {
            className: `pill ${u.isActive ? "pill-success" : "pill-danger"}`,
            text: u.isActive ? "Aktif" : "Nonaktif"
          }),
          isOnline ? el("span", { className: "pill pill-success", text: "Online" }) : null
        ])
      ]);

      const col3 = el("td", {}, [
        el("div", { className: "cell-sub", text: `${inspectedCount} TO diperiksa` }),
        u.latitude !== null && u.longitude !== null
          ? el("div", { className: "cell-sub", text: `GPS: ${u.latitude.toFixed(5)}, ${u.longitude.toFixed(5)}` })
          : el("div", { className: "cell-sub", text: `Terakhir aktif: ${formatDateTime(u.lastSeenMs)}` })
      ]);

      const isSelf = u.uid === appState.currentAdmin?.uid;
      const col4 = el("td", {}, [
        el("div", { className: "toolbar-actions" }, [
          el("button", {
            type: "button",
            className: "btn btn-secondary btn-sm",
            text: "Edit / Password",
            onClick: () => openUserModal(u)
          }),
          !isSelf
            ? el("button", {
                type: "button",
                className: "btn btn-danger-outline btn-sm",
                text: "Hapus",
                onClick: () => handleDeleteUser(u)
              })
            : null
        ])
      ]);

      frag.appendChild(el("tr", {}, [col1, col2, col3, col4]));
    }
  }
  els.usersTableBody.replaceChildren(frag);

  const notifFrag = document.createDocumentFragment();
  if (appState.notifications.length === 0) {
    notifFrag.appendChild(el("div", { className: "muted", text: "Belum ada aktivitas pemeriksaan terbaru." }));
  } else {
    for (const n of appState.notifications) {
      const box = el("div", { className: "notif-item" }, [
        el("div", { className: "notif-head" }, [
          el("span", { text: `${n.actorName} • ${n.statusLabel}` }),
          el("span", { className: "muted", text: formatDateTime(n.createdAtMs) })
        ]),
        el("div", {
          className: "cell-sub",
          text: `${n.idPelanggan ? `${n.idPelanggan} - ` : ""}${n.customerName}`
        }),
        n.reason ? el("div", { className: "cell-sub", text: `Alasan: ${n.reason}` }) : null
      ]);
      notifFrag.appendChild(box);
    }
  }
  els.adminNotificationsList.replaceChildren(notifFrag);
}

function renderMap() {
  if (appState.activeTab !== "map") return;
  if (typeof globalThis.L === "undefined") {
    els.mapContainer.textContent = "Peta Leaflet tidak tersedia saat offline atau CDN diblokir.";
    return;
  }
  const L = globalThis.L;
  if (!appState.map) {
    appState.map = L.map(els.mapContainer).setView([-6.78, 106.78], 12);
    const googleStreets = L.tileLayer("https://mt{s}.google.com/vt/lyrs=m&hl=id&x={x}&y={y}&z={z}", {
      subdomains: ["0", "1", "2", "3"],
      maxZoom: 20,
      attribution: "&copy; Google Maps"
    });
    const googleHybrid = L.tileLayer("https://mt{s}.google.com/vt/lyrs=y&hl=id&x={x}&y={y}&z={z}", {
      subdomains: ["0", "1", "2", "3"],
      maxZoom: 20,
      attribution: "&copy; Google Maps Satellite"
    });
    const cartoVoyager = L.tileLayer("https://{s}.basemaps.cartocdn.com/rastertiles/voyager/{z}/{x}/{y}{r}.png", {
      subdomains: "abcd",
      maxZoom: 20,
      attribution: "&copy; OpenStreetMap &copy; CARTO"
    });

    googleStreets.addTo(appState.map);
    L.control.layers(
      {
        "Google Maps (Jalan)": googleStreets,
        "Google Satelit (Hybrid)": googleHybrid,
        "Peta Ringan (Carto)": cartoVoyager
      },
      {},
      { position: "topright" }
    ).addTo(appState.map);
    appState.mapLayer = L.layerGroup().addTo(appState.map);
  }
  setTimeout(() => appState.map?.invalidateSize(), 50);

  appState.mapLayer.clearLayers();
  const bounds = [];

  const filtered = getFilteredCustomers().filter((c) => c.latitude !== null && c.longitude !== null);
  const capped = filtered.slice(0, 1500);

  for (const c of capped) {
    const info = formatStatusInfo(c.inspectionStatus);
    const color =
      c.inspectionStatus === "SUDAH_PERIKSA"
        ? "#16a34a"
        : info.completed
          ? "#d97706"
          : "#dc2626";

    const marker = L.circleMarker([c.latitude, c.longitude], {
      radius: 7,
      color: "#ffffff",
      weight: 1.5,
      fillColor: color,
      fillOpacity: 0.92
    });

    const popupRoot = el("div", {}, [
      el("strong", { text: c.idPelanggan ? `${c.idPelanggan} - ${c.name}` : c.name }),
      el("div", { className: "cell-sub", text: `${c.kategoriDlpd || "Normal"} ${c.subDlpd ? `- ${c.subDlpd}` : ""}` }),
      el("div", { className: "cell-sub", text: `Status: ${info.label}` }),
      el("div", {
        className: "cell-sub",
        text: `Upload: ${c.tanggalUploadTo || "-"} • EPM: ${c.terakhirDiperiksaEpm || "BELUM PERIKSA"}`
      }),
      el("div", { style: "margin-top:6px;" }, [
        el("button", {
          type: "button",
          className: "btn btn-primary btn-sm",
          text: "Edit TO Ini",
          onClick: () => openToModal(c)
        })
      ])
    ]);
    marker.bindPopup(popupRoot);
    marker.addTo(appState.mapLayer);
    bounds.push([c.latitude, c.longitude]);
  }

  const nowMs = Date.now();
  for (const u of appState.users) {
    if (u.latitude === null || u.longitude === null) continue;
    const isOnline = u.lastSeenMs > 0 && nowMs - u.lastSeenMs <= ONLINE_WINDOW_MS;
    if (!isOnline) continue;
    const marker = L.circleMarker([u.latitude, u.longitude], {
      radius: 9,
      color: "#ffffff",
      weight: 2,
      fillColor: "#2563eb",
      fillOpacity: 1
    });
    const popupUser = el("div", {}, [
      el("strong", { text: `Petugas Online: ${u.fullName}` }),
      el("div", { className: "cell-sub", text: `@${u.username}` })
    ]);
    marker.bindPopup(popupUser);
    marker.addTo(appState.mapLayer);
    bounds.push([u.latitude, u.longitude]);
  }

  if (bounds.length > 0) {
    appState.map.fitBounds(bounds, { padding: [28, 28], maxZoom: 15 });
  }
}

function renderAllViews() {
  renderKpis();
  refreshDlpdDropdown();
  renderToTable();
  renderUsersAndNotifications();
  renderMap();
  const lastSyncStr = appState.lastSyncAtMs > 0 ? formatDateTime(appState.lastSyncAtMs) : "-";
  els.syncStatusLine.textContent =
    `Tersinkron ke Turso • ${appState.customers.length.toLocaleString("id-ID")} TO • Terakhir sync ${lastSyncStr}`;
}

async function performFullOrDeltaSync(forceFull = false) {
  if (!appState.client || !appState.currentAdmin || appState.isSyncing) return;
  appState.isSyncing = true;
  els.btnSyncNow.disabled = true;

  try {
    const [{ users, meta }, notifications] = await Promise.all([
      appState.client.fetchUsersAndCustomerMeta(),
      appState.client.fetchAdminNotifications(40).catch(() => appState.notifications)
    ]);
    appState.users = users;
    appState.notifications = notifications;

    // Keep current admin verified active
    const self = users.find((u) => u.uid === appState.currentAdmin.uid);
    if (self && (!self.isActive || self.role !== "ADMIN")) {
      logoutSession("Sesi berakhir: Akun Admin telah dinonaktifkan atau role diubah.");
      return;
    }

    const needFull =
      forceFull ||
      appState.customers.length === 0 ||
      meta.totalCount < appState.customers.length;

    if (needFull) {
      els.syncStatusLine.textContent = `Mengunduh ${meta.totalCount.toLocaleString("id-ID")} data TO dari Turso…`;
      const res = await appState.client.fetchAllCustomersParallel(meta.totalCount, (done, total) => {
        els.syncStatusLine.textContent = `Mengunduh data TO dari Turso: ${done.toLocaleString("id-ID")} / ${total.toLocaleString("id-ID")}…`;
      });
      res.customers.sort((a, b) => a.name.localeCompare(b.name, "id"));
      rebuildCustomerIndex(res.customers);
      appState.maxUpdatedAtMs = Math.max(meta.maxUpdatedAtMs, res.maxUpdatedAtMs);
    } else if (meta.maxUpdatedAtMs > appState.maxUpdatedAtMs) {
      const delta = await appState.client.fetchModifiedCustomersSince(appState.maxUpdatedAtMs);
      mergeCustomerUpdates(delta.customers);
      appState.maxUpdatedAtMs = Math.max(appState.maxUpdatedAtMs, delta.maxUpdatedAtMs, meta.maxUpdatedAtMs);
    }

    appState.lastSyncAtMs = Date.now();
    renderAllViews();
  } catch (err) {
    showToast(err.message || "Gagal sinkronisasi Turso.");
  } finally {
    appState.isSyncing = false;
    els.btnSyncNow.disabled = false;
  }
}

function startAutoSyncLoop() {
  if (appState.syncTimerId) clearInterval(appState.syncTimerId);
  appState.syncTimerId = setInterval(() => {
    if (!appState.client || !appState.currentAdmin) return;
    appState.client.touchAdminPresence(appState.currentAdmin.uid).catch(() => {});
    performFullOrDeltaSync(false);
  }, AUTO_SYNC_INTERVAL_MS);
}

function logoutSession(reason = "") {
  if (appState.syncTimerId) {
    clearInterval(appState.syncTimerId);
    appState.syncTimerId = null;
  }
  appState.client = null;
  appState.currentAdmin = null;
  rebuildCustomerIndex([]);
  appState.users = [];
  appState.notifications = [];
  appState.maxUpdatedAtMs = 0;
  appState.lastSyncAtMs = 0;
  els.loginToken.value = "";
  els.loginPassword.value = "";
  els.dashboardView.classList.add("hidden");
  els.loginView.classList.remove("hidden");
  if (reason) {
    els.loginError.textContent = reason;
    els.loginError.classList.remove("hidden");
  }
}

// Modal TO handlers
function openToModal(customer = null) {
  const isNew = !customer;
  els.modalToTitle.textContent = isNew ? "Tambah TO Baru" : `Edit TO • ${customer.idPelanggan || customer.name}`;
  document.getElementById("to-field-id").value = customer?.id || "";
  document.getElementById("to-field-no").value = customer?.no || "";
  document.getElementById("to-field-idpel").value = customer?.idPelanggan || "";
  document.getElementById("to-field-nama").value = customer?.name || "";
  document.getElementById("to-field-alamat").value = customer?.address || "";
  document.getElementById("to-field-tarif").value = customer?.tarif || "";
  document.getElementById("to-field-daya").value = customer?.daya || "";
  document.getElementById("to-field-gardu").value = customer?.gardu || "";
  document.getElementById("to-field-tiang").value = customer?.tiang || "";
  document.getElementById("to-field-dlpd").value = customer?.kategoriDlpd || "Normal";
  document.getElementById("to-field-subdlpd").value = customer?.subDlpd || "";
  document.getElementById("to-field-upload-to").value = customer?.tanggalUploadTo || (isNew ? formatTodayUploadDate() : "");
  document.getElementById("to-field-epm").value = customer?.terakhirDiperiksaEpm || customer?.tanggalTerakhirDiperiksa || "";
  document.getElementById("to-field-lat").value = customer?.latitude ?? "";
  document.getElementById("to-field-lng").value = customer?.longitude ?? "";
  document.getElementById("to-field-status").value = customer?.inspectionStatus || "";
  document.getElementById("to-field-inspected-by").value = customer?.inspectedBy || "";
  document.getElementById("to-field-reason").value = customer?.inspectionReason || "";
  document.getElementById("to-field-notes").value = customer?.notes || "";
  document.getElementById("to-field-gps-corrected").checked = Boolean(customer?.gpsCorrected);
  els.modalTo.classList.remove("hidden");
}

function closeToModal() {
  els.modalTo.classList.add("hidden");
}

async function handleSaveTo(event) {
  event.preventDefault();
  if (!appState.client) return;
  const saveBtn = document.getElementById("save-modal-to");
  saveBtn.disabled = true;

  try {
    const rawId = document.getElementById("to-field-id").value.trim();
    const idPel = document.getElementById("to-field-idpel").value.trim().replace(/\s+/g, "");
    const existing = rawId ? appState.customerMap.get(rawId) : null;
    const status = document.getElementById("to-field-status").value;
    const inspector = document.getElementById("to-field-inspected-by").value.trim();
    const latRaw = document.getElementById("to-field-lat").value.trim();
    const lngRaw = document.getElementById("to-field-lng").value.trim();
    const lat = latRaw === "" ? null : Number(latRaw);
    const lng = lngRaw === "" ? null : Number(lngRaw);

    if ((lat !== null && (!Number.isFinite(lat) || lat < -90 || lat > 90)) ||
        (lng !== null && (!Number.isFinite(lng) || lng < -180 || lng > 180))) {
      throw new Error("Koordinat Latitude/Longitude tidak valid.");
    }

    const nowMs = Date.now();
    const customer = {
      ...(existing || {}),
      id: rawId || (idPel ? `idpel-${idPel}` : `to-${crypto.randomUUID().slice(0, 8)}`),
      no: document.getElementById("to-field-no").value.trim(),
      idPelanggan: idPel,
      name: document.getElementById("to-field-nama").value.trim(),
      address: document.getElementById("to-field-alamat").value.trim(),
      tarif: document.getElementById("to-field-tarif").value.trim(),
      daya: document.getElementById("to-field-daya").value.trim(),
      gardu: document.getElementById("to-field-gardu").value.trim(),
      tiang: document.getElementById("to-field-tiang").value.trim(),
      phone: existing?.phone || "",
      email: existing?.email || "",
      kategoriDlpd: document.getElementById("to-field-dlpd").value.trim() || "Normal",
      category: document.getElementById("to-field-dlpd").value.trim() || "Normal",
      subDlpd: document.getElementById("to-field-subdlpd").value.trim(),
      tanggalUploadTo: document.getElementById("to-field-upload-to").value.trim() || formatTodayUploadDate(),
      terakhirDiperiksaEpm: document.getElementById("to-field-epm").value.trim(),
      tanggalTerakhirDiperiksa: document.getElementById("to-field-epm").value.trim() || existing?.tanggalTerakhirDiperiksa || "",
      latitude: lat,
      longitude: lng,
      mapsUrl: existing?.mapsUrl || "",
      housePhotoUrl: existing?.housePhotoUrl || "",
      notes: document.getElementById("to-field-notes").value.trim(),
      inspectionStatus: status,
      inspectionReason: document.getElementById("to-field-reason").value.trim(),
      inspectedBy: status ? (inspector || appState.currentAdmin.fullName) : "",
      inspectedAtMs: status ? (existing?.inspectedAtMs || nowMs) : 0,
      inspectionPhotoUrl: existing?.inspectionPhotoUrl || "",
      inspectionPhotoTimestampMs: existing?.inspectionPhotoTimestampMs || 0,
      inspectionPhotoLat: existing?.inspectionPhotoLat ?? null,
      inspectionPhotoLng: existing?.inspectionPhotoLng ?? null,
      gpsCorrected: document.getElementById("to-field-gps-corrected").checked,
      updatedAtMs: nowMs
    };

    const meta = await appState.client.upsertCustomer(customer);
    customer.updatedAtMs = meta.maxUpdatedAtMs;
    mergeCustomerUpdates([customer]);
    appState.maxUpdatedAtMs = Math.max(appState.maxUpdatedAtMs, meta.maxUpdatedAtMs);
    closeToModal();
    renderAllViews();
    showToast(`Data TO ${customer.idPelanggan || customer.name} tersimpan & tersinkron ke mobile.`);
  } catch (err) {
    showToast(err.message || "Gagal menyimpan data TO.");
  } finally {
    saveBtn.disabled = false;
  }
}

async function handleDeleteCustomer(customer) {
  if (!appState.client) return;
  const ok = globalThis.confirm(`Hapus TO "${customer.idPelanggan} - ${customer.name}" dari database Turso?`);
  if (!ok) return;
  try {
    await appState.client.deleteCustomer(customer.id);
    rebuildCustomerIndex(appState.customers.filter((c) => c.id !== customer.id));
    renderAllViews();
    showToast(`TO ${customer.idPelanggan || customer.name} dihapus dari database Turso.`);
  } catch (err) {
    showToast(err.message || "Gagal menghapus TO.");
  }
}

// Modal User handlers
function openUserModal(user = null) {
  const isNew = !user;
  els.modalUserTitle.textContent = isNew ? "Entri Petugas Baru" : `Edit Akun • @${user.username}`;
  document.getElementById("user-field-uid").value = user?.uid || "";
  document.getElementById("user-field-created").value = user?.createdAtMs || "";
  document.getElementById("user-field-fullname").value = user?.fullName || "";
  document.getElementById("user-field-username").value = user?.username || "";
  document.getElementById("user-field-password").value = "";
  document.getElementById("user-field-password").required = isNew;
  document.getElementById("user-password-hint").textContent = isNew
    ? "(wajib, min. 6 karakter)"
    : "(kosongkan jika tidak ganti password)";
  document.getElementById("user-field-role").value = user?.role || "VIEWER";
  document.getElementById("user-field-active").value = user?.isActive === false ? "0" : "1";
  els.modalUser.classList.remove("hidden");
}

function closeUserModal() {
  els.modalUser.classList.add("hidden");
}

async function handleSaveUser(event) {
  event.preventDefault();
  if (!appState.client) return;
  const btn = document.getElementById("save-modal-user");
  btn.disabled = true;

  try {
    const uid = document.getElementById("user-field-uid").value.trim();
    const createdAtMs = Number(document.getElementById("user-field-created").value) || 0;
    const fullName = document.getElementById("user-field-fullname").value.trim();
    const username = document.getElementById("user-field-username").value.trim().toLowerCase();
    const rawPassword = document.getElementById("user-field-password").value;
    const role = document.getElementById("user-field-role").value;
    const isActive = document.getElementById("user-field-active").value === "1";

    if (!USERNAME_REGEX.test(username)) {
      throw new Error("Username minimal 3 karakter (huruf, angka, titik, atau garis bawah tanpa spasi).");
    }
    if (!uid && rawPassword.length < 6) {
      throw new Error("Password user baru minimal 6 karakter.");
    }
    if (uid && rawPassword.length > 0 && rawPassword.length < 6) {
      throw new Error("Password baru minimal 6 karakter.");
    }
    const duplicate = appState.users.find((u) => u.username.toLowerCase() === username && u.uid !== uid);
    if (duplicate) {
      throw new Error(`Username @${username} sudah digunakan.`);
    }
    if (uid && uid === appState.currentAdmin?.uid && (!isActive || role !== "ADMIN")) {
      throw new Error("Anda tidak dapat menonaktifkan atau menurunkan role akun Anda sendiri.");
    }

    await appState.client.upsertUser({
      uid: uid || undefined,
      fullName,
      username,
      rawPassword,
      role,
      isActive,
      grantedByUid: appState.currentAdmin?.uid,
      createdAtMs
    });

    await performFullOrDeltaSync(false);
    closeUserModal();
    showToast(`Akun petugas @${username} tersimpan ke Turso & siap login di app mobile.`);
  } catch (err) {
    showToast(err.message || "Gagal menyimpan akun petugas.");
  } finally {
    btn.disabled = false;
  }
}

async function handleDeleteUser(user) {
  if (!appState.client) return;
  if (user.uid === appState.currentAdmin?.uid) {
    showToast("Akun sendiri tidak dapat dihapus.");
    return;
  }
  const ok = globalThis.confirm(`Hapus akun "@${user.username}" (${user.fullName}) dari database Turso?`);
  if (!ok) return;
  try {
    await appState.client.deleteUser(user.uid);
    await performFullOrDeltaSync(false);
    showToast(`Akun @${user.username} dihapus.`);
  } catch (err) {
    showToast(err.message || "Gagal menghapus akun.");
  }
}

// CSV Upload & Export
function handleCsvFileSelected(file) {
  if (!file) return;
  const reader = new FileReader();
  reader.onload = () => {
    try {
      const parsed = parseCustomersCsv(String(reader.result || ""));
      appState.pendingCsvCustomers = parsed.customers;
      els.csvPreviewSummary.textContent =
        `Terbaca ${parsed.diagnostics.totalRows.toLocaleString("id-ID")} baris TO (${parsed.diagnostics.mappedLocationsCount.toLocaleString("id-ID")} memiliki geotag valid).`;

      const frag = document.createDocumentFragment();
      parsed.customers.slice(0, 25).forEach((c, idx) => {
        frag.appendChild(
          el("tr", {}, [
            el("td", { text: c.no || String(idx + 1) }),
            el("td", { text: c.idPelanggan || "-" }),
            el("td", { text: c.name }),
            el("td", { text: [c.kategoriDlpd, c.subDlpd].filter(Boolean).join(" - ") }),
            el("td", { text: c.tanggalUploadTo }),
            el("td", { text: c.latitude !== null ? `${c.latitude.toFixed(5)}, ${c.longitude.toFixed(5)}` : "-" })
          ])
        );
      });
      els.csvPreviewBody.replaceChildren(frag);
      els.csvPreviewBox.classList.remove("hidden");
    } catch (err) {
      showToast(err.message || "File CSV tidak dapat dibaca.");
    }
  };
  reader.readAsText(file, "UTF-8");
}

async function handleUploadCsvToTurso() {
  if (!appState.client || appState.pendingCsvCustomers.length === 0) return;
  els.btnStartCsvUpload.disabled = true;
  els.csvUploadProgressWrap.classList.remove("hidden");

  try {
    const keepInspections = els.csvKeepInspections.checked;
    const existingByIdPel = new Map();
    for (const c of appState.customers) {
      if (c.idPelanggan) existingByIdPel.set(c.idPelanggan.trim(), c);
      existingByIdPel.set(c.id, c);
    }

    const mergedBatch = appState.pendingCsvCustomers.map((incoming) => {
      const prev = existingByIdPel.get(incoming.idPelanggan) || existingByIdPel.get(incoming.id);
      if (!prev) return incoming;
      if (!keepInspections) return { ...incoming, id: prev.id };
      return {
        ...incoming,
        id: prev.id,
        latitude: incoming.latitude ?? prev.latitude,
        longitude: incoming.longitude ?? prev.longitude,
        inspectionStatus: incoming.inspectionStatus || prev.inspectionStatus,
        inspectionReason: incoming.inspectionReason || prev.inspectionReason,
        inspectedBy: incoming.inspectedBy || prev.inspectedBy,
        inspectedAtMs: incoming.inspectedAtMs || prev.inspectedAtMs,
        inspectionPhotoUrl: incoming.inspectionPhotoUrl || prev.inspectionPhotoUrl,
        inspectionPhotoTimestampMs: incoming.inspectionPhotoTimestampMs || prev.inspectionPhotoTimestampMs,
        inspectionPhotoLat: incoming.inspectionPhotoLat ?? prev.inspectionPhotoLat,
        inspectionPhotoLng: incoming.inspectionPhotoLng ?? prev.inspectionPhotoLng,
        gpsCorrected: incoming.gpsCorrected || prev.gpsCorrected
      };
    });

    const meta = await appState.client.upsertCustomersBatch(mergedBatch, (done, total) => {
      const pct = Math.round((done * 100) / Math.max(1, total));
      els.csvUploadProgressBar.style.width = `${pct}%`;
      els.csvUploadProgressText.textContent = `Mengunggah & sinkron: ${done.toLocaleString("id-ID")} / ${total.toLocaleString("id-ID")} TO (${pct}%)`;
    });

    appState.pendingCsvCustomers = [];
    els.csvFileInput.value = "";
    els.csvPreviewBox.classList.add("hidden");
    els.csvUploadProgressWrap.classList.add("hidden");
    await performFullOrDeltaSync(true);
    showToast(`Berhasil mengunggah ${mergedBatch.length.toLocaleString("id-ID")} data TO (Total database: ${meta.totalCount.toLocaleString("id-ID")}).`);
  } catch (err) {
    showToast(err.message || "Gagal mengunggah CSV TO ke Turso.");
  } finally {
    els.btnStartCsvUpload.disabled = false;
  }
}

function handleExportCsv() {
  const csv = exportInspectionReportCsv(appState.customers);
  const blob = new Blob([csv], { type: "text/csv;charset=utf-8;" });
  const url = URL.createObjectURL(blob);
  const a = document.createElement("a");
  a.href = url;
  a.download = `rekap_to_topcer_${formatTodayUploadDate()}.csv`;
  document.body.appendChild(a);
  a.click();
  a.remove();
  URL.revokeObjectURL(url);
}

// Wire initial events
function updateLoginModeUi() {
  const autoMode = appState.serverProxyAvailable && !appState.useManualCredentials;
  els.serverAutoBanner.classList.toggle("hidden", !appState.serverProxyAvailable);
  els.manualSqlSection.classList.toggle("hidden", autoMode);
  els.loginEndpoint.required = !autoMode;
  els.loginToken.required = !autoMode;
  els.toggleManualSql.textContent = appState.useManualCredentials
    ? "Gunakan koneksi otomatis server"
    : "Gunakan koneksi manual";
}

function initApp() {
  els.loginEndpoint.value = DEFAULT_TURSO_ENDPOINT_URL;

  TursoClient.probeServerProxy().then((probe) => {
    if (probe.serverConfigured) {
      appState.serverProxyAvailable = true;
      appState.useManualCredentials = false;
      if (probe.endpointDisplay) {
        els.loginEndpoint.value = probe.endpointDisplay;
      }
      updateLoginModeUi();
    }
  });

  els.toggleManualSql.addEventListener("click", () => {
    appState.useManualCredentials = !appState.useManualCredentials;
    updateLoginModeUi();
  });

  els.toggleTokenVis.addEventListener("click", () => {
    const isPwd = els.loginToken.type === "password";
    els.loginToken.type = isPwd ? "text" : "password";
    els.toggleTokenVis.textContent = isPwd ? "Sembunyi" : "Lihat";
  });

  els.togglePassVis.addEventListener("click", () => {
    const isPwd = els.loginPassword.type === "password";
    els.loginPassword.type = isPwd ? "text" : "password";
    els.togglePassVis.textContent = isPwd ? "Sembunyi" : "Lihat";
  });

  els.loginForm.addEventListener("submit", async (e) => {
    e.preventDefault();
    els.loginError.classList.add("hidden");
    els.loginSubmitBtn.disabled = true;
    els.loginSubmitBtn.textContent = "Memverifikasi Admin & Menghubungkan Turso…";

    try {
      const username = els.loginUsername.value.trim();
      const password = els.loginPassword.value;
      const autoMode = appState.serverProxyAvailable && !appState.useManualCredentials;

      let client;
      let admin;
      let endpoint = els.loginEndpoint.value.trim();
      if (autoMode) {
        const res = await TursoClient.loginViaProxy(username, password);
        client = res.client;
        admin = res.admin;
      } else {
        const token = els.loginToken.value.trim();
        client = new TursoClient(endpoint, token);
        admin = await client.verifyAdminLogin(username, password);
      }

      appState.client = client;
      appState.currentAdmin = admin;
      appState.endpointUrl = endpoint;

      els.adminIdentityBadge.textContent = `Admin: ${admin.fullName} (@${admin.username})`;
      els.loginView.classList.add("hidden");
      els.dashboardView.classList.remove("hidden");

      await performFullOrDeltaSync(true);
      startAutoSyncLoop();
    } catch (err) {
      els.loginError.textContent = err.message || "Gagal login ke Web Admin TOPCER.";
      els.loginError.classList.remove("hidden");
    } finally {
      els.loginSubmitBtn.disabled = false;
      els.loginSubmitBtn.textContent = "Masuk sebagai Admin & Sinkron Turso";
    }
  });

  document.querySelectorAll(".tab-btn").forEach((btn) => {
    btn.addEventListener("click", () => {
      const target = btn.dataset.tab;
      appState.activeTab = target;
      document.querySelectorAll(".tab-btn").forEach((b) => b.classList.toggle("active", b === btn));
      document.querySelectorAll(".tab-panel").forEach((p) => {
        const show = p.id === `tab-${target}`;
        p.classList.toggle("hidden", !show);
        p.classList.toggle("active", show);
      });
      if (target === "map") renderMap();
    });
  });

  els.btnSyncNow.addEventListener("click", () => performFullOrDeltaSync(false));
  els.btnLogout.addEventListener("click", () => logoutSession());

  els.toSearch.addEventListener("input", () => {
    appState.currentPage = 1;
    renderToTable();
    if (appState.activeTab === "map") renderMap();
  });
  els.toStatusFilter.addEventListener("change", () => {
    appState.currentPage = 1;
    renderToTable();
    if (appState.activeTab === "map") renderMap();
  });
  els.toDlpdFilter.addEventListener("change", () => {
    appState.currentPage = 1;
    renderToTable();
    if (appState.activeTab === "map") renderMap();
  });

  els.btnPagePrev.addEventListener("click", () => {
    if (appState.currentPage > 1) {
      appState.currentPage--;
      renderToTable();
    }
  });
  els.btnPageNext.addEventListener("click", () => {
    appState.currentPage++;
    renderToTable();
  });

  els.btnAddTo.addEventListener("click", () => openToModal(null));
  els.btnExportCsv.addEventListener("click", handleExportCsv);
  els.btnFitMap.addEventListener("click", renderMap);

  els.closeModalTo.addEventListener("click", closeToModal);
  els.cancelModalTo.addEventListener("click", closeToModal);
  els.formTo.addEventListener("submit", handleSaveTo);

  els.btnAddUser.addEventListener("click", () => openUserModal(null));
  els.closeModalUser.addEventListener("click", closeUserModal);
  els.cancelModalUser.addEventListener("click", closeUserModal);
  els.formUser.addEventListener("submit", handleSaveUser);

  els.csvFileInput.addEventListener("change", (e) => {
    const file = e.target.files?.[0];
    if (file) handleCsvFileSelected(file);
  });
  els.btnStartCsvUpload.addEventListener("click", handleUploadCsvToTurso);
  els.btnClearCsvPreview.addEventListener("click", () => {
    appState.pendingCsvCustomers = [];
    els.csvFileInput.value = "";
    els.csvPreviewBox.classList.add("hidden");
  });

  setupWebKwhCalculator();
}

function setupWebKwhCalculator() {
  const byId = (id) => document.getElementById(id);
  const methodEl = byId("kwh-method");
  const phaseEl = byId("kwh-phase-mode");
  const phaseWrapEl = byId("kwh-phase-wrap");
  const classEl = byId("kwh-class");
  const pulseSecEl = byId("kwh-pulse-section");
  const compareSecEl = byId("kwh-compare-section");
  const fields1pEl = byId("kwh-1p-fields");
  const fields3pRstEl = byId("kwh-3p-rst-fields");
  const fields3pBalEl = byId("kwh-3p-bal-fields");
  const useCtEl = byId("kwh-use-ct");
  const ctFieldsEl = byId("kwh-ct-fields");
  const bannerEl = byId("kwh-result-banner");
  const copyBtn = byId("kwh-btn-copy");
  const resetBtn = byId("kwh-btn-reset");
  if (!methodEl || !bannerEl) return;

  let lastOkResult = null;

  const updateVisibilityAndCompute = () => {
    const method = methodEl.value;
    const phase = phaseEl.value;
    const isPulse = method === "PULSE";

    pulseSecEl.classList.toggle("hidden", !isPulse);
    phaseWrapEl.classList.toggle("hidden", !isPulse);
    compareSecEl.classList.toggle("hidden", isPulse);
    fields1pEl.classList.toggle("hidden", phase !== "1P");
    fields3pRstEl.classList.toggle("hidden", phase !== "3P_RST");
    fields3pBalEl.classList.toggle("hidden", phase !== "3P_BAL");
    ctFieldsEl.classList.toggle("hidden", !useCtEl.checked);

    const tolerance = parseLocaleNumber(classEl.value) ?? 1.0;

    if (isPulse) {
      const cosPhi = parseLocaleNumber(byId("kwh-cosphi").value);
      const meterConstant = parseLocaleNumber(byId("kwh-const").value);
      const pulses = parseLocaleNumber(byId("kwh-pulses").value);
      const seconds = parseLocaleNumber(byId("kwh-seconds").value);

      const hasPhaseInputs =
        phase === "1P"
          ? parseLocaleNumber(byId("kwh-v1").value) !== null &&
            parseLocaleNumber(byId("kwh-i1").value) !== null
          : phase === "3P_RST"
            ? parseLocaleNumber(byId("kwh-vr").value) !== null &&
              parseLocaleNumber(byId("kwh-vs").value) !== null &&
              parseLocaleNumber(byId("kwh-vt").value) !== null &&
              (parseLocaleNumber(byId("kwh-ir").value) !== null ||
                parseLocaleNumber(byId("kwh-is").value) !== null ||
                parseLocaleNumber(byId("kwh-it").value) !== null)
            : parseLocaleNumber(byId("kwh-vll").value) !== null &&
              parseLocaleNumber(byId("kwh-ibal").value) !== null;

      if (!hasPhaseInputs || seconds === null || pulses === null || meterConstant === null || cosPhi === null) {
        lastOkResult = null;
        bannerEl.className = "notice-banner info";
        bannerEl.textContent = "Lengkapi arus beban (I) dan waktu ukur (t) untuk melihat % deviasi error kWh meter.";
        return;
      }

      const res = calculatePulseDeviation({
        phaseMode: phase,
        v1: parseLocaleNumber(byId("kwh-v1").value) ?? 0,
        i1: parseLocaleNumber(byId("kwh-i1").value) ?? 0,
        vr: parseLocaleNumber(byId("kwh-vr").value) ?? 0,
        ir: parseLocaleNumber(byId("kwh-ir").value) ?? 0,
        vs: parseLocaleNumber(byId("kwh-vs").value) ?? 0,
        is: parseLocaleNumber(byId("kwh-is").value) ?? 0,
        vt: parseLocaleNumber(byId("kwh-vt").value) ?? 0,
        it: parseLocaleNumber(byId("kwh-it").value) ?? 0,
        vll: parseLocaleNumber(byId("kwh-vll").value) ?? 0,
        iBal: parseLocaleNumber(byId("kwh-ibal").value) ?? 0,
        cosPhi,
        meterConstant,
        pulses,
        seconds,
        useCtPt: useCtEl.checked,
        clampOnPrimary: true,
        ctPrimary: parseLocaleNumber(byId("kwh-ctp").value) ?? 0,
        ctSecondary: parseLocaleNumber(byId("kwh-cts").value) ?? 0,
        ptPrimary: parseLocaleNumber(byId("kwh-ptp").value) ?? 1,
        ptSecondary: parseLocaleNumber(byId("kwh-pts").value) ?? 1,
        tolerance
      });

      renderBanner(res);
    } else {
      const kwhMeter = parseLocaleNumber(byId("kwh-meter-val").value);
      const kwhReference = parseLocaleNumber(byId("kwh-ref-val").value);
      if (kwhMeter === null || kwhReference === null) {
        lastOkResult = null;
        bannerEl.className = "notice-banner info";
        bannerEl.textContent = "Masukkan kWh meter target dan kWh alat uji pembanding untuk melihat % deviasi.";
        return;
      }
      renderBanner(calculateKwhComparison({ kwhMeter, kwhReference, tolerance }));
    }
  };

  const renderBanner = (res) => {
    if (res.status !== "ok") {
      lastOkResult = null;
      bannerEl.className = "notice-banner error";
      bannerEl.textContent = res.message;
      return;
    }
    lastOkResult = res;
    const sign = res.deviationPercent > 0.0001 ? "+" : "";
    const bannerKind = res.verdict.code === "NORMAL" ? "success" : "error";
    bannerEl.className = `notice-banner ${bannerKind}`;
    bannerEl.textContent = "";
    const titleStrong = el("strong", {
      text: `Deviasi: ${sign}${res.deviationPercent.toFixed(2)}% • ${res.verdict.title}`
    });
    const detailText =
      res.method === "PULSE"
        ? ` | P_meter = ${res.meterPowerKw.toFixed(3)} kW vs P_ukur = ${res.referencePowerKw.toFixed(3)} kW`
        : ` | Meter = ${res.kwhMeter.toFixed(3)} kWh vs Standar = ${res.kwhReference.toFixed(3)} kWh`;
    const factorText = res.correctionFactor !== null ? ` | Faktor Koreksi: ${res.correctionFactor.toFixed(4)}x` : "";
    bannerEl.appendChild(titleStrong);
    bannerEl.appendChild(document.createTextNode(detailText + factorText));
  };

  const inputIds = [
    "kwh-method",
    "kwh-phase-mode",
    "kwh-class",
    "kwh-v1",
    "kwh-i1",
    "kwh-vr",
    "kwh-vs",
    "kwh-vt",
    "kwh-ir",
    "kwh-is",
    "kwh-it",
    "kwh-vll",
    "kwh-ibal",
    "kwh-cosphi",
    "kwh-const",
    "kwh-pulses",
    "kwh-seconds",
    "kwh-use-ct",
    "kwh-ctp",
    "kwh-cts",
    "kwh-ptp",
    "kwh-pts",
    "kwh-meter-val",
    "kwh-ref-val"
  ];
  for (const id of inputIds) {
    const node = byId(id);
    if (!node) continue;
    node.addEventListener("input", updateVisibilityAndCompute);
    node.addEventListener("change", updateVisibilityAndCompute);
  }

  copyBtn?.addEventListener("click", async () => {
    if (!lastOkResult) {
      showToast("Lengkapi perhitungan terlebih dahulu sebelum menyalin hasil.");
      return;
    }
    const text = formatDeviationSummary(lastOkResult);
    try {
      await navigator.clipboard.writeText(text);
      showToast("Hasil deviasi error kWh disalin ke clipboard.");
    } catch {
      showToast(text);
    }
  });

  resetBtn?.addEventListener("click", () => {
    byId("kwh-v1").value = "220";
    byId("kwh-i1").value = "";
    byId("kwh-vr").value = "220";
    byId("kwh-vs").value = "220";
    byId("kwh-vt").value = "220";
    byId("kwh-ir").value = "";
    byId("kwh-is").value = "";
    byId("kwh-it").value = "";
    byId("kwh-vll").value = "380";
    byId("kwh-ibal").value = "";
    byId("kwh-cosphi").value = "0.85";
    byId("kwh-const").value = "1600";
    byId("kwh-pulses").value = "10";
    byId("kwh-seconds").value = "";
    byId("kwh-use-ct").checked = false;
    byId("kwh-ctp").value = "100";
    byId("kwh-cts").value = "5";
    byId("kwh-ptp").value = "1";
    byId("kwh-pts").value = "1";
    byId("kwh-meter-val").value = "";
    byId("kwh-ref-val").value = "";
    updateVisibilityAndCompute();
  });

  updateVisibilityAndCompute();
}

initApp();
