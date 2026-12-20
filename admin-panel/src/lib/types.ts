export type BillingChannel = "PLAY" | "APPLE_STORE" | "DIRECT" | "FOSS";

export type PlanTier = "FREE" | "PLUS" | "PRO";

export type ProProductId =
  | "vdownloader_plus_monthly"
  | "vdownloader_plus_yearly"
  | "vdownloader_pro_monthly"
  | "vdownloader_pro_yearly";

export type ProFeature =
  | "FULL_HD_1080"
  | "ULTRA_HD_4K"
  | "SMART_PLAYLIST_SYNC"
  | "UNLIMITED_CONCURRENCY"
  | "PRO_SUBTITLE_SUITE"
  | "CINEMA_THEMES"
  | "MEDIA_TRIMMER"
  | "CUSTOM_COMMANDS";

export const ALL_PRO_FEATURES: ProFeature[] = [
  "FULL_HD_1080",
  "ULTRA_HD_4K",
  "SMART_PLAYLIST_SYNC",
  "UNLIMITED_CONCURRENCY",
  "PRO_SUBTITLE_SUITE",
  "CINEMA_THEMES",
  "MEDIA_TRIMMER",
  "CUSTOM_COMMANDS",
];

export const PRO_FEATURE_LABELS_AR: Record<ProFeature, { title: string; desc: string }> = {
  FULL_HD_1080: {
    title: "دقة 1080p Full HD (باقة Plus+)",
    desc: "رفع الحد الأقصى من 720p المجانية إلى 1080p Full HD",
  },
  ULTRA_HD_4K: {
    title: "دقة 4K / 2K وصوت الاستوديو",
    desc: "تحميل الفيديوهات بدقة 2160p و1440p وأعلى جودة صوتية",
  },
  SMART_PLAYLIST_SYNC: {
    title: "مزامنة القوائم الذكية",
    desc: "الفحص التلقائي للفروقات وتحديث القوائم في الخلفية",
  },
  UNLIMITED_CONCURRENCY: {
    title: "الطابور الفائق المتزامن (حتى 8x)",
    desc: "زيادة عدد التحميلات المتوازية من مهمة واحدة إلى 8 مهام",
  },
  PRO_SUBTITLE_SUITE: {
    title: "حزمة الترجمات الاحترافية",
    desc: "ترجمات القوائم الكاملة والترجمة التلقائية وتعديل التوقيت",
  },
  CINEMA_THEMES: {
    title: "الثيمات السينمائية واستوديو الزجاج",
    desc: "جميع الثيمات الـ6 والإضاءة المحيطة وتأثيرات الزجاج",
  },
  MEDIA_TRIMMER: {
    title: "أداة قص الوسائط غير المحدودة",
    desc: "قص وتحرير الفيديو والصوت محلياً عبر FFmpeg",
  },
  CUSTOM_COMMANDS: {
    title: "قسم المهام وقوالب yt-dlp المخصصة (Tasks)",
    desc: "التحكم بإتاحة تبويب المهام وتشغيل الأوامر والقوالب المخصصة (مجاني أو مدفوع)",
  },
};

export type PaymentProviderId =
  | "GOOGLE_PLAY"
  | "APPLE_STORE"
  | "STRIPE"
  | "LEMON_SQUEEZY"
  | "PADDLE"
  | "MANUAL"
  | "VIP_COMP";

export type SubscriptionStatus =
  | "ACTIVE"
  | "TRIALING"
  | "CANCELED"
  | "REVOKED"
  | "EXPIRED"
  | "REFUNDED"
  | "PENDING";

export interface PricingDisplayConfig {
  plusMonthlyUsd: string;
  plusYearlyUsd: string;
  proMonthlyUsd: string;
  proYearlyUsd: string;
  trialDays: number;
}

