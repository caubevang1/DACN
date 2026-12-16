"use client";

import Link from "next/link";
import { useRouter } from "next/navigation";
import { useEffect, useState } from "react";
import PasswordField from "@/components/auth/PasswordField";
import { FormField } from "@/components/common/Field";
import { Notice } from "@/components/common/Notice";
import { Button } from "@/components/ui/button";
import { useHydrated } from "@/hooks/use-hydrated";
import { ApiError } from "@/lib/api/client";
import { useAuth } from "@/lib/auth/AuthProvider";
import { nextPathFromLocation } from "@/lib/auth/redirect";

export default function LoginForm() {
  const { status, login } = useAuth();
  const router = useRouter();
  const hydrated = useHydrated();
  const [pending, setPending] = useState(false);
  const [error, setError] = useState<string | null>(null);

  // already signed in (session still valid): leave this page
  useEffect(() => {
    if (status === "authenticated" && !pending) router.replace(nextPathFromLocation());
  }, [status, pending, router]);

  async function handleSubmit(e: React.FormEvent<HTMLFormElement>) {
    e.preventDefault();
    const form = new FormData(e.currentTarget);
    setPending(true);
    setError(null);
    try {
      await login(String(form.get("email")), String(form.get("password")));
      router.replace(nextPathFromLocation());
    } catch (err) {
      setError(err instanceof ApiError ? err.message : "Đăng nhập thất bại, vui lòng thử lại");
      setPending(false);
    }
  }

  return (
    <form onSubmit={handleSubmit} className="flex flex-col gap-4" noValidate>
      <FormField label="Email" name="email" type="email" autoComplete="username" required autoFocus disabled={pending} />
      <PasswordField label="Mật khẩu" name="password" autoComplete="current-password" required disabled={pending} />
      {error && <Notice tone="danger">{error}</Notice>}
      <Button type="submit" size="lg" className="w-full" disabled={!hydrated} loading={pending}>
        Đăng nhập
      </Button>
      <div className="flex flex-wrap items-center justify-between gap-2 text-sm">
        <Link href="/forgot-password" className="font-semibold underline underline-offset-2">
          Quên mật khẩu?
        </Link>
        <span className="text-text-secondary">
          Chưa có tài khoản?{" "}
          <Link href="/register" className="font-semibold text-foreground underline underline-offset-2">
            Đăng ký
          </Link>
        </span>
      </div>
    </form>
  );
}
