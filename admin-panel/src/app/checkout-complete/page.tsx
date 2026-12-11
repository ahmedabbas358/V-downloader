import type { Metadata } from "next";
import Link from "next/link";
import { CheckCircle2, XCircle, ArrowRight } from "lucide-react";

export const metadata: Metadata = {
  title: "حالة الدفع | V-Media Pro",
};

export default async function CheckoutCompletePage({
  searchParams,
}: {
  searchParams: Promise<{ status?: string }>;
}) {
  const params = await searchParams;
  const isSuccess = params.status === "success";

  return (
    <main
      dir="rtl"
      className="min-h-screen flex items-center justify-center p-5 bg-[#060913] text-slate-100"
    >
      <div className="max-w-md w-full glass-panel rounded-3xl p-8 text-center space-y-5 border border-slate-800/80">
        <div
          className={`w-16 h-16 mx-auto rounded-2xl flex items-center justify-center border ${
            isSuccess
              ? "bg-emerald-500/15 border-emerald-400/30 text-emerald-400"
              : "bg-amber-500/15 border-amber-400/30 text-amber-400"
          }`}
        >
          {isSuccess ? (
            <CheckCircle2 className="w-8 h-8" />
          ) : (
            <XCircle className="w-8 h-8" />
          )}
        </div>

        <h1 className="text-xl font-extrabold text-white">
          {isSuccess ? "تم استلام الدفع بنجاح" : "تم إلغاء عملية الدفع"}
        </h1>

        <p className="text-xs text-slate-300 leading-relaxed">
          {isSuccess
            ? "شكراً لاشتراكك في V-Media Pro. ارجع الآن إلى التطبيق وسيتم مزامنة وتفعيل باقتك تلقائياً وبأمان خلال ثوانٍ."
            : "تم إلغاء خطوة الدفع ولم يتم خصم أي رسوم. يمكنك العودة إلى التطبيق للمتابعة في أي وقت."}
        </p>

        <div className="rounded-xl bg-slate-900/70 border border-slate-800 px-4 py-3 text-[11px] text-slate-400">
          {isSuccess
            ? "في حال لم تتحدث الباقة تلقائياً فور فتح التطبيق، اضغط على «تحديث الحالة» في صفحة الاشتراك."
            : "Payment canceled. No charge was applied — you can safely return to V-Media Pro."}
        </div>

        <Link
          href="/"
          className="inline-flex items-center justify-center gap-2 rounded-xl bg-indigo-600 hover:bg-indigo-500 text-white px-5 py-2.5 text-xs font-bold transition"
        >
          <ArrowRight className="w-4 h-4" />
          العودة إلى الرئيسية
        </Link>
      </div>
    </main>
  );
}
