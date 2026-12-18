const {
  initializeTestEnvironment,
  assertFails,
  assertSucceeds,
} = require("@firebase/rules-unit-testing");
const { test, before, after, beforeEach } = require("node:test");
const fs = require("node:fs");

let testEnv;
const PROJECT_ID = process.env.GCP_PROJECT || "demo-no-project";
const ADMIN_UID = "admin_uid_001";
const MEMBER_UID = "member_uid_002";
const OUTSIDER_UID = "outsider_uid_003";
const WORKSPACE_ID = "ws_belotto_test";
const INVITE_CODE = "BLT-TEST01";

const [emulatorHost, emulatorPortStr] = (
  process.env.FIRESTORE_EMULATOR_HOST || "127.0.0.1:8085"
).split(":");
const emulatorPort = parseInt(emulatorPortStr, 10);

function pastDate(msOffset = 5000) {
  return new Date(Date.now() - msOffset);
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

async function seedWorkspaceAndDocs() {
  const created = pastDate(60000);
  const memberUids = [ADMIN_UID, MEMBER_UID];
  const adminUids = [ADMIN_UID];

  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    const db = ctx.firestore();
    const wsRef = db.collection("workspaces").doc(WORKSPACE_ID);

    await wsRef.set({
      name: "Belotto Tech",
      ownerUid: ADMIN_UID,
      inviteCode: INVITE_CODE,
      memberUids,
      adminUids,
      membersInfo: [
        { uid: ADMIN_UID, name: "Luis Admin", email: "admin@belotto.com", role: "ADMIN" },
        { uid: MEMBER_UID, name: "Carlos Tecnico", email: "equipe@belotto.com", role: "MEMBER" },
      ],
      createdAt: created,
      updatedAt: created,
    });

    await db.collection("workspaceInvites").doc(INVITE_CODE).set({
      workspaceId: WORKSPACE_ID,
      workspaceName: "Belotto Tech",
      ownerUid: ADMIN_UID,
      adminUids,
      active: true,
      createdAt: created,
      updatedAt: created,
    });

    await wsRef.collection("settings").doc("companyPublic").set({
      companyName: "Belotto Tech",
      document: "12.345.678/0001-99",
      phone: "(45) 99107-0534",
      email: "contato@belotto.com",
      address: "Rua Central, 100",
      technicianName: "Luis Belotto",
      website: "belotto.com",
      memberUids,
      adminUids,
      createdAt: created,
      updatedAt: created,
    });

    await wsRef.collection("settings").doc("billingPrivate").set({
      defaultHourlyRate: 140.0,
      pixKey: "pix@belotto.com",
      pixKeyType: "E-mail",
      bankInfo: "Banco Inter",
      invoiceNotes: "Vencimento em 5 dias",
      adminUids,
      createdAt: created,
      updatedAt: created,
    });

    await wsRef.collection("clients").doc("client_1").set({
      localId: 1,
      name: "Mercado Central",
      document: "11.111.111/0001-11",
      phone: "(45) 99999-0000",
      email: "ti@mercadocentral.com",
      address: "Av Brasil, 500",
      notes: "Cliente VIP",
      memberUids,
      createdAt: created,
      updatedAt: created,
    });

    await wsRef.collection("tickets").doc("ticket_1").set({
      localId: 1,
      ticketNumber: "#CH-1001",
      clientId: 1,
      clientName: "Mercado Central",
      title: "Troca de Roteador",
      status: "ABERTO",
      priority: "MEDIA",
      hourlyRate: 140.0,
      fixedServiceFee: 0.0,
      partsAndExpenses: 50.0,
      memberUids,
      createdAt: created,
      updatedAt: created,
    });

    await wsRef.collection("quotes").doc("quote_1").set({
      localId: 1,
      quoteNumber: "#ORC-1001",
      clientId: 1,
      clientName: "Mercado Central",
      title: "Switch 24 Portas",
      status: "PENDENTE",
      memberUids,
      createdAt: created,
      updatedAt: created,
    });

    await wsRef.collection("notifications").doc("notif_1").set({
      localId: 1,
      title: "Novo chamado",
      message: "Chamado #CH-1001 aberto",
      isRead: false,
      memberUids,
      createdAt: created,
      updatedAt: created,
    });

    await wsRef.collection("contracts").doc("contract_1").set({
      localId: 1,
      contractNumber: "#CTR-1001",
      clientId: 1,
      clientName: "Mercado Central",
      title: "Suporte Mensal TI",
      amount: 1200.0,
      adminUids,
      createdAt: created,
      updatedAt: created,
    });

    await wsRef.collection("contractInvoices").doc("invoice_1").set({
      localId: 1,
      invoiceNumber: "#FAT-1001",
      contractId: 1,
      clientName: "Mercado Central",
      amount: 1200.0,
      isPaid: false,
      adminUids,
      createdAt: created,
      updatedAt: created,
    });

    await wsRef.collection("sales").doc("sale_1").set({
      localId: 1,
      saleNumber: "#VND-1001",
      clientId: 1,
      clientName: "Mercado Central",
      title: "Venda Servidor",
      paymentType: "A_VISTA",
      paymentMethod: "PIX",
      adminUids,
      createdAt: created,
      updatedAt: created,
    });

    await wsRef.collection("costs").doc("cost_1").set({
      localId: 1,
      costNumber: "#CST-1001",
      category: "EQUIPAMENTO_VENDA",
      description: "SSD 1TB NVMe",
      amount: 420.0,
      adminUids,
      createdAt: created,
      updatedAt: created,
    });
  });
}

