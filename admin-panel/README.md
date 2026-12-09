# V-Downloader Pro — Admin Control Panel & Entitlement Backend

لوحة تحكم إدارية ومالية متكاملة وآمنة لتطبيق **V-Downloader (`com.vdownloader.app`)** لإدارة الاشتراكات، إلغاء المدفوعات، منح المجانية المخصّصة (VIP)، ربط بوابات الدفع بما فيها **Google Play Billing v7 + Developer API v3 + RTDN**، والتقارير المالية.

> **قفل أمان النشر في Google Play (Default-Closed)**: جميع مفاتيح الدفع (`monetizationEnabled`, `googlePlayBillingEnabled`, `showProUpgradeUi`) **مغلقة افتراضياً** لضمان نشر التطبيق ومراجعته في متجر Google Play بسلاسة، ثم فتحها من لوحة التحكم بضغطة زر دون تحديث للتطبيق.

## التشغيل المحلي السريع

```bash
cd admin-panel
cp .env.example .env.local
npm install
npm run dev
# افتح http://localhost:3100
```

## النشر على Vercel + Vercel Blob / Neon Postgres (الإنتاج)

1. المشروع مرتبط بمشروع Vercel (`v-downloader-admin`) مع تحديد Root Directory = `admin-panel`.
2. تم تزويد مخزن **Private Vercel Blob (`vdownloader-admin-vault`)** مع المتغير `BLOB_READ_WRITE_TOKEN` لحفظ الخزينة المشفّرة سحابياً بشكل دائم (أو أضف `DATABASE_URL` لاستخدام **Neon Postgres** بأولوية أعلى).
3. اضبط متغيرات البيئة التالية في Vercel Project Settings:
   - `ADMIN_USERNAME`
   - `ADMIN_PASSWORD_HASH` (مولّد عبر `scrypt`)
   - `ADMIN_SESSION_SECRET` (سلسلة عشوائية 64 حرفاً)
   - `ADMIN_MASTER_ENCRYPTION_KEY` (سلسلة عشوائية 64 حرفاً لتشفير مفاتيح بوابات الدفع)
   - `VDL_SIGNING_PRIVATE_KEY_PEM` (مفتاح ECDSA P-256 خاص بصيغة PKCS#8 PEM)
4. انسخ أسطر الربط (`ENTITLEMENT_VERIFY_ENDPOINT` و `LICENSE_PUBLIC_KEY_SPKI_B64`) من تبويب **الأمان وسجل التدقيق** إلى `app/build.gradle.kts`.

## قابلية النقل لمنصات أخرى مستقبلاً (Railway / Render / Fly.io / Docker VPS)

تم تصميم المشروع بدون قفل تقني على Vercel؛ يمكنك الانتقال في أي وقت خلال دقائق عبر:
- ملف الحاوية الجاهز [`Dockerfile`](./Dockerfile) مع تفعيل `NEXT_OUTPUT_MODE=standalone`.
- فحص الجاهزية التلقائي `GET /api/v1/health`.
- تبويب **الربط مع Vercel والمنصات** داخل لوحة التحكم لإدارة Deploy Hooks وتتبع النشر أو إعداد رابط المنصة البديلة الاحتياطية.
