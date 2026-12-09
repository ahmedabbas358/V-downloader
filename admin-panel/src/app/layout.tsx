import type { Metadata } from "next";
import "./globals.css";

export const metadata: Metadata = {
  title: "V-Downloader Pro · لوحة التحكم والإدارة المالية",
  description:
    "منظومة التحكم المركزي في الاشتراكات، بوابات الدفع، دفع Google Play، والمنح المجانية الموقّعة تشفيرياً.",
};

export default function RootLayout({
  children,
}: Readonly<{
  children: React.ReactNode;
}>) {
  return (
    <html lang="ar" dir="rtl" className="dark">
      <body className="min-h-screen bg-[#070B14] text-slate-100 antialiased selection:bg-indigo-500/30 selection:text-white">
        {children}
      </body>
    </html>
  );
}
