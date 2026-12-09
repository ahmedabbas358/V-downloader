export type BillingChannel = "PLAY" | "DIRECT" | "FOSS";

export type ProProductId =
  | "vdownloader_pro_monthly"
  | "vdownloader_pro_yearly"
  | "vdownloader_pro_lifetime";

export type ProFeature =
  | "ULTRA_HD_4K"
  | "SMART_PLAYLIST_SYNC"
  | "UNLIMITED_CONCURRENCY"
  | "PRO_SUBTITLE_SUITE"
  | "CINEMA_THEMES"
  | "MEDIA_TRIMMER"
  | "CUSTOM_COMMANDS";

export const ALL_PRO_FEATURES: ProFeature[] = [
  "ULTRA_HD_4K",
  "SMART_PLAYLIST_SYNC",
  "UNLIMITED_CONCURRENCY",
  "PRO_SUBTITLE_SUITE",
  "CINEMA_THEMES",
  "MEDIA_TRIMMER",
  "CUSTOM_COMMANDS",
];

export const PRO_FEATURE_LABELS_AR: Record<ProFeature, { title: string; desc: string }> = {
  ULTRA_HD_4K: {
    title: "دقة 4K / 2K وصوت الاستوديو",
    desc: "تحميل الفيديوهات بدقة 2160p و1440p وأعلى جودة صوتية",
  },
  SMART_PLAYLIST_SYNC: {
    title: "مزامنة القوائم الذكية",
    desc: "الفحص التلقائي للفروقات وتحديث القوائم في الخلفية",
  },
  UNLIMITED_CONCURRENCY: {
    title: "الطابور الفائق المتزامن",
    desc: "زيادة عدد التحميلات المتوازية دون قيود",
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
    title: "أداة قص الوسائط",
    desc: "قص وتحرير الفيديو والصوت محلياً عبر FFmpeg",
  },
  CUSTOM_COMMANDS: {
    title: "قوالب yt-dlp المتقدمة",
    desc: "إنشاء وتشغيل أوامر وقوالب مخصصة",
  },
};

export type PaymentProviderId =
  | "GOOGLE_PLAY"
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
  monthlyUsd: string;
  yearlyUsd: string;
  lifetimeUsd: string;
  trialDays: number;
}

/**
 * Master remote control policy synchronized to V-Downloader Android clients.
 * DEFAULT = CLOSED & FREE to guarantee smooth, zero-friction Google Play review & publishing!
 */
export interface RemoteControlPolicy {
  policyVersion: number;
  updatedAtMs: number;
  /** Master monetization enforcement switch (OFF by default until published) */
  monetizationEnabled: boolean;
  /** Google Play Billing checkout switch (OFF by default until Play SKUs & app are published) */
  googlePlayBillingEnabled: boolean;
  /** Controls visibility of the Pro Upgrade banner/drawer entry inside the app (OFF by default) */
  showProUpgradeUi: boolean;
  /** Direct payment methods for non-Play channels ONLY (hard-blocked inside Android `play` flavor) */
  directPaymentsEnabled: boolean;
  /** When true, every user enjoys all features free of charge */
  globalFreeMode: boolean;
  /** Offline verification grace window in hours (default 72h) */
  offlineGraceHours: number;
  /** Optional banner message shown to users when non-empty */
  noticeMessageAr: string;
  noticeMessageEn: string;
  /** Per-feature gate toggles (false = free, true = requires Pro when monetizationEnabled is true) */
  featureGates: Record<ProFeature, boolean>;
  pricingDisplay: PricingDisplayConfig;
}

export const DEFAULT_REMOTE_CONTROL_POLICY: RemoteControlPolicy = {
  policyVersion: 1,
  updatedAtMs: Date.now(),
  monetizationEnabled: false,
  googlePlayBillingEnabled: false,
  showProUpgradeUi: false,
  directPaymentsEnabled: false,
  globalFreeMode: true,
  offlineGraceHours: 72,
  noticeMessageAr: "",
  noticeMessageEn: "",
  featureGates: {
    ULTRA_HD_4K: false,
    SMART_PLAYLIST_SYNC: false,
    UNLIMITED_CONCURRENCY: false,
    PRO_SUBTITLE_SUITE: false,
    CINEMA_THEMES: false,
    MEDIA_TRIMMER: false,
    CUSTOM_COMMANDS: false,
  },
  pricingDisplay: {
    monthlyUsd: "$2.49",
    yearlyUsd: "$14.99",
    lifetimeUsd: "$29.99",
    trialDays: 7,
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
  monthlySku: string;
  yearlySku: string;
  lifetimeSku: string;
  autoRevokeOnCancel: boolean;
  testMode: boolean;
  serviceAccountJsonEnc: string;
  rtdnBearerTokenEnc: string;
  updatedAtMs: number;
}

export interface StripeProviderConfig {
  enabled: boolean;
  directChannelOnly: true;
  publishableKey: string;
  secretKeyEnc: string;
  webhookSecretEnc: string;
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
  updatedAtMs: number;
}

export interface ManualLocalProviderConfig {
  enabled: boolean;
  directChannelOnly: true;
  methodsLabel: string;
  instructionsAr: string;
  instructionsEn: string;
  updatedAtMs: number;
}

export interface PaymentProvidersVault {
  googlePlay: GooglePlayProviderConfig;
  stripe: StripeProviderConfig;
  lemonSqueezy: LemonSqueezyProviderConfig;
  paddle: PaddleProviderConfig;
  manualLocal: ManualLocalProviderConfig;
}

export const DEFAULT_PAYMENT_PROVIDERS_VAULT: PaymentProvidersVault = {
  googlePlay: {
    enabled: false,
    packageName: "com.vdownloader.app",
    monthlySku: "vdownloader_pro_monthly",
    yearlySku: "vdownloader_pro_yearly",
    lifetimeSku: "vdownloader_pro_lifetime",
    autoRevokeOnCancel: true,
    testMode: true,
    serviceAccountJsonEnc: "",
    rtdnBearerTokenEnc: "",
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
  payerName: string;
  payerContact: string;
  installIdHash: string;
  methodLabel: string;
  referenceCode: string;
  productId: ProProductId;
  amountUsdCents: number;
  currency: string;
  status: "PENDING" | "APPROVED" | "REJECTED";
  notes: string;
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
    isLifetime: boolean;
    expiresAtMs: number | null;
    allowedFeatures: ProFeature[];
    label: string;
  } | null;
  revoked: {
    isRevoked: boolean;
    reason: string;
    revokedAtMs: number;
  } | null;
}
