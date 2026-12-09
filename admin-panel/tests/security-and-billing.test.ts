import test from "node:test";
import assert from "node:assert/strict";
import crypto from "node:crypto";
import {
  decryptSecret,
  deviceIdentifiersMatch,
  encryptSecret,
  formatSupportDeviceId,
  signRemoteEnvelope,
  signVdl1License,
  verifyRemoteEnvelope,
  verifyVdl1License,
} from "../src/lib/crypto.ts";
import {
  computeTotpCode,
  generateTotpSecret,
  hashPassword,
  verifyPasswordHash,
  verifyTotpCode,
} from "../src/lib/authCore.ts";
import {
  DEFAULT_PAYMENT_PROVIDERS_VAULT,
  DEFAULT_PLATFORM_HOSTING_CONFIG,
  DEFAULT_REMOTE_CONTROL_POLICY,
} from "../src/lib/types.ts";
import { buildReportsOverview, exportSubscriptionsToCsv } from "../src/lib/reports.ts";
import {
  detectRuntimePlatform,
  detectStorageDriver,
  validatePublicMigrationUrl,
  validateVercelDeployHookUrl,
} from "../src/lib/platform.ts";

test("Default control policy & Google Play billing MUST be closed for safe Play Store publishing & Free tier = 720p", () => {
  assert.equal(DEFAULT_REMOTE_CONTROL_POLICY.monetizationEnabled, false);
  assert.equal(DEFAULT_REMOTE_CONTROL_POLICY.googlePlayBillingEnabled, false);
  assert.equal(DEFAULT_REMOTE_CONTROL_POLICY.showProUpgradeUi, false);
  assert.equal(DEFAULT_REMOTE_CONTROL_POLICY.directPaymentsEnabled, false);
  assert.equal(DEFAULT_REMOTE_CONTROL_POLICY.globalFreeMode, true);
  assert.equal(DEFAULT_REMOTE_CONTROL_POLICY.tierLimits.freeMaxVideoHeight, 720);
  assert.equal(DEFAULT_REMOTE_CONTROL_POLICY.tierLimits.freeDailyDownloads, 4);
  assert.equal(DEFAULT_REMOTE_CONTROL_POLICY.tierLimits.plusMaxVideoHeight, 1080);
  assert.equal(DEFAULT_PAYMENT_PROVIDERS_VAULT.googlePlay.enabled, false);
  assert.equal(DEFAULT_PAYMENT_PROVIDERS_VAULT.stripe.enabled, false);
});

test("AES-256-GCM secret vault round-trips and detects single-bit tampering", () => {
  const secret = '{"type":"service_account","private_key":"TOP_SECRET"}';
  const sealed = encryptSecret(secret, "test-aad");
  assert.ok(sealed.startsWith("v1."));
  assert.equal(decryptSecret(sealed, "test-aad"), secret);

  // Wrong AAD must fail AEAD authentication
  assert.throws(() => decryptSecret(sealed, "wrong-aad"));

  // Tampered ciphertext must fail AEAD authentication
  const parts = sealed.split(".");
  const tampered = `${parts[0]}.${parts[1]}.${parts[2]}.${parts[3].slice(0, -2)}AA`;
  assert.throws(() => decryptSecret(tampered, "test-aad"));
});

test("ECDSA P-256 VDL1 license signing & VDLP1 remote policy envelopes verify & reject tampering", () => {
  const { privateKey, publicKey } = crypto.generateKeyPairSync("ec", {
    namedCurve: "prime256v1",
  });
  const privPem = privateKey.export({ type: "pkcs8", format: "pem" }).toString();
  const spkiB64 = (publicKey.export({ type: "spki", format: "der" }) as Buffer).toString("base64");

  const now = Date.now();
  const token = signVdl1License(
    {
      licenseId: "VIP_TEST_01",
      productId: "vdownloader_pro_yearly",
      packageName: "com.vdownloader.app",
      issuedAtMs: now,
      expiresAtMs: now + 365 * 86_400_000,
      isLifetime: false,
    },
    privPem
  );
  assert.ok(token.startsWith("VDL1."));
  const verified = verifyVdl1License(token, spkiB64, now);
  assert.equal(verified.valid, true);

  // Tamper payload character -> must fail
  const parts = token.split(".");
  const flipped = parts[1][2] === "A" ? "B" : "A";
  const badToken = `VDL1.${parts[1].slice(0, 2)}${flipped}${parts[1].slice(3)}.${parts[2]}`;
  assert.equal(verifyVdl1License(badToken, spkiB64, now).valid, false);

  // Signed Remote Control Policy Envelope
  const env = signRemoteEnvelope({ policy: DEFAULT_REMOTE_CONTROL_POLICY, serverTimeMs: now }, privPem);
  const checkEnv = verifyRemoteEnvelope<{ policy: typeof DEFAULT_REMOTE_CONTROL_POLICY }>(
    env.envelope,
    spkiB64
  );
  assert.equal(checkEnv.valid, true);
});

