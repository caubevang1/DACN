"use client";

import Link from "next/link";
import { useRouter, useSearchParams } from "next/navigation";
import { useState } from "react";
import { toast } from "sonner";
import PasswordField from "@/components/auth/PasswordField";
import { Notice } from "@/components/common/Notice";
import { Button } from "@/components/ui/button";
import { useHydrated } from "@/hooks/use-hydrated";
import { ApiError, apiRequest } from "@/lib/api/client";

/** Sets a new password from the emailed link (?token=…); every device is signed out afterwards. */
export default function ResetPasswordForm() {
  const token = useSearchParams().get("token") ?? "";
  const router = useRouter();
  const hydrated = useHydrated();
  const [pending, setPending] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const [fieldErrors, setFieldErrors] = useState<Record<string, string>>({});

  if (!token) {
    return (
      <div className="flex flex-col gap-4">
        <Notice tone="danger">Liên kết đặt lại mật khẩu không hợp lệ. Hãy mở lại liên kết trong thư, hoặc yêu cầu liên kết mới.</Notice>
        <Button asChild size="lg">
          <Link href="/forgot-password">Yêu cầu liên kết mới</Link>
        </Button>
      </div>
    );
  }

  async function submit(e: React.FormEvent<HTMLFormElement>) {
    e.preventDefault();
    const form = new FormData(e.currentTarget);
    const newPassword = String(form.get("password"));
    if (newPassword !== String(form.get("confirmPassword"))) {
      setFieldErrors({ confirmPassword: "Mật khẩu nhập lại không khớp" });
      return;
    }
    setPending(true);
    setError(null);
    setFieldErrors({});
    try {
      await apiRequest("/auth/password/reset", { method: "POST", body: { token, newPassword } });
      toast.success("Đã đổi mật khẩu. Hãy đăng nhập bằng mật khẩu mới.");
      router.replace("/login");
    } catch (err) {
      if (err instanceof ApiError && Object.keys(err.fieldErrors).length > 0) {
        setFieldErrors({ password: err.fieldErrors.newPassword ?? Object.values(err.fieldErrors)[0] });
      } else {
        setError(err instanceof ApiError ? err.message : "Không đổi được mật khẩu, vui lòng thử lại");
      }
      setPending(false);
    }
  }

  return (
    <form onSubmit={submit} className="flex flex-col gap-3.5" noValidate>
      <PasswordField
        meter
        label="Mật khẩu mới"
        name="password"
        autoComplete="new-password"
        minLength={8}
        maxLength={72}
        required
        autoFocus
        disabled={pending}
        error={fieldErrors.password}
        hint="ít nhất 8 ký tự"
      />
      <PasswordField
        label="Nhập lại mật khẩu mới"
        name="confirmPassword"
        autoComplete="new-password"
        required
        disabled={pending}
        error={fieldErrors.confirmPassword}
      />
      {error && (
        <Notice
          tone="danger"
          action={
            <Link href="/forgot-password" className="font-semibold underline">
              Yêu cầu liên kết mới
            </Link>
          }
        >
          {error}
        </Notice>
      )}
      <Button type="submit" size="lg" className="w-full" disabled={!hydrated} loading={pending}>
        Đổi mật khẩu
      </Button>
      <p className="text-center text-sm text-text-secondary">Sau khi đổi, mọi thiết bị đang đăng nhập sẽ bị đăng xuất.</p>
    </form>
  );
}
