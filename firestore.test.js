const {
  initializeTestEnvironment,
  assertFails,
  assertSucceeds,
} = require("@firebase/rules-unit-testing");
const { test, before, after, beforeEach } = require("node:test");
const fs = require("node:fs");

let testEnv;
const PROJECT_ID = process.env.GCP_PROJECT || "demo-no-project";
const ADMIN_EMAIL = "feby.bhakti@gmail.com";
const ADMIN_UID = "admin_feby_uid";
const PETUGAS_UID = "petugas_ali_uid";
const PETUGAS_EMAIL = "petugas.ali@gmail.com";
const OUTSIDER_UID = "outsider_bob_uid";
const OUTSIDER_EMAIL = "outsider.bob@gmail.com";
const WORKSPACE_ID = "ulp_cicurug";

const [emulatorHost, emulatorPortStr] = (process.env.FIRESTORE_EMULATOR_HOST || "127.0.0.1:8085").split(":");
const emulatorPort = parseInt(emulatorPortStr, 10);

function adminContext(emailVerified = true) {
  return testEnv.authenticatedContext(ADMIN_UID, {
    email: ADMIN_EMAIL,
    email_verified: emailVerified,
  });
}

function petugasContext(emailVerified = true) {
  return testEnv.authenticatedContext(PETUGAS_UID, {
    email: PETUGAS_EMAIL,
    email_verified: emailVerified,
  });
}

function outsiderContext() {
  return testEnv.authenticatedContext(OUTSIDER_UID, {
    email: OUTSIDER_EMAIL,
    email_verified: true,
  });
}

before(async () => {
  const rules = fs.readFileSync("./firestore.rules", "utf8");
  testEnv = await initializeTestEnvironment({
    projectId: PROJECT_ID,
    firestore: {
      rules,
      host: emulatorHost,
      port: emulatorPort,
    },
  });
});

after(async () => {
  if (testEnv) {
    await testEnv.cleanup();
  }
});

beforeEach(async () => {
  if (testEnv) {
    await testEnv.clearFirestore();
  }
});

test("Unauthenticated user cannot read or write any CEKO collection", async () => {
  const unauthDb = testEnv.unauthenticatedContext().firestore();
  await assertFails(unauthDb.collection("users").doc(ADMIN_UID).get());
  await assertFails(unauthDb.collection("workspaces").doc(WORKSPACE_ID).get());
  await assertFails(
    unauthDb.collection("workspaces").doc(WORKSPACE_ID).collection("customers").get()
  );
  await assertFails(
    unauthDb.collection("workspaces").doc(WORKSPACE_ID).collection("chat_messages").get()
  );
  await assertFails(
    unauthDb.collection("users").doc("anon_1").set({
      userId: "anon_1",
      email: "anon@example.com",
      fullName: "Anon",
      role: "VIEWER",
      active: true,
      createdAt: new Date(Date.now() - 1000),
      updatedAt: new Date(Date.now() - 1000),
    })
  );
});

test("Email spoofing with email_verified=false does NOT grant bootstrapped admin privileges", async () => {
  const spoofDb = testEnv.authenticatedContext("spoof_uid", {
    email: ADMIN_EMAIL,
    email_verified: false,
  }).firestore();
  const now = new Date(Date.now() - 1000);

  // Cannot self-assign ADMIN role in /users
  await assertFails(
    spoofDb.collection("users").doc("spoof_uid").set({
      userId: "spoof_uid",
      email: ADMIN_EMAIL,
      fullName: "Spoof Admin",
      role: "ADMIN",
      active: true,
      createdAt: now,
      updatedAt: now,
    })
  );

  // Cannot create /admins doc or ulp_cicurug workspace
  await assertFails(
    spoofDb.collection("admins").doc("spoof_uid").set({
      userId: "spoof_uid",
      email: ADMIN_EMAIL,
      grantedBy: "spoof_uid",
      createdAt: now,
      updatedAt: now,
    })
  );
  await assertFails(
    spoofDb.collection("workspaces").doc(WORKSPACE_ID).set({
      ownerId: "spoof_uid",
      title: "ULP CICURUG P2TL",
      memberUids: ["spoof_uid"],
      connectionMode: "LOCAL_ADMIN_SHEET",
      chatDisabled: false,
      createdAt: now,
      updatedAt: now,
    })
  );
});

