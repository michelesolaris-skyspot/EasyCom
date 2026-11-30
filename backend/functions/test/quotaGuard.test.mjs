import test from "node:test";
import assert from "node:assert/strict";
import { evaluateQuota, FREE_LIMITS } from "../lib/quotaGuard.js";

test("consente chiamate ordinarie sotto il 90%", () => {
  const now = 1_796_040_000_000;
  const res = evaluateQuota(
    {
      functionCalls: 100,
      dbDownloadKb: 50 * 1024,
      livekitMinutes: 10,
      overrideMonth: "",
      rateWindowStart: now - 10_000,
      rateWindowCount: 2,
    },
    false,
    "2026-11",
    now,
  );

  assert.equal(res.allowed, true);
  if (res.allowed) {
    assert.equal(res.nextUsage.functionCalls, 101);
    assert.equal(res.usageSnapshot.blockedAt90, false);
  }
});

test("blocca chiamate ordinarie al 90% della soglia Cloud Functions", () => {
  const now = 1_796_040_000_000;
  const ninetyPctCalls = Math.ceil(FREE_LIMITS.functionCalls * 0.9);
  const res = evaluateQuota(
    {
      functionCalls: ninetyPctCalls,
      dbDownloadKb: 0,
      livekitMinutes: 0,
      overrideMonth: "",
      rateWindowStart: now,
      rateWindowCount: 0,
    },
    false,
    "2026-11",
    now,
  );

  assert.equal(res.allowed, false);
  if (!res.allowed) {
    assert.equal(res.code, "QUOTA_90_BLOCKED");
    assert.equal(res.metric, "functionCalls");
    assert.ok(res.percentUsed >= 90);
  }
});

test("blocca chiamate ordinarie al 90% dei minuti LiveKit", () => {
  const now = 1_796_040_000_000;
  const res = evaluateQuota(
    {
      functionCalls: 10,
      dbDownloadKb: 0,
      livekitMinutes: FREE_LIMITS.livekitMinutes * 0.9,
      overrideMonth: "",
      rateWindowStart: now,
      rateWindowCount: 0,
    },
    false,
    "2026-11",
    now,
  );

  assert.equal(res.allowed, false);
  if (!res.allowed) {
    assert.equal(res.code, "QUOTA_90_BLOCKED");
    assert.equal(res.metric, "livekitMinutes");
  }
});

test("sblocca se il Master ha confermato overrideMonth per il mese corrente", () => {
  const now = 1_796_040_000_000;
  const res = evaluateQuota(
    {
      functionCalls: Math.ceil(FREE_LIMITS.functionCalls * 0.92),
      dbDownloadKb: 0,
      livekitMinutes: 0,
      overrideMonth: "2026-11",
      rateWindowStart: now,
      rateWindowCount: 0,
    },
    false,
    "2026-11",
    now,
  );

  assert.equal(res.allowed, true);
});

test("consente comunque SOS nella corsia riservata tra il 90% e il 98%", () => {
  const now = 1_796_040_000_000;
  const res = evaluateQuota(
    {
      functionCalls: Math.ceil(FREE_LIMITS.functionCalls * 0.94),
      dbDownloadKb: 0,
      livekitMinutes: 0,
      overrideMonth: "",
      rateWindowStart: now - 1_000,
      rateWindowCount: 25,
    },
    true,
    "2026-11",
    now,
  );

  assert.equal(res.allowed, true);
});

test("blocca chiamate ordinarie oltre 20 richieste al minuto (anti-loop)", () => {
  const now = 1_796_040_000_000;
  const res = evaluateQuota(
    {
      functionCalls: 50,
      dbDownloadKb: 0,
      livekitMinutes: 0,
      overrideMonth: "",
      rateWindowStart: now - 5_000,
      rateWindowCount: 20,
    },
    false,
    "2026-11",
    now,
  );

  assert.equal(res.allowed, false);
  if (!res.allowed) {
    assert.equal(res.code, "RATE_LIMITED");
  }
});