test("Unauthenticated users are denied across all collections", async () => {
  await seedWorkspaceAndDocs();
  const db = testEnv.unauthenticatedContext().firestore();
  const wsRef = db.collection("workspaces").doc(WORKSPACE_ID);

  await assertFails(db.collection("users").doc(ADMIN_UID).get());
  await assertFails(db.collection("workspaceInvites").doc(INVITE_CODE).get());
  await assertFails(wsRef.get());
  await assertFails(wsRef.collection("clients").where("memberUids", "==", [ADMIN_UID]).get());
  await assertFails(wsRef.collection("tickets").doc("ticket_1").get());
  await assertFails(wsRef.collection("sales").doc("sale_1").get());
  await assertFails(wsRef.collection("contracts").doc("contract_1").get());
  await assertFails(wsRef.collection("costs").doc("cost_1").get());
  await assertFails(wsRef.collection("settings").doc("companyPublic").get());
  await assertFails(wsRef.collection("settings").doc("billingPrivate").get());
});

test("User profiles enforce self-ownership and block cross-user reads and enumeration", async () => {
  const adminDb = testEnv.authenticatedContext(ADMIN_UID).firestore();
  const memberDb = testEnv.authenticatedContext(MEMBER_UID).firestore();
  const now = pastDate(2000);

  await assertSucceeds(
    adminDb.collection("users").doc(ADMIN_UID).set({
      uid: ADMIN_UID,
      email: "admin@belotto.com",
      displayName: "Luis Admin",
      activeWorkspaceId: WORKSPACE_ID,
      role: "ADMIN",
      createdAt: now,
      updatedAt: now,
    })
  );

  await assertFails(memberDb.collection("users").doc(ADMIN_UID).get());
  await assertFails(adminDb.collection("users").get());
});

