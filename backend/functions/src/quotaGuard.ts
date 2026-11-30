import type { Database } from "firebase-admin/database";

export const FREE_LIMITS = {
  functionCalls: 2_000_000,
  dbDownloadMb: 10_000,
  livekitMinutes: 5_000,
  BLOCK_RATIO: 0.90,
  SOS_RESERVE_RATIO: 0.98,
  RATE_LIMIT_PER_MIN: 20,
} as const;

export type QuotaMetric = "functionCalls" | "dbDownloadMb" | "livekitMinutes";

export interface MonthlyUsage {
  functionCalls: number;
  dbDownloadKb: number;
  livekitMinutes: number;
  overrideMonth: string;
  rateWindowStart: number;
  rateWindowCount: number;
}

export interface UsageSnapshot {
  month: string;
  functionCalls: number;
  dbDownloadMb: number;
  livekitMinutes: number;
  maxPercentUsed: number;
  overrideActive: boolean;
  blockedAt90: boolean;
}

export type QuotaCheckResult =
  | {
      allowed: true;
      usageSnapshot: UsageSnapshot;
      nextUsage: MonthlyUsage;
    }
  | {
      allowed: false;
      code: "QUOTA_90_BLOCKED" | "RATE_LIMITED" | "SOS_RESERVE_EXCEEDED";
      metric: QuotaMetric | "rateLimit";
      percentUsed: number;
      message: string;
      usageSnapshot: UsageSnapshot;
    };

export function getMonthKey(nowMs: number = Date.now()): string {
  const date = new Date(nowMs);
  const year = date.getUTCFullYear();
  const month = String(date.getUTCMonth() + 1).padStart(2, "0");
  return `${year}-${month}`;
}

export function normalizeUsage(
  raw: Partial<MonthlyUsage> | null | undefined,
  nowMs: number = Date.now(),
): MonthlyUsage {
  return {
    functionCalls: typeof raw?.functionCalls === "number" ? raw.functionCalls : 0,
    dbDownloadKb: typeof raw?.dbDownloadKb === "number" ? raw.dbDownloadKb : 0,
    livekitMinutes: typeof raw?.livekitMinutes === "number" ? raw.livekitMinutes : 0,
    overrideMonth: typeof raw?.overrideMonth === "string" ? raw.overrideMonth : "",
    rateWindowStart: typeof raw?.rateWindowStart === "number" ? raw.rateWindowStart : nowMs,
    rateWindowCount: typeof raw?.rateWindowCount === "number" ? raw.rateWindowCount : 0,
  };
}

export function buildUsageSnapshot(usage: MonthlyUsage, currentMonth: string): UsageSnapshot {
  const dbDownloadMb = Number((usage.dbDownloadKb / 1024).toFixed(2));
  const pctCalls = (usage.functionCalls / FREE_LIMITS.functionCalls) * 100;
  const pctDb = (dbDownloadMb / FREE_LIMITS.dbDownloadMb) * 100;
  const pctLivekit = (usage.livekitMinutes / FREE_LIMITS.livekitMinutes) * 100;
  const maxPercentUsed = Number(Math.max(pctCalls, pctDb, pctLivekit).toFixed(1));
  const overrideActive = usage.overrideMonth === currentMonth;
  const blockedAt90 = maxPercentUsed >= FREE_LIMITS.BLOCK_RATIO * 100 && !overrideActive;

  return {
    month: currentMonth,
    functionCalls: usage.functionCalls,
    dbDownloadMb,
    livekitMinutes: usage.livekitMinutes,
    maxPercentUsed,
    overrideActive,
    blockedAt90,
  };
}

/**
 * Valuta se una richiesta può procedere in base al Quota Guard a 3 livelli:
 * 1) Rate limit per minuto (20 req/min).
 * 2) Blocco automatico al 90% per funzioni ordinarie (salvo override esplicito del mese).
 * 3) Corsia riservata SOS fino al 98% anche se il 90% è stato superato.
 */