export interface TierLimitsConfig {
  freeMaxVideoHeight: number;
  freeDailyDownloads: number;
  freeDailySubtitles: number;
  freeDailyPlaylistItems: number;
  freeDailyTrims: number;
  freeMaxConcurrency: number;
  plusMaxVideoHeight: number;
  plusDailyDownloads: number;
  plusDailySubtitles: number;
  plusDailyPlaylistItems: number;
  plusDailyTrims: number;
  plusMaxConcurrency: number;
  proDailyDownloads: number;
  proDailySubtitles: number;
  proDailyPlaylistItems: number;
  proDailyTrims: number;
  proMaxConcurrency: number;
}

export interface ApiEndpointsConfig {
  primaryUrl: string;
  mirrorUrls: string[];
}

export interface RemoteSubscriptionGrantPayload {
  subscriptionId: string;
  productId: ProProductId;
  provider: PaymentProviderId;
  status: SubscriptionStatus;
  expiresAtMs: number | null;
  signedLicenseKey: string;
  updatedAtMs: number;
}

export type PaymentPhaseMode =
  | "DIRECT_LOCAL_ONLY"
  | "DUAL_CHANNEL"
  | "GOOGLE_PLAY_PRIMARY";

/**
 * Master remote control policy synchronized to V-Downloader Android clients.
 * DEFAULT = CLOSED & FREE to guarantee smooth, zero-friction Google Play review & publishing!
 * When opened: Free = 720p max + strict daily quotas; Plus = 1080p; Pro = 4K & full power (no Lifetime).
 */
export interface RemoteControlPolicy {
  policyVersion: number;
  updatedAtMs: number;
  /** Master monetization enforcement switch (OFF by default until published) */
  monetizationEnabled: boolean;
  /** Google Play Billing checkout switch (OFF by default until Play SKUs & app are published) */
  googlePlayBillingEnabled: boolean;
  /** Apple App Store StoreKit 2 checkout switch (OFF by default until App Store SKUs & review are published) */
  appleStoreBillingEnabled?: boolean;
  /** Controls visibility of the Pro Upgrade banner/drawer entry inside the app (OFF by default) */
  showProUpgradeUi: boolean;
  /** Direct payment methods for non-Play channels ONLY (hard-blocked inside Android `play` flavor) */
  directPaymentsEnabled: boolean;
  /** Controls rollout phase: direct cardless transfers first -> dual -> Google Play primary */
  paymentPhase: PaymentPhaseMode;
  /** When true, client API rejects unencrypted plaintext JSON and requires VDLE1 ECDH+AES-GCM transport */
  requireEncryptedTransport: boolean;
  /** When true, every user enjoys all features free of charge */
  globalFreeMode: boolean;
  /** Offline verification grace window in hours (default 72h) */
  offlineGraceHours: number;
  /** Optional emergency/planned maintenance switch controlled from server */
  maintenanceMode: boolean;
  /** Bilingual maintenance message shown when maintenanceMode is enabled */
  maintenanceMessageAr: string;
  maintenanceMessageEn: string;
  /** Minimum recommended/required Android versionCode (0 = no restriction) */
  minRequiredVersionCode: number;
  /** Optional banner message shown to users when non-empty */
  noticeMessageAr: string;
  noticeMessageEn: string;
  /** Per-feature gate toggles (false = free, true = requires Plus/Pro when monetizationEnabled is true) */
  featureGates: Record<ProFeature, boolean>;
  tierLimits: TierLimitsConfig;
  pricingDisplay: PricingDisplayConfig;
  /** Signed primary & standby endpoints pushed to Android clients for zero-downtime host migration */
  apiEndpoints: ApiEndpointsConfig;
}

export const DEFAULT_TIER_LIMITS_CONFIG: TierLimitsConfig = {
  freeMaxVideoHeight: 720,
  freeDailyDownloads: 4,
  freeDailySubtitles: 3,
  freeDailyPlaylistItems: 5,
  freeDailyTrims: 1,
  freeMaxConcurrency: 1,
  plusMaxVideoHeight: 1080,
  plusDailyDownloads: 25,
  plusDailySubtitles: 20,
  plusDailyPlaylistItems: 50,
  plusDailyTrims: 10,
  plusMaxConcurrency: 3,
  proDailyDownloads: 150,
  proDailySubtitles: 150,
  proDailyPlaylistItems: 500,
  proDailyTrims: 100,
  proMaxConcurrency: 8,
};