test("ADMIN has full read/write access on operational, restricted, and settings collections", async () => {
  await seedWorkspaceAndDocs();
  const db = testEnv.authenticatedContext(ADMIN_UID).firestore();
  const wsRef = db.collection("workspaces").doc(WORKSPACE_ID);
  const ts = pastDate(1000);

  // Scoped Kotlin-aligned queries
  await assertSucceeds(wsRef.collection("clients").where("memberUids", "array-contains", ADMIN_UID).get());
  await assertSucceeds(wsRef.collection("tickets").where("memberUids", "array-contains", ADMIN_UID).get());
  await assertSucceeds(wsRef.collection("quotes").where("memberUids", "array-contains", ADMIN_UID).get());
  await assertSucceeds(wsRef.collection("notifications").where("memberUids", "array-contains", ADMIN_UID).get());
  await assertSucceeds(wsRef.collection("contracts").where("adminUids", "array-contains", ADMIN_UID).get());
  await assertSucceeds(wsRef.collection("contractInvoices").where("adminUids", "array-contains", ADMIN_UID).get());
  await assertSucceeds(wsRef.collection("sales").where("adminUids", "array-contains", ADMIN_UID).get());
  await assertSucceeds(wsRef.collection("costs").where("adminUids", "array-contains", ADMIN_UID).get());

  // Settings & updates
  await assertSucceeds(wsRef.collection("settings").doc("companyPublic").get());
  await assertSucceeds(wsRef.collection("settings").doc("billingPrivate").get());
  await assertSucceeds(
    wsRef.collection("settings").doc("companyPublic").update({
      companyName: "Belotto Tech Atualizada",
      updatedAt: ts,
    })
  );
  await assertSucceeds(
    wsRef.collection("settings").doc("billingPrivate").update({
      defaultHourlyRate: 160.0,
      updatedAt: ts,
    })
  );

  // Create financial sale and cost as ADMIN
  await assertSucceeds(
    wsRef.collection("sales").doc("sale_2").set({
      localId: 2,
      saleNumber: "#VND-1002",
      clientId: 1,
      clientName: "Mercado Central",
      title: "Nobreak 1500VA",
      paymentType: "PARCELADO",
      paymentMethod: "BOLETO",
      adminUids: [ADMIN_UID],
      createdAt: ts,
      updatedAt: ts,
    })
  );
  await assertSucceeds(
    wsRef.collection("costs").doc("cost_2").set({
      localId: 2,
      costNumber: "#CST-1002",
      category: "TRANSPORTE_APP",
      description: "Uber até cliente",
      amount: 32.5,
      adminUids: [ADMIN_UID],
      createdAt: ts,
      updatedAt: ts,
    })
  );
});

test("MEMBER can read/write operational collections and read public company info, but is strictly denied Financial, Contracts, Billing, and Company edits", async () => {
  await seedWorkspaceAndDocs();
  const db = testEnv.authenticatedContext(MEMBER_UID).firestore();
  const wsRef = db.collection("workspaces").doc(WORKSPACE_ID);
  const ts = pastDate(1000);

  // Allowed operational reads/writes
  await assertSucceeds(wsRef.get());
  await assertSucceeds(wsRef.collection("clients").where("memberUids", "array-contains", MEMBER_UID).get());
  await assertSucceeds(wsRef.collection("tickets").where("memberUids", "array-contains", MEMBER_UID).get());
  await assertSucceeds(wsRef.collection("quotes").where("memberUids", "array-contains", MEMBER_UID).get());
  await assertSucceeds(wsRef.collection("notifications").where("memberUids", "array-contains", MEMBER_UID).get());
  await assertSucceeds(wsRef.collection("settings").doc("companyPublic").get());

  await assertSucceeds(
    wsRef.collection("tickets").doc("ticket_2").set({
      localId: 2,
      ticketNumber: "#CH-1002",
      clientId: 1,
      clientName: "Mercado Central",
      title: "Ajuste Wi-Fi",
      status: "EM_ATENDIMENTO",
      priority: "ALTA",
      memberUids: [ADMIN_UID, MEMBER_UID],
      createdAt: ts,
      updatedAt: ts,
    })
  );

  // Denied: editing company public settings or workspace roles
  await assertFails(
    wsRef.collection("settings").doc("companyPublic").update({
      companyName: "Empresa Alterada",
      updatedAt: ts,
    })
  );
  await assertFails(
    wsRef.update({
      adminUids: [ADMIN_UID, MEMBER_UID],
      updatedAt: ts,
    })
  );

  // Denied: billingPrivate, contracts, contractInvoices, sales, costs (get, list, create, update, delete)
  await assertFails(wsRef.collection("settings").doc("billingPrivate").get());
  await assertFails(
    wsRef.collection("settings").doc("billingPrivate").update({ defaultHourlyRate: 50, updatedAt: ts })
  );

  await assertFails(wsRef.collection("contracts").doc("contract_1").get());
  await assertFails(wsRef.collection("contracts").where("adminUids", "array-contains", MEMBER_UID).get());
  await assertFails(
    wsRef.collection("contracts").doc("contract_99").set({
      localId: 99,
      contractNumber: "#CTR-9999",
      clientName: "Bypass",
      title: "Bypass",
      amount: 100,
      adminUids: [MEMBER_UID],
      createdAt: ts,
      updatedAt: ts,
    })
  );

  await assertFails(wsRef.collection("contractInvoices").doc("invoice_1").get());
  await assertFails(wsRef.collection("sales").doc("sale_1").get());
  await assertFails(wsRef.collection("sales").where("adminUids", "array-contains", MEMBER_UID).get());
  await assertFails(
    wsRef.collection("sales").doc("sale_hack").set({
      localId: 99,
      saleNumber: "#VND-99",
      clientName: "Hack",
      title: "Hack",
      paymentType: "A_VISTA",
      paymentMethod: "PIX",
      adminUids: [MEMBER_UID],
      createdAt: ts,
      updatedAt: ts,
    })
  );
  await assertFails(wsRef.collection("costs").doc("cost_1").get());
  await assertFails(wsRef.collection("costs").where("adminUids", "array-contains", MEMBER_UID).get());
});