test("Verified bootstrapped admin can create profile, admin record, workspace, customers, and manage links", async () => {
  const db = adminContext(true).firestore();
  const now = new Date(Date.now() - 2000);

  await assertSucceeds(
    db.collection("users").doc(ADMIN_UID).set({
      userId: ADMIN_UID,
      email: ADMIN_EMAIL,
      fullName: "Feby Bhakti",
      role: "ADMIN",
      activeWorkspaceId: WORKSPACE_ID,
      active: true,
      lastSeenAt: now,
      createdAt: now,
      updatedAt: now,
    })
  );

  await assertSucceeds(
    db.collection("admins").doc(ADMIN_UID).set({
      userId: ADMIN_UID,
      email: ADMIN_EMAIL,
      grantedBy: ADMIN_UID,
      createdAt: now,
      updatedAt: now,
    })
  );

  await assertSucceeds(
    db.collection("workspaces").doc(WORKSPACE_ID).set({
      ownerId: ADMIN_UID,
      title: "ULP CICURUG P2TL",
      memberUids: [ADMIN_UID],
      invitedEmails: [],
      sheetUrl: "https://docs.google.com/spreadsheets/d/abc123/edit",
      appsScriptUrl: "",
      connectionMode: "PUBLIC_SHEET",
      chatDisabled: false,
      createdAt: now,
      updatedAt: now,
    })
  );

  await assertSucceeds(
    db.collection("workspaces").doc(WORKSPACE_ID).collection("members").doc(ADMIN_UID).set({
      userId: ADMIN_UID,
      workspaceId: WORKSPACE_ID,
      memberUids: [ADMIN_UID],
      fullName: "Feby Bhakti",
      handle: "feby_bhakti",
      role: "ADMIN",
      active: true,
      lastSeenAt: now,
      createdAt: now,
      updatedAt: now,
    })
  );

  // Mirror Kotlin customer write payload (NO "id" field, optional fields omitted if null)
  const customerRef = db.collection("workspaces").doc(WORKSPACE_ID).collection("customers").doc("cust_53871001");
  await assertSucceeds(
    customerRef.set({
      workspaceId: WORKSPACE_ID,
      ownerId: ADMIN_UID,
      memberUids: [ADMIN_UID],
      no: "1",
      idPelanggan: "53871001",
      name: "Bapak Hendra",
      address: "Jl. Siliwangi No. 12 Cicurug",
      tarif: "R1",
      daya: "1300",
      gardu: "GD-01",
      tiang: "T-04",
      merekKwh: "ITRON",
      nomorKwh: "1400229911",
      kategoriDlpd: "P2TL",
      subDlpd: "Segel Putus",
      tanggalTerakhirDiperiksa: "2026-11-28",
      latitude: -6.7832,
      longitude: 106.7811,
      geocoded: false,
      createdAt: now,
      updatedAt: now,
    })
  );

  // Partial update on customer (immutable ownerId & createdAt preserved)
  await assertSucceeds(
    customerRef.update({
      tanggalTerakhirDiperiksa: "2026-11-29",
      updatedAt: new Date(Date.now() - 500),
    })
  );

  // Reject immutable createdAt tamper on update
  await assertFails(
    customerRef.update({
      createdAt: new Date(Date.now() - 100),
      updatedAt: new Date(Date.now() - 100),
    })
  );

  // Reject @DocumentId "id" field in create payload
  await assertFails(
    db.collection("workspaces").doc(WORKSPACE_ID).collection("customers").doc("cust_bad_id").set({
      id: "cust_bad_id",
      workspaceId: WORKSPACE_ID,
      ownerId: ADMIN_UID,
      memberUids: [ADMIN_UID],
      name: "Bad ID Field",
      createdAt: now,
      updatedAt: now,
    })
  );

  // Reject ghost shadow field
  await assertFails(
    db.collection("workspaces").doc(WORKSPACE_ID).collection("customers").doc("cust_ghost").set({
      workspaceId: WORKSPACE_ID,
      ownerId: ADMIN_UID,
      memberUids: [ADMIN_UID],
      name: "Ghost Field",
      isVerified: true,
      createdAt: now,
      updatedAt: now,
    })
  );

  // Reject future timestamp (> request.time)
  await assertFails(
    db.collection("workspaces").doc(WORKSPACE_ID).collection("customers").doc("cust_future").set({
      workspaceId: WORKSPACE_ID,
      ownerId: ADMIN_UID,
      memberUids: [ADMIN_UID],
      name: "Future Timestamp",
      createdAt: new Date(Date.now() + 60000),
      updatedAt: new Date(Date.now() + 60000),
    })
  );
});

