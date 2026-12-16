"use client";

import { MailCheck } from "lucide-react";
import Link from "next/link";
import { useState } from "react";
import { FormField } from "@/components/common/Field";
import { Notice } from "@/components/common/Notice";
import { Button } from "@/components/ui/button";
import { useHydrated } from "@/hooks/use-hydrated";
import { ApiError, apiRequest } from "@/lib/api/client";

/** Asks for a reset link. The answer is the same whether the email has an account or not. */
export default function ForgotPasswordForm() {
  const hydrated = useHydrated();
  const [pending, setPending] = useState(false);
  const [sentTo, setSentTo] = useState<string | null>(null);
  const [error, setError] = useState<string | null>(null);

  async function submit(e: React.FormEvent<HTMLFormElement>) {
    e.preventDefault();
    const email = String(new FormData(e.currentTarget).get("email")).trim();
    setPending(true);
    setError(null);
    try {
      await apiRequest("/auth/password/forgot", { method: "POST", body: { email } });
      setSentTo(email);
    } catch (err) {
      setError(err instanceof ApiError ? (Object.values(err.fieldErrors)[0] ?? err.message) : "Không gửi được yêu cầu, vui lòng thử lại");
    } finally {
      setPending(false);
    }
  }

  if (sentTo) {
    return (
      <div className="flex flex-col gap-3" aria-live="polite">
        <MailCheck className="size-7 stroke-[1.6]" aria-hidden />
        <p className="text-lg font-semibold">Kiểm tra hộp thư của bạn</p>
        <p className="text-text-secondary">
          Nếu <b className="font-semibold text-foreground">{sentTo}</b> có tài khoản, chúng tôi đã gửi một liên kết đặt lại mật khẩu. Liên kết dùng
          được một lần trong 30 phút.
        </p>
        <p className="text-sm text-text-secondary">Không thấy thư? Xem thư mục spam, hoặc gửi lại sau vài phút.</p>
        <Button variant="outline" className="self-start" onClick={() => setSentTo(null)}>
          Gửi lại
        </Button>
      </div>
    );
  }

  return (
    <form onSubmit={submit} className="flex flex-col gap-4" noValidate>
      <FormField label="Email" name="email" type="email" autoComplete="email" required autoFocus disabled={pending} />
      {error && <Notice tone="danger">{error}</Notice>}
      <Button type="submit" size="lg" className="w-full" disabled={!hydrated} loading={pending}>
        Gửi liên kết đặt lại
      </Button>
      <Link href="/login" className="self-center text-sm font-semibold underline underline-offset-2">
        Quay lại đăng nhập
      </Link>
    </form>
  );
}
