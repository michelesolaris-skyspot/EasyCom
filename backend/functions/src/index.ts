import { getApp, initializeApp, type App } from "firebase-admin/app";
import { getDatabase, type Database } from "firebase-admin/database";
import { getMessaging, type Messaging } from "firebase-admin/messaging";
import { HttpsError, onCall } from "firebase-functions/v2/https";
import { defineSecret } from "firebase-functions/params";
import { checkAndConsumeQuota, getMonthKey, normalizeUsage, buildUsageSnapshot } from "./quotaGuard";

function ensureAdmin(): App {
  try {
    return getApp();
  } catch {
    const firebaseConfig = process.env.FIREBASE_CONFIG
      ? (JSON.parse(process.env.FIREBASE_CONFIG) as { projectId?: string; databaseURL?: string })
      : {};
    const projectId = firebaseConfig.projectId || process.env.GCLOUD_PROJECT || "easycom-38f26";
    const databaseURL =
      firebaseConfig.databaseURL ||
      `https://${projectId}-default-rtdb.europe-west1.firebasedatabase.app`;
    return initializeApp({ databaseURL });
  }
}

function getDb(): Database {
  return getDatabase(ensureAdmin());
}

function getMsg(): Messaging {
  return getMessaging(ensureAdmin());
}

const LIVEKIT_API_KEY = defineSecret("LIVEKIT_API_KEY");
const LIVEKIT_API_SECRET = defineSecret("LIVEKIT_API_SECRET");
const LIVEKIT_URL = defineSecret("LIVEKIT_URL");

const CALLABLE_OPTIONS = {
  region: "europe-west1",
  maxInstances: 2,
};

const LIVEKIT_CALLABLE_OPTIONS = {
  ...CALLABLE_OPTIONS,
  secrets: [LIVEKIT_API_KEY, LIVEKIT_API_SECRET, LIVEKIT_URL],
};

interface MasterRecord {
  name?: string;
  email?: string;
  phone?: string;
  fcmToken?: string;
  isOwner?: boolean;
  joinedAt?: number;
}

interface SlaveInfoRecord {
  name?: string;
  trackingMode?: string;
  fcmToken?: string;
  pairedAt?: number;
}

function requireAuth(uid: string | undefined): string {
  if (!uid) {
    throw new HttpsError("unauthenticated", "Autenticazione richiesta.");
  }
  return uid;
}

function requireEmailAuth(auth: { uid: string; token?: { email?: string } } | undefined): {
  uid: string;
  email: string;
} {
  if (!auth?.uid) {
    throw new HttpsError("unauthenticated", "Autenticazione richiesta.");
  }
  const email = auth.token?.email?.trim();
  if (!email) {
    throw new HttpsError(
      "failed-precondition",
      "Per il telefono Master è necessario accedere con Email e Password.",
    );
  }
  return { uid: auth.uid, email };
}

async function requireMaster(familyId: string, uid: string): Promise<MasterRecord> {
  const snap = await getDb().ref(`families/${familyId}/masters/${uid}`).get();
  if (!snap.exists()) {
    throw new HttpsError("permission-denied", "Accesso riservato ai genitori Master della famiglia.");
  }
  return snap.val() as MasterRecord;
}

async function requireSlave(familyId: string, uid: string): Promise<SlaveInfoRecord> {
  const snap = await getDb().ref(`families/${familyId}/slaves/${uid}/info`).get();
  if (!snap.exists()) {
    throw new HttpsError("permission-denied", "Dispositivo Slave non associato a questa famiglia.");
  }
  return snap.val() as SlaveInfoRecord;
}

async function getAllMasters(familyId: string): Promise<Record<string, MasterRecord>> {
  const snap = await getDb().ref(`families/${familyId}/masters`).get();
  return (snap.val() as Record<string, MasterRecord> | null) ?? {};
}

async function syncMasterPhones(familyId: string): Promise<string[]> {
  const masters = await getAllMasters(familyId);
  const phones = Array.from(
    new Set(
      Object.values(masters)
        .map((m) => (m.phone ?? "").trim())
        .filter((p) => p.length > 0),
    ),
  );
  await getDb().ref(`families/${familyId}/config/masterPhones`).set(phones);
  return phones;
}

async function appendAuditLog(
  familyId: string,
  type: string,
  actor: string,
  detail: string,
): Promise<void> {
  await getDb().ref(`families/${familyId}/auditLog`).push({
    type,
    actor,
    timestamp: Date.now(),
    detail,
  });
}