export const DEFAULT_REMOTE_CONTROL_POLICY: RemoteControlPolicy = {
  policyVersion: 1,
  updatedAtMs: Date.now(),
  monetizationEnabled: false,
  googlePlayBillingEnabled: false,
  appleStoreBillingEnabled: false,
  showProUpgradeUi: false,
  directPaymentsEnabled: false,
  paymentPhase: "DIRECT_LOCAL_ONLY",
  requireEncryptedTransport: false,
  globalFreeMode: true,
  offlineGraceHours: 72,
  maintenanceMode: false,
  maintenanceMessageAr: "",
  maintenanceMessageEn: "",
  minRequiredVersionCode: 0,
  noticeMessageAr: "",
  noticeMessageEn: "",
  featureGates: {
    FULL_HD_1080: true,
    ULTRA_HD_4K: true,
    SMART_PLAYLIST_SYNC: true,
    UNLIMITED_CONCURRENCY: true,
    PRO_SUBTITLE_SUITE: true,
    CINEMA_THEMES: true,
    MEDIA_TRIMMER: true,
    CUSTOM_COMMANDS: true,
  },
  tierLimits: { ...DEFAULT_TIER_LIMITS_CONFIG },
  pricingDisplay: {
    plusMonthlyUsd: "$1.49",
    plusYearlyUsd: "$9.99",
    proMonthlyUsd: "$2.99",
    proYearlyUsd: "$19.99",
    trialDays: 7,
  },
  apiEndpoints: {
    primaryUrl: "",
    mirrorUrls: [],
  },
};

export interface SubscriptionRecord {
  id: string;
  userIdentifier: string;
  installIdHash: string;
  channel: BillingChannel;
  provider: PaymentProviderId;
  productId: ProProductId;
  status: SubscriptionStatus;
  amountUsdCents: number;
  currency: string;
  orderId: string;
  purchaseTokenHash: string;
  rawPurchaseTokenEncrypted?: string;
  autoRenew: boolean;
  startedAtMs: number;
  expiresAtMs: number | null;
  canceledAtMs: number | null;
  cancelReason: string;
  notes: string;
  updatedAtMs: number;
}

export type CompGrantType = "FOREVER_VIP" | "TIME_LIMITED" | "PROMO_TESTER";
export type CompScope = "ALL_PRO_FEATURES" | "CUSTOM_FEATURES";

export interface FreeCompGrant {
  id: string;
  recipientName: string;
  recipientEmail: string;
  /** Optional full SHA-256 installIdHash or short support device ID (VDL-XXXX-XXXX) */
  installIdHash: string;
  scope: CompScope;
  allowedFeatures: ProFeature[];
  grantType: CompGrantType;
  expiresAtMs: number | null;
  signedLicenseKey: string;
  active: boolean;
  revokedAtMs: number | null;
  reason: string;
  createdBy: string;
  createdAtMs: number;
}

export interface GooglePlayProviderConfig {
  enabled: boolean; // Default false until published on Google Play!
  packageName: string;
  plusMonthlySku: string;
  plusYearlySku: string;
  monthlySku: string;
  yearlySku: string;
  autoRevokeOnCancel: boolean;
  testMode: boolean;
  serviceAccountJsonEnc: string;
  rtdnBearerTokenEnc: string;
  updatedAtMs: number;
}

export interface AppleStoreProviderConfig {
  enabled: boolean; // Default false until published on Apple App Store!
  bundleId: string;
  plusMonthlySku: string;
  plusYearlySku: string;
  monthlySku: string;
  yearlySku: string;
  issuerId: string;
  keyId: string;
  privateKeyP8Enc: string;
  testMode: boolean;
  updatedAtMs: number;
}