test("User isolation, role escalation defense, and filtered query enforcement", async () => {
  const now = new Date(Date.now() - 2000);
  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    const adminDb = ctx.firestore();
    await adminDb.collection("workspaces").doc(WORKSPACE_ID).set({
      ownerId: ADMIN_UID,
      title: "ULP CICURUG P2TL",
      memberUids: [ADMIN_UID, PETUGAS_UID],
      invitedEmails: [PETUGAS_EMAIL],
      connectionMode: "LOCAL_ADMIN_SHEET",
      chatDisabled: false,
      createdAt: now,
      updatedAt: now,
    });
    await adminDb.collection("workspaces").doc(WORKSPACE_ID).collection("members").doc(PETUGAS_UID).set({
      userId: PETUGAS_UID,
      workspaceId: WORKSPACE_ID,
      memberUids: [ADMIN_UID, PETUGAS_UID],
      fullName: "Petugas Ali",
      handle: "petugas_ali",
      role: "VIEWER",
      active: true,
      lastSeenAt: now,
      createdAt: now,
      updatedAt: now,
    });
    await adminDb.collection("workspaces").doc(WORKSPACE_ID).collection("customers").doc("cust_1").set({
      workspaceId: WORKSPACE_ID,
      ownerId: ADMIN_UID,
      memberUids: [ADMIN_UID, PETUGAS_UID],
      name: "Pelanggan Satu",
      address: "Jl. Raya Cicurug",
      createdAt: now,
      updatedAt: now,
    });
  });

  const petugasDb = petugasContext(true).firestore();
  const outsiderDb = outsiderContext().firestore();

  // Petugas cannot escalate own /users/{uid} role to ADMIN on create
  await assertFails(
    petugasDb.collection("users").doc(PETUGAS_UID).set({
      userId: PETUGAS_UID,
      email: PETUGAS_EMAIL,
      fullName: "Petugas Ali",
      role: "ADMIN",
      active: true,
      createdAt: now,
      updatedAt: now,
    })
  );

  // Petugas can create own VIEWER profile
  await assertSucceeds(
    petugasDb.collection("users").doc(PETUGAS_UID).set({
      userId: PETUGAS_UID,
      email: PETUGAS_EMAIL,
      fullName: "Petugas Ali",
      role: "VIEWER",
      activeWorkspaceId: WORKSPACE_ID,
      active: true,
      createdAt: now,
      updatedAt: now,
    })
  );

  // Petugas cannot self-escalate role in /users or /members update
  await assertFails(
    petugasDb.collection("users").doc(PETUGAS_UID).update({
      role: "ADMIN",
      updatedAt: new Date(Date.now() - 500),
    })
  );
  await assertFails(
    petugasDb.collection("workspaces").doc(WORKSPACE_ID).collection("members").doc(PETUGAS_UID).update({
      role: "ADMIN",
      updatedAt: new Date(Date.now() - 500),
    })
  );

  // Petugas can update own heartbeat & profile photo
  await assertSucceeds(
    petugasDb.collection("workspaces").doc(WORKSPACE_ID).collection("members").doc(PETUGAS_UID).update({
      lastSeenAt: new Date(Date.now() - 500),
      updatedAt: new Date(Date.now() - 500),
    })
  );

  // Filtered memberUids query succeeds for Petugas, unfiltered query fails
  await assertSucceeds(
    petugasDb.collection("workspaces").doc(WORKSPACE_ID).collection("customers")
      .where("memberUids", "array-contains", PETUGAS_UID).get()
  );
  await assertFails(
    petugasDb.collection("workspaces").doc(WORKSPACE_ID).collection("customers").get()
  );

  // Petugas (VIEWER) CANNOT create, update, or delete customers
  await assertFails(
    petugasDb.collection("workspaces").doc(WORKSPACE_ID).collection("customers").doc("cust_2").set({
      workspaceId: WORKSPACE_ID,
      ownerId: PETUGAS_UID,
      memberUids: [ADMIN_UID, PETUGAS_UID],
      name: "Unauthorized Customer",
      createdAt: now,
      updatedAt: now,
    })
  );
  await assertFails(
    petugasDb.collection("workspaces").doc(WORKSPACE_ID).collection("customers").doc("cust_1").update({
      name: "Hijacked",
      updatedAt: new Date(Date.now() - 500),
    })
  );
  await assertFails(
    petugasDb.collection("workspaces").doc(WORKSPACE_ID).collection("customers").doc("cust_1").delete()
  );

  // Outsider cannot read customers or query with outsider UID
  await assertFails(
    outsiderDb.collection("workspaces").doc(WORKSPACE_ID).collection("customers").doc("cust_1").get()
  );
  await assertSucceeds(
    outsiderDb.collection("workspaces").doc(WORKSPACE_ID).collection("customers")
      .where("memberUids", "array-contains", OUTSIDER_UID).get()
  );
  await assertFails(
    outsiderDb.collection("workspaces").doc(WORKSPACE_ID).collection("customers")
      .where("memberUids", "array-contains", PETUGAS_UID).get()
  );
});