test("Outsiders cannot read workspace or list team data; joinRequests follow invite and admin approval bounds", async () => {
  await seedWorkspaceAndDocs();
  const outsiderDb = testEnv.authenticatedContext(OUTSIDER_UID).firestore();
  const adminDb = testEnv.authenticatedContext(ADMIN_UID).firestore();
  const wsRefOutsider = outsiderDb.collection("workspaces").doc(WORKSPACE_ID);
  const ts = pastDate(1000);

  // Outsider can lookup exact invite code, cannot list all invites
  await assertSucceeds(outsiderDb.collection("workspaceInvites").doc(INVITE_CODE).get());
  await assertFails(outsiderDb.collection("workspaceInvites").get());

  // Outsider cannot read workspace or operational collections
  await assertFails(wsRefOutsider.get());
  await assertFails(wsRefOutsider.collection("clients").doc("client_1").get());
  await assertFails(wsRefOutsider.collection("tickets").where("memberUids", "array-contains", OUTSIDER_UID).get());

  // Outsider can create own PENDING join request
  await assertSucceeds(
    wsRefOutsider.collection("joinRequests").doc(OUTSIDER_UID).set({
      requesterUid: OUTSIDER_UID,
      email: "novo@belotto.com",
      displayName: "Novo Tecnico",
      inviteCode: INVITE_CODE,
      status: "PENDING",
      adminUids: [ADMIN_UID],
      createdAt: ts,
      updatedAt: ts,
    })
  );

  // Outsider cannot self-approve own joinRequest
  await assertFails(
    wsRefOutsider.collection("joinRequests").doc(OUTSIDER_UID).update({
      status: "APPROVED",
      updatedAt: ts,
    })
  );

  // Admin can list and approve joinRequests
  await assertSucceeds(
    adminDb
      .collection("workspaces")
      .doc(WORKSPACE_ID)
      .collection("joinRequests")
      .where("adminUids", "array-contains", ADMIN_UID)
      .get()
  );
  await assertSucceeds(
    adminDb
      .collection("workspaces")
      .doc(WORKSPACE_ID)
      .collection("joinRequests")
      .doc(OUTSIDER_UID)
      .update({
        status: "APPROVED",
        updatedAt: ts,
      })
  );
});

test("Rejects @DocumentId 'id' field, tampered future timestamps, and unfiltered list queries", async () => {
  await seedWorkspaceAndDocs();
  const adminDb = testEnv.authenticatedContext(ADMIN_UID).firestore();
  const wsRef = adminDb.collection("workspaces").doc(WORKSPACE_ID);
  const ts = pastDate(1000);
  const futureTs = new Date(Date.now() + 120000);

  // Unfiltered collection queries rejected
  await assertFails(wsRef.collection("clients").get());
  await assertFails(wsRef.collection("tickets").get());
  await assertFails(wsRef.collection("sales").get());
  await assertFails(wsRef.collection("contracts").get());

  // @DocumentId 'id' inside payload rejected
  await assertFails(
    wsRef.collection("clients").doc("client_bad").set({
      id: "client_bad",
      localId: 99,
      name: "Cliente Invalido",
      memberUids: [ADMIN_UID],
      createdAt: ts,
      updatedAt: ts,
    })
  );

  // Tampered future timestamp rejected
  await assertFails(
    wsRef.collection("clients").doc("client_future").set({
      localId: 100,
      name: "Cliente Futuro",
      memberUids: [ADMIN_UID],
      createdAt: futureTs,
      updatedAt: ts,
    })
  );

  // Immutable createdAt mutation rejected on update
  await assertFails(
    wsRef.collection("clients").doc("client_1").update({
      createdAt: ts,
      updatedAt: ts,
    })
  );
});