export interface StripeProviderConfig {
  enabled: boolean;
  directChannelOnly: true;
  publishableKey: string;
  secretKeyEnc: string;
  webhookSecretEnc: string;
  plusMonthlyPriceId?: string;
  plusYearlyPriceId?: string;
  monthlyPriceId: string;
  yearlyPriceId: string;
  lifetimePriceId: string;
  updatedAtMs: number;
}

export interface LemonSqueezyProviderConfig {
  enabled: boolean;
  directChannelOnly: true;
  storeId: string;
  apiKeyEnc: string;
  webhookSecretEnc: string;
  plusMonthlyVariantId?: string;
  plusYearlyVariantId?: string;
  monthlyVariantId: string;
  yearlyVariantId: string;
  lifetimeVariantId: string;
  updatedAtMs: number;
}

export interface PaddleProviderConfig {
  enabled: boolean;
  directChannelOnly: true;
  vendorId: string;
  apiKeyEnc: string;
  webhookSecretEnc: string;
  checkoutBaseUrl?: string;
  plusMonthlyPriceId?: string;
  plusYearlyPriceId?: string;
  monthlyPriceId?: string;
  yearlyPriceId?: string;
  updatedAtMs: number;
}

export interface DirectTransferMethodConfig {
  id: string;
  nameAr: string;
  nameEn: string;
  accountIdentifier: string;
  accountHolderName: string;
  currency: string;
  instructionsAr: string;
  instructionsEn: string;
  enabled: boolean;
}

export interface ManualLocalProviderConfig {
  enabled: boolean;
  directChannelOnly: true;
  methodsLabel: string;
  instructionsAr: string;
  instructionsEn: string;
  transferMethods?: DirectTransferMethodConfig[];
  updatedAtMs: number;
}

export interface PaymentProvidersVault {
  googlePlay: GooglePlayProviderConfig;
  appleStore?: AppleStoreProviderConfig;
  stripe: StripeProviderConfig;
  lemonSqueezy: LemonSqueezyProviderConfig;
  paddle: PaddleProviderConfig;
  manualLocal: ManualLocalProviderConfig;
}

export const DEFAULT_PAYMENT_PROVIDERS_VAULT: PaymentProvidersVault = {
  googlePlay: {
    enabled: false,
    packageName: "com.vdownloader.app",
    plusMonthlySku: "vdownloader_plus_monthly",
    plusYearlySku: "vdownloader_plus_yearly",
    monthlySku: "vdownloader_pro_monthly",
    yearlySku: "vdownloader_pro_yearly",
    autoRevokeOnCancel: true,
    testMode: true,
    serviceAccountJsonEnc: "",
    rtdnBearerTokenEnc: "",
    updatedAtMs: Date.now(),
  },
  appleStore: {
    enabled: false,
    bundleId: "com.vdownloader.app",
    plusMonthlySku: "vdownloader_plus_monthly",
    plusYearlySku: "vdownloader_plus_yearly",
    monthlySku: "vdownloader_pro_monthly",
    yearlySku: "vdownloader_pro_yearly",
    issuerId: "",
    keyId: "",
    privateKeyP8Enc: "",
    testMode: true,
    updatedAtMs: Date.now(),
  },
  stripe: {
    enabled: false,
    directChannelOnly: true,
    publishableKey: "",
    secretKeyEnc: "",
    webhookSecretEnc: "",
    monthlyPriceId: "",
    yearlyPriceId: "",
    lifetimePriceId: "",
    updatedAtMs: Date.now(),
  },
  lemonSqueezy: {
    enabled: false,
    directChannelOnly: true,
    storeId: "",
    apiKeyEnc: "",
    webhookSecretEnc: "",
    monthlyVariantId: "",
    yearlyVariantId: "",
    lifetimeVariantId: "",
    updatedAtMs: Date.now(),
  },
  paddle: {
    enabled: false,
    directChannelOnly: true,
    vendorId: "",
    apiKeyEnc: "",
    webhookSecretEnc: "",
    updatedAtMs: Date.now(),
  },
  manualLocal: {
    enabled: false,
    directChannelOnly: true,
    methodsLabel: "تحويل بنكي / Vodafone Cash / STC Pay / Fawry",
    instructionsAr:
      "أرسل إيصال التحويل مع معرّف الدعم (VDL-...) ليتم تفعيل اشتراكك فورياً بمفتاح موقّع.",
    instructionsEn:
      "Send your transfer receipt with your Support ID (VDL-...) to activate Pro instantly.",
    updatedAtMs: Date.now(),
  },
};

