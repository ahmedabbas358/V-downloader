"use client";

import { useCallback, useEffect, useState } from "react";
import { AdminShell } from "@/components/AdminShell";
import { LoginGate } from "@/components/LoginGate";

interface AuthInfo {
  authenticated: boolean;
  username: string;
  totpEnabled: boolean;
  storageMode: string;
}

export default function HomePage() {
  const [auth, setAuth] = useState<AuthInfo | null>(null);
  const [checking, setChecking] = useState(true);

  const checkSession = useCallback(async () => {
    setChecking(true);
    try {
      const res = await fetch("/api/admin/auth/me", { cache: "no-store" });
      if (res.ok) {
        setAuth((await res.json()) as AuthInfo);
      } else {
        setAuth(null);
      }
    } catch {
      setAuth(null);
    } finally {
      setChecking(false);
    }
  }, []);

  useEffect(() => {
    void checkSession();
  }, [checkSession]);

  if (checking) {
    return (
      <div className="min-h-screen flex items-center justify-center text-slate-400 text-sm">
        جارٍ التحقق من الجلسة الآمنة...
      </div>
    );
  }

  if (!auth?.authenticated) {
    return <LoginGate onSuccess={() => void checkSession()} />;
  }

  return (
    <AdminShell
      username={auth.username}
      totpEnabled={auth.totpEnabled}
      storageMode={auth.storageMode}
      onLogout={() => setAuth(null)}
    />
  );
}