async function createLiveKitToken(
  roomName: string,
  participantIdentity: string,
  canPublishAudio: boolean,
  canPublishVideo: boolean,
  canSubscribe: boolean,
): Promise<{ token: string; url: string }> {
  const apiKey = LIVEKIT_API_KEY.value();
  const apiSecret = LIVEKIT_API_SECRET.value();
  const url = LIVEKIT_URL.value();

  if (!apiKey || !apiSecret || !url) {
    throw new HttpsError(
      "failed-precondition",
      "Segreti LiveKit non ancora configurati su Firebase.",
    );
  }

  const { AccessToken } = await import("livekit-server-sdk");
  const at = new AccessToken(apiKey, apiSecret, {
    identity: participantIdentity,
    ttl: "30m",
  });
  at.addGrant({
    room: roomName,
    roomJoin: true,
    canPublish: canPublishAudio || canPublishVideo,
    canSubscribe,
    canPublishData: true,
  });

  return {
    token: await at.toJwt(),
    url,
  };
}

async function sendHighPriorityDataPush(
  fcmToken: string,
  data: Record<string, string>,
): Promise<void> {
  await getMsg().send({
    token: fcmToken,
    data,
    android: {
      priority: "high",
      ttl: 60_000,
    },
  });
}

/**
 * 1. Il primo Master (autenticato con Email+Password) crea la famiglia.
 */
export const createFamily = onCall(CALLABLE_OPTIONS, async (request) => {
  const { uid, email } = requireEmailAuth(request.auth);
  const { masterName, masterPhone, parentPinHash, parentPinPlain } = request.data as {
    masterName?: string;
    masterPhone?: string;
    parentPinHash?: string;
    parentPinPlain?: string;
  };

  if (!parentPinHash || parentPinHash.length < 16) {
    throw new HttpsError("invalid-argument", "PIN genitore non valido.");
  }

  const db = getDb();
  const existingFamilySnap = await db.ref(`userFamilies/${uid}`).get();
  if (existingFamilySnap.exists()) {
    const existingFamilyId = existingFamilySnap.val() as string;
    const masterSnap = await db.ref(`families/${existingFamilyId}/masters/${uid}`).get();
    if (masterSnap.exists()) {
      throw new HttpsError("already-exists", "Questo account appartiene già a una famiglia.");
    }
  }

  const cleanName = (masterName ?? "").trim() || "Genitore";
  const cleanPhone = (masterPhone ?? "").trim();
  const familyRef = db.ref("families").push();
  const familyId = familyRef.key!;

  await familyRef.set({
    config: {
      parentPinHash,
      masterPhones: cleanPhone ? [cleanPhone] : [],
      batteryAlertThresholds: [15, 5],
      watchdogMinutes: 15,
    },
    masterSecrets: {
      parentPinHint: (parentPinPlain ?? "").trim(),
    },
    masters: {
      [uid]: {
        name: cleanName,
        email,
        phone: cleanPhone,
        isOwner: true,
        joinedAt: Date.now(),
      },
    },
  });

  await db.ref(`userFamilies/${uid}`).set(familyId);
  await appendAuditLog(familyId, "FAMILY_CREATED", cleanName, `Famiglia creata da ${cleanName} (${email})`);

  return {
    familyId,
    masterName: cleanName,
    masterPhone: cleanPhone,
    parentPinHash,
    parentPinHint: (parentPinPlain ?? "").trim(),
  };
});

/**
 * 2. Recupera automaticamente la famiglia di un Master autenticato con Email+Password
 *    (utile su nuovo telefono o reinstallazione).
 */
export const getMyFamily = onCall(CALLABLE_OPTIONS, async (request) => {
  const { uid } = requireEmailAuth(request.auth);
  const db = getDb();
  const famSnap = await db.ref(`userFamilies/${uid}`).get();
  if (!famSnap.exists()) {
    return { hasFamily: false };
  }

  const familyId = famSnap.val() as string;
  const masterSnap = await db.ref(`families/${familyId}/masters/${uid}`).get();
  if (!masterSnap.exists()) {
    return { hasFamily: false };
  }

  const master = masterSnap.val() as MasterRecord;
  const pinHashSnap = await db.ref(`families/${familyId}/config/parentPinHash`).get();
  const pinHintSnap = await db.ref(`families/${familyId}/masterSecrets/parentPinHint`).get();

  return {
    hasFamily: true,
    familyId,
    masterName: master.name ?? "Genitore",
    masterPhone: master.phone ?? "",
    parentPinHash: (pinHashSnap.val() as string) ?? "",
    parentPinHint: (pinHintSnap.val() as string) ?? "",
  };
});