test("scrypt password hashing and RFC 6238 TOTP 2FA verification work securely", () => {
  const hash = hashPassword("SuperStrongAdminPass#2026");
  assert.equal(verifyPasswordHash("SuperStrongAdminPass#2026", hash), true);
  assert.equal(verifyPasswordHash("WrongPassword", hash), false);

  const totpSecret = generateTotpSecret();
  const now = 1_765_000_000_000;
  const code = computeTotpCode(totpSecret, now);
  assert.match(code, /^\d{6}$/);
  assert.equal(verifyTotpCode(totpSecret, code, now), true);
  assert.equal(verifyTotpCode(totpSecret, "000000", now), false);
});

test("Support Device ID formatting & matching + CSV formula injection neutralization", () => {
  const fullHash = "a1b2c3d4e5f600112233445566778899aabbccddeeff00112233445566778899";
  const shortId = formatSupportDeviceId(fullHash);
  assert.equal(shortId, "VDL-A1B2-C3D4-E5F6");
  assert.equal(deviceIdentifiersMatch(shortId, fullHash), true);
  assert.equal(deviceIdentifiersMatch("VDL-FFFF-0000-1111", fullHash), false);

  const now = Date.now();
  const subs = [
    {
      id: "sub_1",
      userIdentifier: "=HYPERLINK(\"http://evil\")",
      installIdHash: fullHash,
      channel: "PLAY" as const,
      provider: "GOOGLE_PLAY" as const,
      productId: "vdownloader_pro_yearly" as const,
      status: "ACTIVE" as const,
      amountUsdCents: 1499,
      currency: "USD",
      orderId: "GPA.1234",
      purchaseTokenHash: "hash1",
      autoRenew: true,
      startedAtMs: now,
      expiresAtMs: now + 365 * 86_400_000,
      canceledAtMs: null,
      cancelReason: "",
      notes: "",
      updatedAtMs: now,
    },
  ];
  const overview = buildReportsOverview(subs, [], []);
  assert.equal(overview.kpis.activePaidSubscriptions, 1);
  assert.equal(overview.kpis.totalGrossRevenueUsd, 14.99);

  const csv = exportSubscriptionsToCsv(subs);
  assert.ok(csv.includes("'=HYPERLINK"), "CSV formula injection must be neutralized with leading quote");
});

test("Platform hosting defaults & SSRF-safe Vercel Deploy Hook and migration URL validation", () => {
  assert.equal(DEFAULT_PLATFORM_HOSTING_CONFIG.activeProvider, "vercel");
  assert.equal(typeof detectRuntimePlatform(), "string");
  assert.ok(
    ["neon-postgres", "vercel-blob", "encrypted-file-vault"].includes(detectStorageDriver())
  );

  const prevDb = process.env.DATABASE_URL;
  const prevBlob = process.env.BLOB_READ_WRITE_TOKEN;
  try {
    delete process.env.DATABASE_URL;
    process.env.BLOB_READ_WRITE_TOKEN = "vercel_blob_rw_test";
    assert.equal(detectStorageDriver(), "vercel-blob");

    process.env.DATABASE_URL = "postgres://example.neon.tech/db";
    assert.equal(detectStorageDriver(), "neon-postgres");
  } finally {
    if (prevDb === undefined) delete process.env.DATABASE_URL;
    else process.env.DATABASE_URL = prevDb;
    if (prevBlob === undefined) delete process.env.BLOB_READ_WRITE_TOKEN;
    else process.env.BLOB_READ_WRITE_TOKEN = prevBlob;
  }

  assert.equal(
    validateVercelDeployHookUrl("https://api.vercel.com/v1/integrations/deploy/prj_123/abc").valid,
    true
  );
  assert.equal(validateVercelDeployHookUrl("http://127.0.0.1:8080/hook").valid, false);
  assert.equal(validateVercelDeployHookUrl("https://evil.example.com/v1/integrations/deploy/x").valid, false);

  assert.equal(validatePublicMigrationUrl("https://v-media-api.up.railway.app").valid, true);
  assert.equal(validatePublicMigrationUrl("http://localhost:3100").valid, false);
  assert.equal(validatePublicMigrationUrl("https://169.254.169.254/latest/meta-data").valid, false);
  assert.equal(validatePublicMigrationUrl("https://[::1]/admin").valid, false);
  assert.equal(validatePublicMigrationUrl("https://0.0.0.0/api").valid, false);
});