export function evaluateQuota(
  rawUsage: Partial<MonthlyUsage> | null | undefined,
  isSos: boolean,
  currentMonth: string,
  nowMs: number = Date.now(),
  estimatedDbKb: number = 4,
): QuotaCheckResult {
  const usage = normalizeUsage(rawUsage, nowMs);
  const snapshot = buildUsageSnapshot(usage, currentMonth);

  const windowElapsedMs = nowMs - usage.rateWindowStart;
  const inSameWindow = windowElapsedMs >= 0 && windowElapsedMs < 60_000;
  const nextWindowCount = inSameWindow ? usage.rateWindowCount + 1 : 1;
  const nextWindowStart = inSameWindow ? usage.rateWindowStart : nowMs;

  // L'SOS ha sempre priorità anche sotto rate limit per evitare blocchi in emergenza reale.
  if (!isSos && nextWindowCount > FREE_LIMITS.RATE_LIMIT_PER_MIN) {
    return {
      allowed: false,
      code: "RATE_LIMITED",
      metric: "rateLimit",
      percentUsed: snapshot.maxPercentUsed,
      message: "Troppe richieste ravvicinate (limite 20/minuto). Attendi qualche secondo.",
      usageSnapshot: snapshot,
    };
  }

  const ratios: Array<{ metric: QuotaMetric; ratio: number; label: string }> = [
    {
      metric: "functionCalls",
      ratio: usage.functionCalls / FREE_LIMITS.functionCalls,
      label: "chiamate Cloud Functions",
    },
    {
      metric: "dbDownloadMb",
      ratio: usage.dbDownloadKb / 1024 / FREE_LIMITS.dbDownloadMb,
      label: "traffico Realtime Database",
    },
    {
      metric: "livekitMinutes",
      ratio: usage.livekitMinutes / FREE_LIMITS.livekitMinutes,
      label: "minuti audio/video LiveKit",
    },
  ];

  const highest = ratios.reduce((acc, item) => (item.ratio > acc.ratio ? item : acc), ratios[0]);
  const overrideActive = usage.overrideMonth === currentMonth;

  if (!isSos && highest.ratio >= FREE_LIMITS.BLOCK_RATIO && !overrideActive) {
    const pct = Number((highest.ratio * 100).toFixed(1));
    return {
      allowed: false,
      code: "QUOTA_90_BLOCKED",
      metric: highest.metric,
      percentUsed: pct,
      message: `Raggiunto il ${pct}% della soglia gratuita mensile (${highest.label}). Sblocca manualmente per continuare oppure resta bloccato fino al 1° del mese.`,
      usageSnapshot: snapshot,
    };
  }

  if (isSos && highest.ratio >= FREE_LIMITS.SOS_RESERVE_RATIO && !overrideActive) {
    const pct = Number((highest.ratio * 100).toFixed(1));
    return {
      allowed: false,
      code: "SOS_RESERVE_EXCEEDED",
      metric: highest.metric,
      percentUsed: pct,
      message: `Esaurita anche la corsia riservata SOS (${pct}%). Usa il Fallback SMS.`,
      usageSnapshot: snapshot,
    };
  }

  const nextUsage: MonthlyUsage = {
    ...usage,
    functionCalls: usage.functionCalls + 1,
    dbDownloadKb: usage.dbDownloadKb + Math.max(1, Math.round(estimatedDbKb)),
    rateWindowStart: nextWindowStart,
    rateWindowCount: nextWindowCount,
  };

  return {
    allowed: true,
    usageSnapshot: buildUsageSnapshot(nextUsage, currentMonth),
    nextUsage,
  };
}

export async function checkAndConsumeQuota(
  db: Database,
  familyId: string,
  isSos: boolean,
  estimatedDbKb: number = 4,
): Promise<QuotaCheckResult> {
  const nowMs = Date.now();
  const monthKey = getMonthKey(nowMs);
  const usageRef = db.ref(`families/${familyId}/usage/${monthKey}`);

  let finalResult: QuotaCheckResult | null = null;

  await usageRef.transaction((currentData) => {
    const result = evaluateQuota(
      currentData as Partial<MonthlyUsage> | null,
      isSos,
      monthKey,
      nowMs,
      estimatedDbKb,
    );
    finalResult = result;
    if (!result.allowed) {
      return; // Annulla la scrittura mantenendo il nodo invariato.
    }
    return result.nextUsage;
  });

  if (!finalResult) {
    throw new Error("Quota transaction did not produce a result");
  }

  return finalResult;
}