/**
 * 3. Genera un codice monouso a 6 cifre (valido 10 minuti) per aggiungere un nuovo Master o Slave.
 */
export const createInviteCode = onCall(CALLABLE_OPTIONS, async (request) => {
  const { uid } = requireEmailAuth(request.auth);
  const { familyId, targetRole, label } = request.data as {
    familyId: string;
    targetRole: "MASTER" | "SLAVE";
    label?: string;
  };

  if (!familyId || (targetRole !== "MASTER" && targetRole !== "SLAVE")) {
    throw new HttpsError("invalid-argument", "Parametri invito non validi.");
  }

  const master = await requireMaster(familyId, uid);
  const cleanLabel = (label ?? "").trim() || (targetRole === "MASTER" ? "Genitore" : "Protetto");
  const code = String(Math.floor(100000 + Math.random() * 900000));
  const expiresAt = Date.now() + 10 * 60_000;

  await getDb().ref(`pairingCodes/${code}`).set({
    familyId,
    targetRole,
    label: cleanLabel,
    expiresAt,
    used: false,
  });

  await appendAuditLog(
    familyId,
    "INVITE_CREATED",
    master.name ?? "MASTER",
    `Codice invito (${targetRole}) creato per ${cleanLabel}`,
  );

  return {
    pairingCode: code,
    targetRole,
    label: cleanLabel,
    expiresAt,
  };
});

/**
 * 4. Un nuovo Master o un nuovo Slave entra nella famiglia tramite codice a 6 cifre.
 */
export const joinWithPairingCode = onCall(CALLABLE_OPTIONS, async (request) => {
  const uid = requireAuth(request.auth?.uid);
  const { pairingCode, deviceName, phone } = request.data as {
    pairingCode?: string;
    deviceName?: string;
    phone?: string;
  };
  const cleanCode = (pairingCode ?? "").trim();

  if (!/^\d{6}$/.test(cleanCode)) {
    throw new HttpsError("invalid-argument", "Inserisci un codice valido a 6 cifre.");
  }

  const db = getDb();
  const codeRef = db.ref(`pairingCodes/${cleanCode}`);
  const snap = await codeRef.get();
  if (!snap.exists()) {
    throw new HttpsError("not-found", "Codice di associazione inesistente.");
  }

  const payload = snap.val() as {
    familyId: string;
    targetRole?: "MASTER" | "SLAVE";
    label?: string;
    expiresAt: number;
    used: boolean;
  };
  if (payload.used || Date.now() > payload.expiresAt) {
    throw new HttpsError("failed-precondition", "Codice scaduto o già utilizzato.");
  }

  const targetRole = payload.targetRole ?? "SLAVE";
  const familyId = payload.familyId;

  if (targetRole === "MASTER") {
    const { email } = requireEmailAuth(request.auth);
    const finalName = (deviceName ?? "").trim() || payload.label || "Genitore";
    const finalPhone = (phone ?? "").trim();

    await db.ref(`families/${familyId}/masters/${uid}`).set({
      name: finalName,
      email,
      phone: finalPhone,
      isOwner: false,
      joinedAt: Date.now(),
    });
    await db.ref(`userFamilies/${uid}`).set(familyId);
    await syncMasterPhones(familyId);
    await codeRef.update({ used: true });

    const pinHashSnap = await db.ref(`families/${familyId}/config/parentPinHash`).get();
    const pinHintSnap = await db.ref(`families/${familyId}/masterSecrets/parentPinHint`).get();

    await appendAuditLog(familyId, "MASTER_JOINED", finalName, `Nuovo Master associato: ${finalName} (${email})`);

    return {
      role: "MASTER",
      familyId,
      slaveUid: "",
      deviceName: finalName,
      masterPhone: finalPhone,
      parentPinHash: (pinHashSnap.val() as string) ?? "",
      parentPinHint: (pinHintSnap.val() as string) ?? "",
      masterPhones: [],
    };
  }

  const finalSlaveName = (deviceName ?? "").trim() || payload.label || "Protetto";
  await db.ref(`families/${familyId}/slaves/${uid}`).set({
    info: {
      name: finalSlaveName,
      trackingMode: "ADAPTIVE",
      pairedAt: Date.now(),
    },
    activeSession: {
      type: "NONE",
      roomId: "",
      startedBy: "",
      startedByName: "",
      startedAt: 0,
      masterTalking: false,
      cameraEnabled: false,
      cameraFacing: "BACK",
    },
  });
  await codeRef.update({ used: true });

  const pinHashSnap = await db.ref(`families/${familyId}/config/parentPinHash`).get();
  const phonesSnap = await db.ref(`families/${familyId}/config/masterPhones`).get();
  const masterPhones = (phonesSnap.val() as string[] | null) ?? [];

  await appendAuditLog(familyId, "SLAVE_PAIRED", finalSlaveName, `Nuovo Slave associato: ${finalSlaveName}`);

  return {
    role: "SLAVE",
    familyId,
    slaveUid: uid,
    deviceName: finalSlaveName,
    masterPhone: "",
    parentPinHash: (pinHashSnap.val() as string) ?? "",
    parentPinHint: "",
    masterPhones,
  };
});