export interface ManualPaymentRequest {
  id: string;
  orderCode?: string;
  payerName: string;
  payerContact: string;
  installIdHash: string;
  methodId?: string;
  methodLabel: string;
  referenceCode: string;
  referenceHash?: string;
  productId: ProProductId;
  amountUsdCents: number;
  currency: string;
  status: "AWAITING_TRANSFER" | "PENDING" | "APPROVED" | "REJECTED" | "EXPIRED";
  notes: string;
  rejectionReason?: string;
  expiresAtMs?: number | null;
  issuedLicenseKey: string;
  reviewedBy: string;
  createdAtMs: number;
  reviewedAtMs: number | null;
}

export interface AuditLogEntry {
  id: string;
  timestampMs: number;
  actor: string;
  ipAddress: string;
  action: string;
  targetType: string;
  targetId: string;
  summary: string;
  metadata?: Record<string, unknown>;
}

export interface AdminSecurityState {
  sessionEpoch: number;
  totpEnabled: boolean;
  totpSecretEnc: string;
  passwordHashOverride: string;
  updatedAtMs: number;
}

export const DEFAULT_ADMIN_SECURITY_STATE: AdminSecurityState = {
  sessionEpoch: 1,
  totpEnabled: false,
  totpSecretEnc: "",
  passwordHashOverride: "",
  updatedAtMs: Date.now(),
};

export interface SignedLicensePayload {
  licenseId: string;
  productId: ProProductId;
  packageName: string;
  issuedAtMs: number;
  expiresAtMs: number | null;
  isLifetime: boolean;
}

export interface ClientSyncResponsePayload {
  policy: RemoteControlPolicy;
  serverTimeMs: number;
  vipGrant: {
    active: boolean;
    grantId: string;
    tier?: PlanTier;
    isLifetime: boolean;
    expiresAtMs: number | null;
    allowedFeatures: ProFeature[];
    label: string;
  } | null;
  subscriptionGrant?: RemoteSubscriptionGrantPayload | null;
  revoked: {
    isRevoked: boolean;
    reason: string;
    revokedAtMs: number;
  } | null;
  apiEndpoints?: ApiEndpointsConfig;
}

export interface VaultSnapshot {
  policy: RemoteControlPolicy;
  providers: PaymentProvidersVault;
  platformHosting: PlatformHostingConfig;
  security: AdminSecurityState;
  subscriptions: SubscriptionRecord[];
  comps: FreeCompGrant[];
  manualPayments: ManualPaymentRequest[];
  auditLogs: AuditLogEntry[];
}

export type HostingProviderId =
  | "vercel"
  | "railway"
  | "render"
  | "fly"
  | "cloudflare"
  | "docker"
  | "local";

export interface PlatformHostingConfig {
  activeProvider: HostingProviderId;
  standbyProvider: HostingProviderId;
  vercelProjectId: string;
  vercelTeamId: string;
  vercelTokenEnc: string;
  vercelDeployHookUrlEnc: string;
  productionBaseUrl: string;
  standbyApiBaseUrl: string;
  autoSyncOnDeploy: boolean;
  updatedAtMs: number;
}

export const DEFAULT_PLATFORM_HOSTING_CONFIG: PlatformHostingConfig = {
  activeProvider: "vercel",
  standbyProvider: "railway",
  vercelProjectId: "",
  vercelTeamId: "",
  vercelTokenEnc: "",
  vercelDeployHookUrlEnc: "",
  productionBaseUrl: "",
  standbyApiBaseUrl: "",
  autoSyncOnDeploy: true,
  updatedAtMs: Date.now(),
};
