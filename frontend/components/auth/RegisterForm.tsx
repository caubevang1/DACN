"use client";

import { useRouter } from "next/navigation";
import { useState } from "react";
import PasswordField from "@/components/auth/PasswordField";
import { FormField } from "@/components/common/Field";
import { Notice } from "@/components/common/Notice";
import { Button } from "@/components/ui/button";
import { useHydrated } from "@/hooks/use-hydrated";
import { ApiError } from "@/lib/api/client";
import { useAuth } from "@/lib/auth/AuthProvider";
import { nextPathFromLocation } from "@/lib/auth/redirect";

export default function RegisterForm() {
  const { register } = useAuth();
  const router = useRouter();
  const hydrated = useHydrated();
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
    <form onSubmit={handleSubmit} className="flex flex-col gap-3.5" noValidate>
      <FormField
        label="Tên hiển thị"
        name="displayName"
        autoComplete="name"
        maxLength={100}
        required
        autoFocus
        disabled={pending}
        error={fieldErrors.displayName}
        hint="Quán sẽ thấy tên này khi bạn đặt phòng."
      />
      <FormField label="Email" name="email" type="email" autoComplete="username" required disabled={pending} error={fieldErrors.email} />
      <FormField
        label={
          <>
            Số điện thoại <span className="font-normal text-muted-foreground">(không bắt buộc)</span>
          </>
        }
        name="phone"
        type="tel"
        autoComplete="tel"
        placeholder="0912345678"
        disabled={pending}
        error={fieldErrors.phone}
        inputMode="tel"
        className="[&_input]:tabular-nums"
        hint="Dùng sẵn khi bạn đặt phòng, để quán liên hệ."
      />
      <PasswordField
        meter
        label="Mật khẩu"
        name="password"
        autoComplete="new-password"
        minLength={8}
        maxLength={72}
        required
        disabled={pending}
        error={fieldErrors.password}
        hint="ít nhất 8 ký tự"
      />
      <PasswordField
        label="Nhập lại mật khẩu"
        name="confirmPassword"
        autoComplete="new-password"
        required
        disabled={pending}
        error={fieldErrors.confirmPassword}
      />
      {error && <Notice tone="danger">{error}</Notice>}
      <Button type="submit" size="lg" className="w-full" disabled={!hydrated} loading={pending}>
        Tạo tài khoản
      </Button>
    </form>
  );
}
