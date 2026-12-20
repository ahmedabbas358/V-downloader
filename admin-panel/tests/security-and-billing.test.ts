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
  DEFAULT_ADMIN_SECURITY_STATE,
  DEFAULT_PAYMENT_PROVIDERS_VAULT,
  DEFAULT_PLATFORM_HOSTING_CONFIG,
  DEFAULT_REMOTE_CONTROL_POLICY,
  type VaultSnapshot,
} from "../src/lib/types.ts";
import { buildReportsOverview, exportSubscriptionsToCsv } from "../src/lib/reports.ts";
import {
  detectRuntimePlatform,
  detectStorageDriver,
  validatePublicMigrationUrl,
  validateVercelDeployHookUrl,
} from "../src/lib/platform.ts";
import {
  decryptAndValidateVaultBackup,
  exportEncryptedVaultBackup,
} from "../src/lib/backup.ts";
import { sanitizeClientErrorText } from "../src/lib/clientErrors.ts";
import {
  resolveDeviceEntitlementFromSnapshot,
  resolveServerAuthoritativePriceCents,
} from "../src/lib/store.ts";
import {
  hkdfSha256,
  openClientTransportRequest,
  openTransportResponse,
  sealClientTransportRequest,
  sealTransportResponse,
} from "../src/lib/transportCrypto.ts";
import {
  verifyLemonSqueezySignature,
  verifyPaddleWebhookSignature,
} from "../src/lib/webhookVerify.ts";

