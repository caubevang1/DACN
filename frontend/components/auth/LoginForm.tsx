"use client";

import Link from "next/link";
import { useRouter } from "next/navigation";
import { useEffect, useState } from "react";
import FormField, { FormMessage, SubmitButton } from "@/components/auth/FormField";
import { ApiError } from "@/lib/api/client";
import { useAuth } from "@/lib/auth/AuthProvider";
import { nextPathFromLocation } from "@/lib/auth/redirect";

export default function LoginForm() {
  const { status, login } = useAuth();
  const router = useRouter();
  const [pending, setPending] = useState(false);
  const [error, setError] = useState<string | null>(null);

  // đã đăng nhập sẵn (phiên còn hạn) thì không cần ở trang này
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
      {error && <FormMessage tone="error">{error}</FormMessage>}
      <FormField label="Email" name="email" type="email" autoComplete="email" required autoFocus disabled={pending} />
      <FormField
        label="Mật khẩu"
        name="password"
        type="password"
        autoComplete="current-password"
        required
        disabled={pending}
      />
      <SubmitButton pending={pending}>Đăng nhập</SubmitButton>
      <p className="text-center text-sm text-zinc-600 dark:text-zinc-400">
        Chưa có tài khoản?{" "}
        <Link href="/register" className="font-medium text-zinc-900 underline dark:text-zinc-100">
          Đăng ký
        </Link>
      </p>
    </form>
  );
}