/**
 * 5. Consente a qualsiasi Master di reimpostare il PIN Genitore (aggiornamento automatico su tutti gli Slave).
 */
export const resetParentPin = onCall(CALLABLE_OPTIONS, async (request) => {
  const { uid } = requireEmailAuth(request.auth);
  const { familyId, newPinHash, newPinPlain } = request.data as {
    familyId: string;
    newPinHash: string;
    newPinPlain: string;
  };

  if (!familyId || !newPinHash || newPinHash.length < 16) {
    throw new HttpsError("invalid-argument", "Nuovo PIN non valido.");
  }

  const master = await requireMaster(familyId, uid);
  const db = getDb();
  await db.ref(`families/${familyId}/config/parentPinHash`).set(newPinHash);
  await db.ref(`families/${familyId}/masterSecrets/parentPinHint`).set((newPinPlain ?? "").trim());
  await appendAuditLog(familyId, "PIN_RESET", master.name ?? "MASTER", "PIN Genitore aggiornato");

  return { ok: true };
});

/**
 * 6. Registra/aggiorna il token FCM di uno specifico Master o Slave.
 */
export const registerFcmToken = onCall(CALLABLE_OPTIONS, async (request) => {
  const uid = requireAuth(request.auth?.uid);
  const { familyId, role, token } = request.data as {
    familyId: string;
    role: "MASTER" | "SLAVE";
    token: string;
  };

  if (!familyId || !token) {
    throw new HttpsError("invalid-argument", "Parametri mancanti.");
  }

  const db = getDb();
  if (role === "MASTER") {
    await requireMaster(familyId, uid);
    await db.ref(`families/${familyId}/masters/${uid}/fcmToken`).set(token);
  } else {
    await requireSlave(familyId, uid);
    await db.ref(`families/${familyId}/slaves/${uid}/info/fcmToken`).set(token);
  }

  return { ok: true };
});

/**
 * 7. Comandi Master -> specifico Slave protetti dal Quota Guard al 90%.
 */
