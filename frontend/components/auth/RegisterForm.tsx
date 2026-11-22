"use client";

import Link from "next/link";
import { useRouter } from "next/navigation";
import { useState } from "react";
import FormField, { FormMessage, SubmitButton } from "@/components/auth/FormField";
import { ApiError } from "@/lib/api/client";
import { useAuth } from "@/lib/auth/AuthProvider";
import { nextPathFromLocation } from "@/lib/auth/redirect";

export default function RegisterForm() {
  const { register } = useAuth();
  const router = useRouter();
  const [pending, setPending] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const [fieldErrors, setFieldErrors] = useState<Record<string, string>>({});

  async function handleSubmit(e: React.FormEvent<HTMLFormElement>) {
    e.preventDefault();
    const form = new FormData(e.currentTarget);
    const password = String(form.get("password"));
    if (password !== String(form.get("confirmPassword"))) {
      setFieldErrors({ confirmPassword: "Mật khẩu nhập lại không khớp" });
      return;
    }
    setPending(true);
    setError(null);
    setFieldErrors({});
    try {
      const phone = String(form.get("phone") ?? "").trim();
      await register({
        email: String(form.get("email")).trim(),
        password,
        displayName: String(form.get("displayName")).trim(),
        phone: phone || undefined,
      });
      router.replace(nextPathFromLocation());
    } catch (err) {
      if (err instanceof ApiError) {
        setFieldErrors(err.code === "EMAIL_TAKEN" ? { email: err.message } : err.fieldErrors);
        if (err.code !== "EMAIL_TAKEN" && Object.keys(err.fieldErrors).length === 0) setError(err.message);
      } else {
        setError("Đăng ký thất bại, vui lòng thử lại");
      }
      setPending(false);
    }
  }

  return (
    <form onSubmit={handleSubmit} className="flex flex-col gap-4" noValidate>
      {error && <FormMessage tone="error">{error}</FormMessage>}
      <FormField
        label="Email"
        name="email"
        type="email"
        autoComplete="email"
        required
        autoFocus
        disabled={pending}
        error={fieldErrors.email}
      />
      <FormField
        label="Tên hiển thị"
        name="displayName"
        autoComplete="name"
        maxLength={100}
        required
        disabled={pending}
        error={fieldErrors.displayName}
      />
      <FormField
        label="Số điện thoại (không bắt buộc)"
        name="phone"
        type="tel"
        autoComplete="tel"
        placeholder="0912345678"
        disabled={pending}
        error={fieldErrors.phone}
        hint="Dùng để quán liên hệ khi bạn đặt phòng"
      />
      <FormField
        label="Mật khẩu"
        name="password"
        type="password"
        autoComplete="new-password"
        minLength={8}
        maxLength={72}
        required
        disabled={pending}
        error={fieldErrors.password}
        hint="Từ 8 đến 72 ký tự"
      />
      <FormField
        label="Nhập lại mật khẩu"
        name="confirmPassword"
        type="password"
        autoComplete="new-password"
        required
        disabled={pending}
        error={fieldErrors.confirmPassword}
      />
      <SubmitButton pending={pending}>Tạo tài khoản</SubmitButton>
      <p className="text-center text-sm text-zinc-600 dark:text-zinc-400">
        Đã có tài khoản?{" "}
        <Link href="/login" className="font-medium text-zinc-900 underline dark:text-zinc-100">
          Đăng nhập
        </Link>
      </p>
    </form>
  );
}