test("Default control policy, Google Play & Apple Store billing MUST be closed for safe store publishing & Free tier = 720p", () => {
  assert.equal(DEFAULT_REMOTE_CONTROL_POLICY.monetizationEnabled, false);
  assert.equal(DEFAULT_REMOTE_CONTROL_POLICY.googlePlayBillingEnabled, false);
  assert.equal(DEFAULT_REMOTE_CONTROL_POLICY.appleStoreBillingEnabled, false);
  assert.equal(DEFAULT_REMOTE_CONTROL_POLICY.showProUpgradeUi, false);
  assert.equal(DEFAULT_REMOTE_CONTROL_POLICY.directPaymentsEnabled, false);
  assert.equal(DEFAULT_REMOTE_CONTROL_POLICY.globalFreeMode, true);
  assert.equal(DEFAULT_REMOTE_CONTROL_POLICY.tierLimits.freeMaxVideoHeight, 720);
  assert.equal(DEFAULT_REMOTE_CONTROL_POLICY.tierLimits.freeDailyDownloads, 4);
  assert.equal(DEFAULT_REMOTE_CONTROL_POLICY.tierLimits.plusMaxVideoHeight, 1080);
  assert.equal(DEFAULT_PAYMENT_PROVIDERS_VAULT.googlePlay.enabled, false);
  assert.equal(DEFAULT_PAYMENT_PROVIDERS_VAULT.appleStore?.enabled, false);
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

test("VDLB1 encrypted portable vault backup round-trips, rejects wrong passphrase/tamper, and sanitizes client errors", () => {
  const providers = structuredClone(DEFAULT_PAYMENT_PROVIDERS_VAULT);
  providers.stripe.enabled = true;
  providers.stripe.secretKeyEnc = encryptSecret("sk_live_mock_987654321");
  providers.googlePlay.rtdnBearerTokenEnc = encryptSecret("rtdn_secret_token_abc");

  const snap: VaultSnapshot = {
    policy: structuredClone(DEFAULT_REMOTE_CONTROL_POLICY),
    providers,
    platformHosting: structuredClone(DEFAULT_PLATFORM_HOSTING_CONFIG),
    security: structuredClone(DEFAULT_ADMIN_SECURITY_STATE),
    subscriptions: [],
    comps: [],
    manualPayments: [],
    auditLogs: [],
  };

  const bundle = exportEncryptedVaultBackup(snap, {
    passphrase: "StrongMigrationPass#2026",
    sourceDriver: "vercel-blob",
    sourceHost: "v-downloader-admin.vercel.app",
  });
  assert.ok(bundle.startsWith("VDLB1.passphrase."));

  const restored = decryptAndValidateVaultBackup(bundle, "StrongMigrationPass#2026");
  assert.equal(restored.sourceDriver, "vercel-blob");
  assert.equal(decryptSecret(restored.snapshot.providers.stripe.secretKeyEnc), "sk_live_mock_987654321");
  assert.equal(
    decryptSecret(restored.snapshot.providers.googlePlay.rtdnBearerTokenEnc),
    "rtdn_secret_token_abc"
  );

  // Wrong passphrase MUST fail decryption
  assert.throws(() => decryptAndValidateVaultBackup(bundle, "WrongPassphrase#2026"));

  // Single-character tamper in bundle ciphertext/tag MUST fail AEAD
  const badBundle = `${bundle.slice(0, -4)}AAAA`;
  assert.throws(() => decryptAndValidateVaultBackup(badBundle, "StrongMigrationPass#2026"));

  // Client error sanitization MUST strip internal URLs, hostnames, and infrastructure nouns
  const scrubbed = sanitizeClientErrorText(
    "Google Play Service Account JSON failed at https://v-downloader-admin.vercel.app/api/internal due to Neon Blob ETag stack exception"
  );
  assert.equal(scrubbed.includes("vercel.app"), false);
  assert.equal(scrubbed.includes("https://"), false);
  assert.equal(/neon|blob|etag|service account/i.test(scrubbed), false);
});

test("resolveDeviceEntitlementFromSnapshot syncs paid Stripe/Play subscriptions and honors revocations", () => {
  const fullHash = "f0e1d2c3b4a5968778695a4b3c2d1e0f00112233445566778899aabbccddeeff";
  const now = Date.now();
  const baseSnap: VaultSnapshot = {
    policy: structuredClone(DEFAULT_REMOTE_CONTROL_POLICY),
    providers: structuredClone(DEFAULT_PAYMENT_PROVIDERS_VAULT),
    platformHosting: structuredClone(DEFAULT_PLATFORM_HOSTING_CONFIG),
    security: structuredClone(DEFAULT_ADMIN_SECURITY_STATE),
    subscriptions: [
      {
        id: "sub_stripe_live",
        userIdentifier: "pro@example.com",
        installIdHash: fullHash,
        channel: "DIRECT",
        provider: "STRIPE",
        productId: "vdownloader_pro_yearly",
        status: "ACTIVE",
        amountUsdCents: 1999,
        currency: "USD",
        orderId: "sub_123",
        purchaseTokenHash: "hash_sub_123",
        autoRenew: true,
        startedAtMs: now - 1000,
        expiresAtMs: now + 30 * 86_400_000,
        canceledAtMs: null,
        cancelReason: "",
        notes: "",
        updatedAtMs: now,
      },
    ],
    comps: [],
    manualPayments: [],
    auditLogs: [],
  };

  const activeRes = resolveDeviceEntitlementFromSnapshot(baseSnap, fullHash);
  assert.ok(activeRes.subscriptionGrant);
  assert.equal(activeRes.subscriptionGrant?.subscriptionId, "sub_stripe_live");
  assert.equal(activeRes.subscriptionGrant?.provider, "STRIPE");
  assert.ok(activeRes.subscriptionGrant?.signedLicenseKey.startsWith("VDL1."));
  assert.equal(activeRes.revokedRecord, null);

  // Revoked subscription must revoke access & clear subscriptionGrant
  baseSnap.subscriptions[0].status = "REVOKED";
  baseSnap.subscriptions[0].cancelReason = "Chargeback";
  baseSnap.subscriptions[0].canceledAtMs = now + 500;
  const revokedRes = resolveDeviceEntitlementFromSnapshot(baseSnap, fullHash);
  assert.equal(revokedRes.subscriptionGrant, null);
  assert.equal(revokedRes.vipGrant, null);
  assert.ok(revokedRes.revokedRecord);
  assert.equal(revokedRes.revokedRecord?.reason, "Chargeback");
});

test("VDLE1/VDLR1 E2E hybrid transport encryption verifies RFC 5869 HKDF, round-trips, and blocks replay/tamper/route-swap", () => {
  // RFC 5869 Test Case 1 vector (must match Kotlin TransportCryptoBox bit-for-bit)
  const ikm = Buffer.alloc(22, 0x0b);
  const salt = Buffer.from("000102030405060708090a0b0c", "hex");
  const info = Buffer.from("f0f1f2f3f4f5f6f7f8f9", "hex");
  const okm = hkdfSha256(ikm, salt, info, 42);
  assert.equal(
    okm.toString("hex"),
    "3cb25f25faacd57a90434f64d0362f2a2d2d0a90cf1a5a4c5db02d56ecc4c5bf34007208d5b887185865"
  );

  // Ephemeral server P-256 keypair
  const { privateKey, publicKey } = crypto.generateKeyPairSync("ec", {
    namedCurve: "prime256v1",
  });
  const privPem = privateKey.export({ type: "pkcs8", format: "pem" }).toString();
  const spkiB64 = (publicKey.export({ type: "spki", format: "der" }) as Buffer).toString("base64");

  const now = Date.now();
  const sealed = sealClientTransportRequest(
    { action: "create_transfer_order", productId: "vdownloader_pro_yearly", methodId: "vodafone_cash" },
    spkiB64,
    "/api/v1/client/checkout",
    { tsMs: now, nonce: "uniqueNonce_Test_0001" }
  );
  assert.ok(sealed.envelope.startsWith("VDLE1."));

  // Wrong route AAD must reject decryption
  const wrongRoute = openClientTransportRequest(sealed.envelope, "/api/v1/client/sync", {
    overridePrivateKeyPem: privPem,
    nowMs: now,
    skipReplayCache: true,
  });
  assert.equal(wrongRoute.ok, false);

  // Valid request opens cleanly
  const opened = openClientTransportRequest<{ action: string; productId: string }>(
    sealed.envelope,
    "/api/v1/client/checkout",
    { overridePrivateKeyPem: privPem, nowMs: now }
  );
  assert.equal(opened.ok, true);
  if (opened.ok && opened.encrypted) {
    assert.equal(opened.data.productId, "vdownloader_pro_yearly");
    const respEnv = sealTransportResponse(
      { ok: true, orderCode: "VMP-ABCD-2345" },
      opened.ctx.responseKey,
      "/api/v1/client/checkout"
    );
    assert.ok(respEnv.startsWith("VDLR1."));
    const decResp = openTransportResponse<{ ok: boolean; orderCode: string }>(
      respEnv,
      sealed.responseKey,
      "/api/v1/client/checkout"
    );
    assert.equal(decResp.orderCode, "VMP-ABCD-2345");
    assert.throws(() =>
      openTransportResponse(respEnv, sealed.responseKey, "/api/v1/client/sync")
    );
  }

  // Exact replay with same nonce MUST be rejected
  const replayed = openClientTransportRequest(sealed.envelope, "/api/v1/client/checkout", {
    overridePrivateKeyPem: privPem,
    nowMs: now,
  });
  assert.equal(replayed.ok, false);

  // Expired timestamp (>5 min) MUST be rejected
  const expiredSealed = sealClientTransportRequest(
    { ping: true },
    spkiB64,
    "/api/v1/client/sync",
    { tsMs: now - 10 * 60 * 1000, nonce: "uniqueNonce_Expired_0002" }
  );
  const expiredOpened = openClientTransportRequest(expiredSealed.envelope, "/api/v1/client/sync", {
    overridePrivateKeyPem: privPem,
    nowMs: now,
  });
  assert.equal(expiredOpened.ok, false);

  // Defaults & authoritative server price lock
  assert.equal(DEFAULT_REMOTE_CONTROL_POLICY.paymentPhase, "DIRECT_LOCAL_ONLY");
  assert.equal(DEFAULT_REMOTE_CONTROL_POLICY.requireEncryptedTransport, false);
  assert.equal(
    resolveServerAuthoritativePriceCents(DEFAULT_REMOTE_CONTROL_POLICY, "vdownloader_pro_yearly"),
    1999
  );
  assert.equal(
    resolveServerAuthoritativePriceCents(DEFAULT_REMOTE_CONTROL_POLICY, "vdownloader_plus_monthly"),
    149
  );
});

test("Lemon Squeezy & Paddle HMAC webhook signature verification accepts authentic events and blocks tampering", () => {
  const secretEnc = encryptSecret("whsec_super_secret_key");
  const rawBody = JSON.stringify({ event_type: "subscription.activated", data: { id: "sub_99" } });

  // Lemon Squeezy X-Signature
  const lsSig = crypto.createHmac("sha256", "whsec_super_secret_key").update(rawBody, "utf8").digest("hex");
  assert.equal(verifyLemonSqueezySignature(rawBody, lsSig, secretEnc), true);
  assert.equal(verifyLemonSqueezySignature(rawBody + " ", lsSig, secretEnc), false);
  assert.equal(verifyLemonSqueezySignature(rawBody, "deadbeef", secretEnc), false);

  // Paddle Paddle-Signature (ts=<unix>;h1=<hex>)
  const ts = Math.floor(Date.now() / 1000);
  const paddleH1 = crypto
    .createHmac("sha256", "whsec_super_secret_key")
    .update(`${ts}:${rawBody}`, "utf8")
    .digest("hex");
  assert.equal(verifyPaddleWebhookSignature(rawBody, `ts=${ts};h1=${paddleH1}`, secretEnc), true);
  assert.equal(verifyPaddleWebhookSignature(rawBody, `ts=${ts - 900};h1=${paddleH1}`, secretEnc), false);
  assert.equal(verifyPaddleWebhookSignature(rawBody + "x", `ts=${ts};h1=${paddleH1}`, secretEnc), false);
});