export const sendCommand = onCall(LIVEKIT_CALLABLE_OPTIONS, async (request) => {
  const uid = requireAuth(request.auth?.uid);
  const {
    familyId,
    slaveUid,
    command,
    cameraEnabled = false,
    cameraFacing = "BACK",
    masterTalking = false,
    trackingMode = "ADAPTIVE",
  } = request.data as {
    familyId: string;
    slaveUid: string;
    command:
      | "WAKE"
      | "LISTEN_SILENT"
      | "CAMERA_SILENT"
      | "STOP_SESSION"
      | "SET_TRACKING_MODE"
      | "SET_MASTER_TALKING"
      | "PING_TEST";
    cameraEnabled?: boolean;
    cameraFacing?: "FRONT" | "BACK";
    masterTalking?: boolean;
    trackingMode?: "ADAPTIVE" | "LIVE";
  };

  if (!familyId || !slaveUid) {
    throw new HttpsError("invalid-argument", "Specifica famiglia e telefono Slave.");
  }

  const master = await requireMaster(familyId, uid);
  const slaveInfo = await requireSlave(familyId, slaveUid);
  const db = getDb();

  const quota = await checkAndConsumeQuota(db, familyId, false, 6);
  if (!quota.allowed) {
    return {
      ok: false,
      blocked: true,
      code: quota.code,
      metric: quota.metric,
      percentUsed: quota.percentUsed,
      message: quota.message,
      usage: quota.usageSnapshot,
    };
  }

  if (command === "SET_TRACKING_MODE") {
    await db.ref(`families/${familyId}/slaves/${slaveUid}/info/trackingMode`).set(trackingMode);
  }

  let roomId = `easycom_${familyId}_${slaveUid}_${Date.now()}`;
  let masterLivekit: { token: string; url: string } | null = null;
  let slaveLivekit: { token: string; url: string } | null = null;

  const needsMedia = command === "LISTEN_SILENT" || command === "CAMERA_SILENT";
  const sessionRef = db.ref(`families/${familyId}/slaves/${slaveUid}/activeSession`);

  if (needsMedia) {
    masterLivekit = await createLiveKitToken(roomId, `master_${uid}`, true, false, true);
    slaveLivekit = await createLiveKitToken(
      roomId,
      `slave_${slaveUid}`,
      true,
      cameraEnabled || command === "CAMERA_SILENT",
      true,
    );

    await sessionRef.set({
      type: command,
      roomId,
      startedBy: uid,
      startedByName: master.name ?? "Genitore",
      startedAt: Date.now(),
      masterTalking,
      cameraEnabled: cameraEnabled || command === "CAMERA_SILENT",
      cameraFacing,
      slaveLivekitUrl: slaveLivekit?.url ?? "",
      slaveLivekitToken: slaveLivekit?.token ?? "",
    });
  } else if (command === "STOP_SESSION") {
    roomId = "";
    await sessionRef.set({
      type: "NONE",
      roomId: "",
      startedBy: "",
      startedByName: "",
      startedAt: 0,
      masterTalking: false,
      cameraEnabled: false,
      cameraFacing: "BACK",
      slaveLivekitUrl: "",
      slaveLivekitToken: "",
    });
  } else if (command === "SET_MASTER_TALKING") {
    await sessionRef.child("masterTalking").set(masterTalking);
  } else if (command === "WAKE") {
    await sessionRef.update({
      type: "WAKE",
      startedBy: uid,
      startedByName: master.name ?? "Genitore",
      startedAt: Date.now(),
    });
  }

  if (slaveInfo.fcmToken) {
    await sendHighPriorityDataPush(slaveInfo.fcmToken, {
      command,
      familyId,
      slaveUid,
      roomId,
      livekitUrl: slaveLivekit?.url ?? "",
      livekitToken: slaveLivekit?.token ?? "",
      cameraEnabled: String(cameraEnabled || command === "CAMERA_SILENT"),
      cameraFacing,
      masterTalking: String(masterTalking),
      trackingMode,
      timestamp: String(Date.now()),
    });
  }

  await appendAuditLog(
    familyId,
    command,
    master.name ?? "MASTER",
    `${command} verso ${slaveInfo.name ?? "Slave"}`,
  );

  return {
    ok: true,
    blocked: false,
    roomId,
    livekitUrl: masterLivekit?.url ?? "",
    livekitToken: masterLivekit?.token ?? "",
    usage: quota.usageSnapshot,
  };
});

/**
 * 8. Trigger SOS da uno Slave: allerta TUTTI i Master nella famiglia e apre stanza WebRTC condivisa.
 */
export const triggerSos = onCall(LIVEKIT_CALLABLE_OPTIONS, async (request) => {
  const uid = requireAuth(request.auth?.uid);
  const { familyId, lat, lon, batteryPct } = request.data as {
    familyId: string;
    lat?: number;
    lon?: number;
    batteryPct?: number;
  };

  const slaveInfo = await requireSlave(familyId, uid);
  const db = getDb();

  const quota = await checkAndConsumeQuota(db, familyId, true, 8);
  if (!quota.allowed) {
    throw new HttpsError("resource-exhausted", quota.message, { code: quota.code });
  }

  const roomId = `sos_${familyId}_${uid}_${Date.now()}`;
  const slaveName = slaveInfo.name ?? "Protetto";
  const slaveLivekit = await createLiveKitToken(roomId, `slave_${uid}`, true, false, true);

  await db.ref(`families/${familyId}/slaves/${uid}/activeSession`).set({
    type: "SOS",
    roomId,
    startedBy: uid,
    startedByName: slaveName,
    startedAt: Date.now(),
    masterTalking: true,
    cameraEnabled: false,
    cameraFacing: "BACK",
  });

  const masters = await getAllMasters(familyId);
  await Promise.allSettled(
    Object.entries(masters)
      .filter(([, m]) => Boolean(m.fcmToken))
      .map(async ([masterUid, m]) => {
        const masterLivekit = await createLiveKitToken(roomId, `master_${masterUid}`, true, false, true);
        await sendHighPriorityDataPush(m.fcmToken!, {
          command: "SOS",
          familyId,
          slaveUid: uid,
          slaveName,
          roomId,
          livekitUrl: masterLivekit.url,
          livekitToken: masterLivekit.token,
          lat: String(lat ?? ""),
          lon: String(lon ?? ""),
          batteryPct: String(batteryPct ?? ""),
          timestamp: String(Date.now()),
        });
      }),
  );

  await appendAuditLog(
    familyId,
    "SOS",
    slaveName,
    `SOS attivato da ${slaveName} (batteria ${batteryPct ?? "?"}%)`,
  );

  return {
    ok: true,
    roomId,
    livekitUrl: slaveLivekit.url,
    livekitToken: slaveLivekit.token,
    usage: quota.usageSnapshot,
  };
});