test("Invited user can join workspace and chatDisabled rule blocks non-admin chat writes", async () => {
  const now = new Date(Date.now() - 2000);
  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    const rootDb = ctx.firestore();
    await rootDb.collection("workspaces").doc(WORKSPACE_ID).set({
      ownerId: ADMIN_UID,
      title: "ULP CICURUG P2TL",
      memberUids: [ADMIN_UID],
      invitedEmails: [PETUGAS_EMAIL],
      connectionMode: "LOCAL_ADMIN_SHEET",
      chatDisabled: false,
      createdAt: now,
      updatedAt: now,
    });
    await rootDb.collection("workspace_invites").doc("inv_1").set({
      email: PETUGAS_EMAIL,
      fullName: "Petugas Ali",
      workspaceId: WORKSPACE_ID,
      role: "VIEWER",
      invitedByUid: ADMIN_UID,
      active: true,
      createdAt: now,
      updatedAt: now,
    });
  });

  const petugasDb = petugasContext(true).firestore();
  const adminDb = adminContext(true).firestore();
  const outsiderDb = outsiderContext().firestore();

  // Invited user finds own invite by verified email
  await assertSucceeds(
    petugasDb.collection("workspace_invites").where("email", "==", PETUGAS_EMAIL).get()
  );
  // Outsider cannot query someone else's invite
  await assertFails(
    outsiderDb.collection("workspace_invites").where("email", "==", PETUGAS_EMAIL).get()
  );

  // Outsider cannot add themselves to workspace memberUids
  await assertFails(
    outsiderDb.collection("workspaces").doc(WORKSPACE_ID).update({
      memberUids: [ADMIN_UID, OUTSIDER_UID],
      updatedAt: new Date(Date.now() - 500),
    })
  );

  // Invited Petugas can add themselves to memberUids
  await assertSucceeds(
    petugasDb.collection("workspaces").doc(WORKSPACE_ID).update({
      memberUids: [ADMIN_UID, PETUGAS_UID],
      updatedAt: new Date(Date.now() - 500),
    })
  );

  // Petugas creates own non-PII member doc as VIEWER
  await assertSucceeds(
    petugasDb.collection("workspaces").doc(WORKSPACE_ID).collection("members").doc(PETUGAS_UID).set({
      userId: PETUGAS_UID,
      workspaceId: WORKSPACE_ID,
      memberUids: [ADMIN_UID, PETUGAS_UID],
      fullName: "Petugas Ali",
      handle: "petugas_ali",
      role: "VIEWER",
      active: true,
      lastSeenAt: now,
      createdAt: now,
      updatedAt: now,
    })
  );

  // Petugas can send chat message while chatDisabled == false
  await assertSucceeds(
    petugasDb.collection("workspaces").doc(WORKSPACE_ID).collection("chat_messages").doc("msg_1").set({
      workspaceId: WORKSPACE_ID,
      senderId: PETUGAS_UID,
      memberUids: [ADMIN_UID, PETUGAS_UID],
      senderName: "Petugas Ali",
      senderHandle: "petugas_ali",
      senderRole: "VIEWER",
      message: "Posisi tiang T-04 aman terkendali.",
      question: false,
      clientTimestampMs: Date.now(),
      createdAt: now,
      updatedAt: now,
    })
  );

  // Admin disables chat temporarily
  await assertSucceeds(
    adminDb.collection("workspaces").doc(WORKSPACE_ID).update({
      chatDisabled: true,
      disabledBy: "Feby Bhakti",
      disabledNotice: "Chat dinonaktifkan sementara oleh Admin.",
      updatedAt: new Date(Date.now() - 300),
    })
  );

  // Petugas CANNOT send chat message while chatDisabled == true
  await assertFails(
    petugasDb.collection("workspaces").doc(WORKSPACE_ID).collection("chat_messages").doc("msg_2").set({
      workspaceId: WORKSPACE_ID,
      senderId: PETUGAS_UID,
      memberUids: [ADMIN_UID, PETUGAS_UID],
      senderName: "Petugas Ali",
      senderHandle: "petugas_ali",
      senderRole: "VIEWER",
      message: "Coba kirim saat disabled",
      question: false,
      clientTimestampMs: Date.now(),
      createdAt: new Date(Date.now() - 200),
      updatedAt: new Date(Date.now() - 200),
    })
  );

  // Admin CAN still send chat message while chatDisabled == true
  await assertSucceeds(
    adminDb.collection("workspaces").doc(WORKSPACE_ID).collection("chat_messages").doc("msg_3").set({
      workspaceId: WORKSPACE_ID,
      senderId: ADMIN_UID,
      memberUids: [ADMIN_UID, PETUGAS_UID],
      senderName: "Feby Bhakti",
      senderHandle: "feby_bhakti",
      senderRole: "ADMIN",
      message: "Perhatian, harap tunggu update data TO.",
      question: false,
      clientTimestampMs: Date.now(),
      createdAt: new Date(Date.now() - 100),
      updatedAt: new Date(Date.now() - 100),
    })
  );

  // Petugas CANNOT delete or clear chat messages (even their own)
  await assertFails(
    petugasDb.collection("workspaces").doc(WORKSPACE_ID).collection("chat_messages").doc("msg_1").delete()
  );

  // Admin CAN delete / clear chat messages
  await assertSucceeds(
    adminDb.collection("workspaces").doc(WORKSPACE_ID).collection("chat_messages").doc("msg_1").delete()
  );
  await assertSucceeds(
    adminDb.collection("workspaces").doc(WORKSPACE_ID).collection("chat_messages").doc("msg_3").delete()
  );
});