/**
 * 9. Consente a un Master di sbloccare o mantenere bloccato il limite al 90% del mese corrente.
 */
export const setQuotaOverride = onCall(CALLABLE_OPTIONS, async (request) => {
  const uid = requireAuth(request.auth?.uid);
  const { familyId, allowOverride } = request.data as {
    familyId: string;
    allowOverride: boolean;
  };

  const master = await requireMaster(familyId, uid);
  const db = getDb();
  const monthKey = getMonthKey(Date.now());
  const usageRef = db.ref(`families/${familyId}/usage/${monthKey}`);
  await usageRef.child("overrideMonth").set(allowOverride ? monthKey : "");

  const snap = await usageRef.get();
  const normalized = normalizeUsage(snap.val(), Date.now());
  const snapshot = buildUsageSnapshot(normalized, monthKey);

  await appendAuditLog(
    familyId,
    allowOverride ? "QUOTA_OVERRIDE_ENABLED" : "QUOTA_STAY_BLOCKED",
    master.name ?? "MASTER",
    allowOverride
      ? `Sblocco manuale attivato per ${monthKey}`
      : `Blocco al 90% confermato per ${monthKey}`,
  );

  return { ok: true, usage: snapshot };
});

/**
 * 10. Registra i minuti consumati su LiveKit nel contatore mensile.
 */
export const reportLiveKitMinutes = onCall(CALLABLE_OPTIONS, async (request) => {
  const uid = requireAuth(request.auth?.uid);
  const { familyId, minutes } = request.data as { familyId: string; minutes: number };
  const db = getDb();

  const isMaster = (await db.ref(`families/${familyId}/masters/${uid}`).get()).exists();
  const isSlave = (await db.ref(`families/${familyId}/slaves/${uid}`).get()).exists();
  if (!isMaster && !isSlave) {
    throw new HttpsError("permission-denied", "Dispositivo non autorizzato.");
  }

  const safeMinutes = Math.max(1, Math.min(180, Math.ceil(minutes || 1)));
  const monthKey = getMonthKey(Date.now());
  const usageRef = db.ref(`families/${familyId}/usage/${monthKey}/livekitMinutes`);

  await usageRef.transaction((current) => {
    const base = typeof current === "number" ? current : 0;
    return base + safeMinutes;
  });

  return { ok: true };
});

/**
 * 11. Inoltra avvisi preventivi da uno Slave a TUTTI i Master (batteria scarica, GPS spento, geofence).
 */
export const sendSlaveAlert = onCall(CALLABLE_OPTIONS, async (request) => {
  const uid = requireAuth(request.auth?.uid);
  const { familyId, alertType, title, body } = request.data as {
    familyId: string;
    alertType: "ALERT_BATTERY" | "ALERT_GEOFENCE" | "ALERT_GPS_OFF";
    title: string;
    body: string;
  };

  const slaveInfo = await requireSlave(familyId, uid);
  const slaveName = slaveInfo.name ?? "Protetto";
  const db = getDb();

  await checkAndConsumeQuota(db, familyId, true, 2);

  const fullTitle = `[${slaveName}] ${title ?? "Avviso EasyCom"}`;
  const masters = await getAllMasters(familyId);
  await Promise.allSettled(
    Object.values(masters)
      .filter((m) => Boolean(m.fcmToken))
      .map((m) =>
        sendHighPriorityDataPush(m.fcmToken!, {
          command: alertType,
          familyId,
          slaveUid: uid,
          slaveName,
          title: fullTitle,
          body: body ?? "",
          timestamp: String(Date.now()),
        }),
      ),
  );

  await appendAuditLog(familyId, alertType, slaveName, `${fullTitle}: ${body}`);
  return { ok: true };
});
